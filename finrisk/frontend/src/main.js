import { createApp } from "vue";
import { createRouter, createWebHashHistory } from "vue-router";
import ElementPlus from "element-plus";
import "element-plus/dist/index.css";
import App from "./App.vue";
import Board from "./views/Board.vue";
import Apply from "./views/Apply.vue";
import AccountCenter from "./views/AccountCenter.vue";
import ModelSettings from "./views/ModelSettings.vue";
import Audit from "./views/Audit.vue";
import { store } from "./api";
import "./style.css";

// 哈希路由让开发代理与 Spring Boot 同源部署都能直接刷新。
const routes = [
  "工作台",
  "我的待办",
  "报销台账",
  "风险预警",
  "商户档案",
  "经营分析",
  "流程日志",
  "费用标准",
].map((name, i) => ({
  path: [
    "/",
    "/todo",
    "/claims",
    "/risk",
    "/vendors",
    "/analysis",
    "/events",
    "/rules",
  ][i],
  name,
  component: Board,
}));
routes.push(
  {
    path: "/apply/:id?",
    name: "填写报销",
    component: Apply,
    meta: { roles: ["staff"] },
  },
  { path: "/profile", name: "我的档案", component: AccountCenter },
  {
    path: "/people",
    name: "人员档案",
    component: AccountCenter,
    meta: { roles: ["audit", "admin"] },
  },
  {
    path: "/departments",
    name: "部门管理",
    component: AccountCenter,
    meta: { roles: ["admin"] },
  },
  { path: "/access", name: "权限申请", component: AccountCenter },
  {
    path: "/models",
    name: "模型配置",
    component: ModelSettings,
    meta: { roles: ["admin"] },
  },
  { path: "/review/:id?", name: "智能审核", component: Audit },
  { path: "/:pathMatch(.*)*", redirect: "/" }
);
createApp(App)
  .use(store)
  .use(createRouter({ history: createWebHashHistory(), routes }))
  .use(ElementPlus)
  .mount("#app");
