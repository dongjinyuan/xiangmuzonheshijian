// 组件冒烟测试：在内存路由上渲染真实单文件组件，不启动后端或占用端口。
const fs = require("fs"),
  vue = require("vue"),
  { renderToString } = require("@vue/server-renderer");
const { createRouter, createMemoryHistory } = require("vue-router");
const { parse, compileScript } = require("@vue/compiler-sfc");
const babel = require("@babel/core"),
  ui = require("element-plus");
function moduleOf(code, api) {
  const exports = {};
  const js = babel.transformSync(code, {
    configFile: false,
    babelrc: false,
    plugins: ["@babel/plugin-transform-modules-commonjs"],
  }).code;
  new Function("exports", "require", js)(exports, (id) =>
    id.endsWith("/api") ? api : require(id)
  );
  return exports;
}
const api = moduleOf(fs.readFileSync("src/api.js", "utf8"));
api.post = async () => ({ files: [], reports: {}, providers: {} });
function component(name) {
  const filename = "src/" + name + ".vue";
  const { descriptor } = parse(fs.readFileSync(filename, "utf8"), { filename });
  return moduleOf(
    compileScript(descriptor, { id: "test", inlineTemplate: true }).content,
    api
  ).default;
}
async function run() {
  const app = component("App");
  const d = {
    profile: { id: "1", name: "周宁", department: "财务部", job: "审核" },
    role: "audit",
    user: "audit",
    claims: [
      {
        id: 1001,
        owner: "staff",
        state: "待复核",
        amount: 200,
        score: 20,
        vendor: "文汇",
        category: "办公采购",
        invoice: "FP1001",
      },
    ],
    names: { staff: "员工", audit: "财务" },
    limits: { 办公采购: 5000 },
    events: [],
  };
  for (const [path, file, expected] of [
    ["/", "Board", "累计申请金额"],
    ["/vendors", "Board", "商户往来"],
    ["/analysis", "Board", "分类支出"],
    ["/review", "Audit", "财务复核"],
    ["/apply", "Apply", "新建申请"],
    ["/profile", "AccountCenter", "个人基础档案"],
    ["/people", "AccountCenter", "报销员工"],
    ["/departments", "AccountCenter", "部门档案"],
    ["/access", "AccountCenter", "权限审批记录"],
    ["/models", "ModelSettings", "模型服务"],
  ]) {
    d.role = ["/apply", "/profile"].includes(path)
      ? "staff"
      : ["/departments", "/access", "/models"].includes(path)
      ? "admin"
      : "audit";
    d.user = d.role;
    api.http.get = async () => ({
      profile: d.profile,
      people: [],
      departments: [],
      requests: [],
    });
    api.store.commit("load", d);
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path, component: component("views/" + file) },
        { path: "/:other(.*)*", component: { template: "<div/>" } },
      ],
    });
    await router.push(path);
    await router.isReady();
    const html = await renderToString(
      vue
        .createSSRApp(app)
        .provide(ui.ID_INJECTION_KEY, { prefix: 1024, current: 0 })
        .provide(ui.ZINDEX_INJECTION_KEY, { current: 0 })
        .use(ui)
        .use(router)
        .use(api.store)
    );
    if (!html.includes(expected))
      throw Error(path + " did not render " + expected);
    console.log("PASS", path);
  }
}
run().catch((e) => {
  console.error(e);
  process.exitCode = 1;
});
