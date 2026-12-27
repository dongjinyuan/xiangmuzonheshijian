// area 页面容器，events 操作记录，names 姓名表，e 单条日志。
function audit(area, events, names) {
    area.innerHTML = '<section class="panel"><h3>操作记录 · ' + events.length + '</h3>' + events.map(e => `<p><button onclick="detail(${e.id})">BX${e.id}</button>　${e.time}　${esc(names[e.actor])}　${e.action}　${esc(e.opinion)}</p>`).join('') + '</section>';
}
