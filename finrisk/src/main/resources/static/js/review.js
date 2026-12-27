// c 当前单据。待办由角色和状态共同决定，服务端独立验证每次操作。
function actionable(c) {
    return {staff:['已驳回','已撤回'],audit:['待复核','已通过'],admin:['待复审','已付款']}[data.user].includes(c.state);
}
function actionName(c) {
    return {'待复核':'财务复核','待复审':'风险复审','已通过':'登记付款','已付款':'核验归档'}[c.state] || '修改重提';
}
function displayState(c) {
    return {'已通过':'已通过 · 待付款','已付款':'已付款 · 待归档','已驳回':'已驳回 · 可修改'}[c.state] || c.state;
}

// content 表单正文，op 接口操作，id 原单号，form 表单，p 提交参数，e 提交事件。
function showForm(content, op, id) {
    modal.innerHTML = `<form><button type="button" style="float:right" onclick="modal.close()">关闭</button>
        ${content}<p id="err" role="alert"></p></form>`;
    if (!modal.open) modal.showModal();
    modal.scrollTop = 0;
    const form = $('dialog form');
    form.onsubmit = run(async e => {
        if (!op || !e.submitter || form.dataset.busy) return;
        const p = new FormData(form);
        if (id) p.set('id', id);
        if (e.submitter.value) p.set('state',e.submitter.value);
        if (p.has('attachment')) {
            if (p.get('attachment').size > 8388608) throw Error('附件不能超过 8 MB');
            $('#err').textContent = '正在本地解析票据并评分，请稍候…';
        }
        form.dataset.busy = '1';
        try {
            data = await api(op,p);
            modal.close();
            render(['submit','resubmit','withdraw'].includes(op) ? 1 : page);
            notify('操作成功，处理记录已更新');
        } finally { delete form.dataset.busy; }
    });
}

// c 为空时是新建，否则预填原单。k 是费用类别，重提时沿用单号。
function openForm(c) {
    showForm(`<h2>${c ? '修改 BX'+c.id : '新建报销'}</h2>
        <label>收款商户<input name="vendor" required maxlength="80" value="${esc(c?.vendor || '')}"></label>
        <label>费用类别<select name="category">${Object.keys(data.limits).map(k =>
            `<option ${k===c?.category?'selected':''}>${k}</option>`).join('')}</select></label>
        <label>发票号<input name="invoice" required maxlength="40" placeholder="4–40 位字母、数字或短横线" value="${esc(c?.invoice || '')}"></label>
        <label>金额（元）<input type="number" name="amount" min="0.01" step="0.01" required value="${c?.amount || ''}"></label>
        <label>报销事由<input name="purpose" required maxlength="160" value="${esc(c?.purpose || '')}"></label>
        <label>发票原件 · 必填<input name="attachment" type="file" required accept=".jpg,.jpeg,.png,.pdf"></label>
        <p><small>一张图片或一份 PDF（最多 5 页），限 8 MB。重提需重新上传，旧版本保留。</small></p>
        <button class="primary">${c ? '重新提交并评分' : '提交报销'}</button>`,
        c ? 'resubmit' : 'submit', c?.id);
}

// id 单号，x 候选单据，op 可执行操作，controls 操作区，e 审计事件。
function detail(id) {
    const c = data.claims.find(x => x.id === id);
    if (!c) return;
    let op = '', controls = '';
    if (data.user === 'staff' && pending(c)) {
        op = 'withdraw';
        controls = '<button>撤回并保留单据</button>';
    } else if (actionable(c)) {
        if (data.user === 'staff') {
            controls = '<button type="button" class="primary" id="editClaim">修改并重提</button>';
        } else if (c.state === '已通过') {
            op = 'pay';
            controls = `<p>仅登记已完成的付款，不发起转账。</p>
              <label>付款凭证号<input name="reference" required maxlength="40" placeholder="例如 PAY-20261222-01"></label>
              <button class="primary">确认登记 ¥ ${money(c.amount)}</button>`;
        } else if (c.state === '已付款') {
            op = 'archive';
            controls = '<label>归档核验意见<input name="opinion" required maxlength="160"></label><button class="primary">核验并归档</button>';
        } else {
            op = pending(c) ? 'review' : 'confirm';
            controls = `<label>${actionName(c)}意见<input name="opinion" required maxlength="160"></label>
                <button class="primary" value="已通过">${pending(c) && c.score>=70 ? '提交审计复审' : '通过'}</button>
                <button value="已驳回">驳回修改</button>`;
        }
    }
    showForm(`<h2>BX${id} · ${displayState(c)}</h2>
        <h3>${esc(c.vendor)}　¥ ${money(c.amount)}</h3>
        <p>${esc(data.names[c.owner])} · ${esc(c.category)} · 发票 ${esc(c.invoice)}</p>
        <p>事由　${esc(c.purpose)}</p>
        <mark class="r${band(c)}">${levels[band(c)]} · ${c.score} 分</mark>
        <p>${esc(c.evidence)}</p><div id="attachments">正在读取发票…</div><hr><h3>处理记录</h3>
        <div class="timeline">${data.events.filter(e => e.id === id).reverse().map(e =>
            `<p><strong>${esc(data.names[e.actor])} · ${esc(e.action)}</strong><small>${e.time}</small><br>${esc(e.opinion)}</p>`
        ).join('')}</div>${controls}`,op,id);
    showAttachments(c, $('#attachments'));
    if ($('#editClaim')) $('#editClaim').onclick = () => openForm(c);
}
