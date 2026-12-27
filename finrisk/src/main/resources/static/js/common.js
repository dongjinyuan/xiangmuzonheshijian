// $ 查找元素，s 选择器，app 主容器，modal 弹窗，v 待转义值，n 金额。
// roles 角色表，paths 图标路径，i 图标序号，logo 系统标志，data 当前数据，page 页序号。
// timer 提示定时器，t 提示文字，o 提示框，op 接口名，p 表单，res 响应，d 解析结果，fn 回调，e 事件，err 异常。
const $ = s => document.querySelector(s), app = $('#app'), modal = $('dialog');
const esc = v => String(v).replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;');
const money = n => Number(n).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const roles = { audit: '财务复核员', staff: '报销员工', admin: '审计管理员' };
const paths = ['M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z', 'M5 3h14v18H5z M9 8h6 M9 12h6 M9 16h4', 'M12 2L3 6v6q1 6 9 10 8-4 9-10V6z M12 8v5 M12 16v.1', 'M3 12a9 9 0 1 0 2-6L3 8 M3 3v5h5 M12 7v6l4 2', 'M4 6h16M4 12h16M4 18h16M8 4v4M16 10v4M10 16v4'];
const icon = i => '<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linejoin="round" stroke-linecap="round"><path d="' + paths[i] + '"/></svg>';
const logo = '<strong><i>' + icon(2) + '</i>衡信 <span>智能财务风控系统</span></strong>';
let data, page = 0, timer;
function notify(t) {
    const o = $('output');
    o.textContent = t;
    o.hidden = false;
    clearTimeout(timer);
    timer = setTimeout(() => o.hidden = true, 3000);
}
// 所有页面都从这里发起请求。会话过期时关闭表单，返回登录页。
async function api(op, p = {}) {
    const res = await fetch('/api/' + op, {
        method: 'POST',
        headers: { 'X-Session': sessionStorage.token || '' },
        body: p instanceof FormData && p.has('attachment') ? p : new URLSearchParams(p)
    });
    if (res.status === 413) throw Error('附件超过 8 MB');
    if (!res.ok)
        throw Error('服务异常，请检查数据库与服务状态');
    const d = await res.json();
    if (d.error) {
        if (op !== 'mode' && d.error === '请重新登录') {
            modal.close();
            login();
        }
        throw Error(d.error);
    }
    // 旧版页面把 user 当角色。仅在旧版显示层做转换，数据库编号仍是操作人和申请人主键。
    if (d.profile && d.names) {
        d.names[d.role] = d.profile.name;
        d.user = d.role;
    }
    return d;
}
// 统一处理按钮和表单异常，弹窗内的错误显示在当前表单下方。
function run(fn) {
    return async (e) => {
        e?.preventDefault();
        try {
            await fn(e);
        }
        catch (err) {
            if (modal.open)
                $('#err').textContent = err.message;
            else
                notify(err.message);
        }
    };
}
