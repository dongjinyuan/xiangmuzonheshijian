// selected 当前单号，previewUrl 临时预览地址，切换页面时释放文件内容。
let selected, previewUrl;
const platforms = {local:'本地模型', deepseek:'DeepSeek', doubao:'火山方舟', gpt:'OpenAI GPT'};
function releaseInvoice() {
    if (previewUrl) URL.revokeObjectURL(previewUrl);
    previewUrl = null;
}
function enterDesk(id) {
    selected = id;
    render(6);
}

// 通过会话请求原件，不把令牌放在 URL 中。
async function original(id, file) {
    const response = await fetch('/api/invoice/download?' + new URLSearchParams({id, fileId:file.fileId}),
        {headers:{'X-Session':sessionStorage.token}});
    if (!response.ok || !response.headers.get('content-type')?.startsWith(file.mime))
        throw Error('原件读取失败，请刷新登录状态');
    return URL.createObjectURL(await response.blob());
}
async function showAttachments(c, box) {
    try {
        const {files} = await api('invoice/info',{id:c.id});
        box.innerHTML = files.length ? files.map(f =>
            `<p><button type="button">下载 V${f.revision} · ${esc(f.name)}</button></p>`).join('') : '历史单据未附发票';
        box.querySelectorAll('button').forEach((button,i) => button.onclick = run(async () => {
            const link = document.createElement('a');
            link.href = await original(c.id, files[i]);
            link.download = files[i].name;
            link.click();
            setTimeout(() => URL.revokeObjectURL(link.href), 30000);
        }));
        if(data.user !== 'staff' && page !== 6){
            const link=document.createElement('button');
            link.type='button';
            link.textContent='进入智能审核';
            link.onclick=()=>{modal.close(); enterDesk(c.id);};
            box.append(link);
        }
    } catch(err) {box.textContent = err.message;}
}

// area 审核页面容器，cs 当前角色可见的所有单据，优先列出待本人处理的申请。
function auditDesk(area,cs) {
    const queue=[...cs].sort((a,b)=>Number(actionable(b))-Number(actionable(a)) || b.id-a.id);
    area.innerHTML=`<div class="panel deskbar"><label>选择报销单
        <select id="pick">${queue.map(c=>`<option value="${c.id}">BX${c.id} · ${esc(c.vendor)} · ¥ ${money(c.amount)} · ${displayState(c)}</option>`).join('')}</select>
        </label><small>模型只提供审核建议，最终处理由当前权限对应的人员完成。</small></div>
        <div id="workspace"></div>`;
    if (!queue.length) {
        $('#workspace').innerHTML='<section class="panel">暂无单据。员工提交带发票的报销申请后，可在这里核对原件和风险。</section>';
        return;
    }
    const pick=$('#pick');
    pick.value=queue.find(c=>c.id===selected)?.id || queue[0].id;
    pick.onchange=run(async()=>{
        selected=Number(pick.value);
        releaseInvoice();
        const c=queue.find(row=>row.id===selected);
        $('#workspace').innerHTML='<section id="examine">正在读取票据…</section>';
        const box=$('#examine');
        try {
            const info=await api('invoice/info',{id:c.id});
            if(box.isConnected) examine(box,c,info);
        }catch(err){box.textContent=err.message;}
    });
    pick.onchange();
}

// info 含附件版本、模型配置状态和历史建议。旧版本仅供查看。
function examine(box,c,info) {
    const {files,reports,providers}=info;
    box.innerHTML=`<div class="deskgrid"><section class="panel">
        <div class="row"><h3>发票原件</h3><select id="rev" aria-label="附件版本">${files.map((f,i)=>`<option value="${i}">V${f.revision} ${i?'历史':'当前'}</option>`).join('')}</select></div>
        <div id="paper"></div><details open><summary>本地提取文字 · 请与原件核对</summary><pre id="ocr"></pre></details>
        </section><section class="panel">
        <div class="row"><h3>BX${c.id} · ${displayState(c)}</h3>
        <button id="decision" class="primary">${actionable(c)?actionName(c):'处理记录'}</button></div>
        <h2>¥ ${money(c.amount)}</h2><p>${esc(c.vendor)} · ${esc(c.category)}</p>
        <p>发票号　${esc(c.invoice)}</p><p>事由　${esc(c.purpose)}</p>
        <div class="scorebox"><h3>规则与 KNN　<mark class="r${band(c)}">${c.score} 分 · ${levels[band(c)]}</mark></h3><p>${esc(c.evidence)}</p></div>
        <h3>大模型辅助审核</h3>
        <select id="provider" aria-label="模型平台">${Object.entries(providers).map(([key,p])=>
        `<option value="${key}">${platforms[key]} · ${esc(p.model || '未指定模型')}${p.configured?'':'（未配置）'}</option>`).join('')}</select>
        <div id="scope"></div><button id="ask" class="primary">生成审核建议</button>
        <p id="feedback" role="status"></p><h3>历史审核建议</h3><div id="reports"></div></section></div>`;
    const el=s=>box.querySelector(s), rev=el('#rev'), provider=el('#provider'), ask=el('#ask');
    el('#decision').onclick=()=>detail(c.id);
    const history=()=>{
        const items=reports[files[rev.value]?.fileId] || [];
        el('#reports').innerHTML=items.length ? items.map(a=>`<div class="advice">
            <small>${esc(a.provider)} · ${esc(a.model)} · ${esc(data.names[a.actor]||a.actor)} · ${esc(a.time)}</small>
            <pre>${esc(a.report)}</pre></div>`).join('') : '<p>本版本还没有审核建议。</p>';
    };
    provider.onchange=()=>{
        const cloud=provider.value!=='local', current=rev.value==='0';
        el('#scope').innerHTML=cloud ?
            `<label><input type="checkbox" id="consent"> 同意将商户、票号、金额、类别、事由、算法结果和提取文字发送到 ${platforms[provider.value]}。文字可能含个人信息，不发送原文件。</label>`
            : '<p>仅调用本机接口。请确保本地模型服务已启动。</p>';
        ask.disabled=!current || !providers[provider.value].configured;
        el('#feedback').textContent=!current?'请选择当前版本发票。':ask.disabled?'请在 IDEA 配置模型和密钥并重启。':'';
    };
    rev.onchange=async()=>{
        releaseInvoice();
        const file=files[rev.value], paper=el('#paper');
        history();provider.onchange();
        el('#decision').disabled=!!file && rev.value!=='0';
        el('#ocr').textContent=file?.text || '没有识别到可读文字，请人工核对。';
        if(!file){paper.textContent='旧单据未上传发票，可驳回后补传。';return;}
        paper.textContent='正在加载原件…';
        try {
            const url=await original(c.id,file);
            if(!box.isConnected || files[rev.value]!==file){URL.revokeObjectURL(url);return;}
            previewUrl=url;
            paper.innerHTML=`<p><a href="${url}" download="${esc(file.name)}">下载 ${esc(file.name)}</a> · ${Math.ceil(file.size/1024)} KB</p>`+
                (file.mime==='application/pdf' ? `<embed src="${url}" type="application/pdf">` : `<img src="${url}" alt="发票原件">`);
        }catch(err){paper.textContent=err.message;}
    };
    ask.onclick=async()=>{
        const key=provider.value, consent=!!el('#consent')?.checked, fileId=files[0].fileId;
        if(key!=='local' && !consent){el('#feedback').textContent='请先确认数据发送范围。';return;}
        rev.disabled=provider.disabled=ask.disabled=true;
        el('#feedback').textContent='审核中，请稍候…';
        try {
            const advice=await api('invoice/review',{id:c.id,fileId,provider:key,consent});
            if(!box.isConnected)return;
            reports[fileId].unshift(advice);history();
            el('#feedback').textContent='建议已保存，审批状态未改变。';
        }catch(err){el('#feedback').textContent=err.message;}
        finally{rev.disabled=provider.disabled=ask.disabled=false;if(el('#consent'))el('#consent').checked=false;}
    };
    rev.onchange();
}
