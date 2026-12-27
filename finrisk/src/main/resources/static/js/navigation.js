// i 菜单序号，band 风险档位，c 报销单，levels 等级名称，colors 等级颜色，pending 是否待复核。
// cs 报销集合，user 当前账号，names 姓名表，events 日志，limits 限额表，demo 演示标记。
// nav 菜单，n 文字，k 索引或类别，v 限额，b 菜单按钮，area 内容区，x 筛选控件。
const band = c => c.score >= 70 ? 2 : c.score >= 35 ? 1 : 0;
const levels = ['低风险', '中风险', '高风险'], colors = ['#16ac90', '#efaa36', '#ee6066'];
const pending = c => c.state === '待复核';
async function load(i) { data = await api('list'); render(i); }
function render(i) {
    releaseInvoice();
    if (i === 6 && data.user === 'staff') i=0;
    history.replaceState(null,'', i===6 ? '#review' : location.pathname);
    page = i;
    const { claims: cs, user, names, events, limits, demo } = data;
    const nav = ['工作台', user === 'staff' ? '我的报销' : '报销台账', '风险预警', '审计日志', '评分规则', '我的待办 · ' + cs.filter(actionable).length];
    if (user !== 'staff') nav.push('智能审核');
    app.innerHTML = `<header>${logo}<div>${demo ? '离线演示　' : ''}<b>${esc(names[user][0])}</b> ${esc(names[user])} · ${roles[user]}　<button id="exit">退出</button></div></header>
 <aside>${nav.map((n, k) => `<button class="${k === i ? 'on' : ''}">${icon(k === 6 ? 2 : k === 5 ? 1 : k)}${n}</button>`).join('')}</aside>
 <article><div class="row"><h2>${nav[i]}</h2>
        <div><button id="refresh">刷新</button> ${user === 'staff' ? '<button class="primary" id="new">＋ 新建报销</button>' : ''}</div></div><div id="content"></div></article>`;
    $('#exit').onclick = run(async () => { await api('logout'); login(); });
    $('#refresh').onclick = run(() => load(i));
    document.querySelectorAll('aside button').forEach((b, k) => b.onclick = run(() => load(k)));
    if ($('#new'))
        $('#new').onclick = () => openForm();
    const area = $('#content');
    if (i === 6) return auditDesk(area,cs);
    if (i === 4)
        return rules(area, limits);
    if (i === 3)
        return audit(area, events, names);
    if (!i)
        area.innerHTML = tasks(cs) + dashboard(cs);
    area.insertAdjacentHTML('beforeend', `<section class="panel"><div class="row"><h3>${i === 5 ? '需要我处理的单据' : ['待复核单据', '全部报销', '待处理的中高风险单据'][i]}</h3>
        <div class="filters"><input id="search" placeholder="搜索单号、票号、商户或姓名"><select id="risk"><option>全部风险</option>${levels.map(n => '<option>' + n + '</option>').join('')}</select>${i === 1 ? '<select id="status"><option>全部状态</option><option>待复核</option><option>已通过</option><option>已驳回</option><option>已撤回</option><option>待复审</option><option>已付款</option><option>已归档</option></select>' : ''}</div></div><div id="table"></div></section>`);
    document.querySelectorAll('.filters>*').forEach(x => x.oninput = table);
    table();
}
