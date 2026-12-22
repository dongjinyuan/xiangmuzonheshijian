// 登录。person 用户图标，lock 密码图标，k 角色代码，v 角色名，e 提交事件，button 登录按钮。
function login() {
    releaseInvoice();
    sessionStorage.removeItem('token');
    const person = '<svg aria-hidden="true" viewBox="0 0 32 32"><circle cx="16" cy="11" r="8"/><path d="M4 28Q6 18 12 18M20 18Q26 18 28 28"/></svg>';
    const lock = '<svg aria-hidden="true" viewBox="0 0 32 32"><rect x="5" y="13" width="22" height="16" rx="2"/><path d="M10 13V9a6 6 0 0112 0v4M16 20v4"/></svg>';
    app.innerHTML = `<section class="login"><div class="login-rail">
 <form aria-labelledby="system-name">
   <div class="portrait">${person}</div>
   <h1 id="system-name">衡信 · 智能财务风控系统</h1>
   <p id="mode" role="status">正在检查运行模式…</p>
   <label>${person}<select aria-label="用户角色" name="user">${Object.entries(roles).map(([k, v]) => '<option value="' + k + '">' + v + '</option>').join('')}</select></label>
   <label>${lock}<input name="password" aria-label="登录密码" type="password" required placeholder="请输入密码" autocomplete="current-password"></label>
   <button class="sign-in" type="submit">登录</button>
   <details><summary>登录帮助</summary><p>请先选择与密码匹配的用户角色。</p></details>
 </form></div></section>`;
    // mode 当前登录页提示，help 依角色显示 IDEA 环境变量名称，不显示数据库口令。
    const mode = $('#mode'), help = $('.login details p'), role = $('.login select');
    role.value = roles[sessionStorage.lastRole] ? sessionStorage.lastRole : 'staff';
    api('mode').then(({demo}) => {
        mode.textContent = demo ? '演示模式 · 重启后数据重置' : 'MySQL 模式 · 数据持久保存';
        role.onchange = () => {
            help.textContent = demo ? '演示密码为 demo123。' :
                '在 IDEA 的 Finrisk MySQL 运行配置中查看 ' + role.value.toUpperCase() +
                '_PASSWORD。数据库密码和演示密码不能用于此处。';
        };
        role.onchange();
    }).catch(() => mode.textContent = '请重启 IDEA 中的 Finrisk MySQL 或 Demo 并刷新页面');
    $('form').onsubmit = run(async (e) => {
        const button = e.target.querySelector('button');
        button.disabled = true;
        button.textContent = '登录中…';
        try {
            sessionStorage.token = (await api('login', new FormData(e.target))).token;
            sessionStorage.lastRole = role.value;
            await load(location.hash === '#review' ? 6 : 0);
        }
        finally {
            button.disabled = false;
            button.textContent = '登录';
        }
    });
}
