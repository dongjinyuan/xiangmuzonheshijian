// cs 可见报销单，wait 待复核单，high 高风险待复核单，counts 各风险数量，total 计算占比的分母。
// dates 近七天日期，d 单个日期，groups 按天分组，g 当天集合，max 柱状图最大值。
// i 下标，_ 占位参数，c 单据，n 卡片名，s 累加金额或风险名称。
function dashboard(cs) {
    const wait = cs.filter(pending), high = wait.filter(c => band(c) === 2);
    const counts = levels.map((_, i) => cs.filter(c => band(c) === i).length);
    const total = cs.length || 1;
    let dates = Array.from({ length: 7 }, (_, i) => { const d = new Date(); d.setDate(d.getDate() - 6 + i); return [d.getFullYear(), String(d.getMonth() + 1).padStart(2, '0'), String(d.getDate()).padStart(2, '0')].join('-'); });
    const groups = dates.map(d => cs.filter(c => c.created.startsWith(d)));
    const max = Math.max(1, ...groups.map(g => g.length));
    return `<div class="cards">${['累计申请金额（元）', '报销单总数', '待复核', '高风险待复核'].map((n, i) => `<button class="panel" onclick="jump(${i})"><i>${icon([1, 0, 3, 2][i])}</i>${n}<em>${[money(cs.reduce((s, c) => s + Number(c.amount), 0)), cs.length, wait.length, high.length][i]}</em></button>`).join('')}</div>
 <div class="charts"><section class="panel"><div class="row"><h3>近七日新建趋势</h3>
        <small>蓝色为低风险 · 橙色为中高风险</small></div><div class="bars">${groups.map((g, i) => `<div><small>${g.length}</small><div style="height:${112 * g.length / max}px"><div style="height:${100 * g.filter(band).length / (g.length || 1)}%"></div></div><small>${dates[i].slice(5).replace('-', '/')}</small></div>`).join('')}</div></section>
 <section class="panel"><h3>风险分布</h3>
        <div class="split"><div class="ring" style="background:${cs.length ? 'conic-gradient(#16ac90 ' + counts[0] * 100 / total + '%,#efaa36 0 ' + (counts[0] + counts[1]) * 100 / total + '%,#ee6066 0)' : '#eef2fa'}"><div>${cs.length}<small>全部单据</small></div></div><div>${levels.map((s, i) => `<p><span style="color:${colors[i]}">●</span> ${s}　${counts[i]} 笔</p>`).join('')}</div></div></section>
        </div>`;
}
function jump(i) { render(i < 2 ? 1 : i === 2 ? 0 : 2); if (i === 3) {
    $('#risk').selectedIndex = 3;
    table();
} }

// cs 可见单据，todo 我的待办，hint 当前角色的下一步提示。
function tasks(cs) {
    const todo = cs.filter(actionable);
    const hint = {staff:'修改被驳回或已撤回的报销后重新提交',audit:'复核报销申请，登记已通过单据的付款凭证',admin:'复审高风险申请，核对付款凭证后归档'};
    return `<section class="panel row tasks"><div><h3>我的待办 · ${todo.length} 笔</h3>
        <small>${hint[data.user]}</small></div><button class="primary" onclick="render(5)">查看待办</button></section>`;
}
