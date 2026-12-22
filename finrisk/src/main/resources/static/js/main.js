// token 是当前标签页的登录凭证。有凭证则加载工作台，否则展示登录表单。
if (sessionStorage.token)
    run(() => load(location.hash === '#review' ? 6 : 0))();
else
    login();
