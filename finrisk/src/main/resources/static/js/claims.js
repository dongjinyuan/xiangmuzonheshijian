// q 查询词，r 风险档位（-1 表示全部），s 状态下拉框，rows 结果行，c 单据，a 和 b 为比较的两张单据，h 表头。
function table() {
    const q = $('#search').value.trim().toLowerCase(), r = $('#risk').selectedIndex - 1, s = $('#status');
    // 台账显示全部状态。工作台和预警只看待复核，预警再排除低风险。
    const rows = data.claims.filter(c => {
        if (page === 5 && !actionable(c)) return false;
        if (page === 0 && !pending(c)) return false;
        if (page === 2 && !['待复核','待复审'].includes(c.state))
            return false;
        if (page === 2 && band(c) === 0)
            return false;
        if (r >= 0 && band(c) !== r)
            return false;
        if (s?.selectedIndex && s.value !== c.state)
            return false;
        return ('BX' + c.id + c.invoice + c.vendor + data.names[c.owner]).toLowerCase().includes(q);
    });
    if (page !== 1)
        rows.sort((a, b) => b.score - a.score);
    $('#table').innerHTML = `<table><thead><tr>${['报销单号', '申请人', '收款商户', '费用类别', '金额（元）', '风险评分', '状态', '提交时间', '操作'].map(h => '<th>' + h + '</th>').join('')}</tr>
        </thead>
        <tbody>${rows.map(c => `<tr><td>BX${c.id}</td>
        <td>${esc(data.names[c.owner])}</td>
        <td>${esc(c.vendor)}</td>
        <td>${c.category}</td>
        <td>${money(c.amount)}</td>
        <td><mark class="r${band(c)}">${levels[band(c)]} · ${c.score}</mark></td>
        <td>${displayState(c)}</td>
        <td>${c.created.slice(0, 16)}</td>
        <td><button onclick="${data.user!=='staff' && ['待复核','待复审'].includes(c.state) ? `enterDesk(${c.id})` : `detail(${c.id})`}">${actionable(c) ? actionName(c) : '详情'}</button></td>
        </tr>`).join('')}</tbody>
        </table><p>${rows.length ? '共 ' + rows.length + ' 笔' : '当前条件下暂无单据'}</p>`;
}
