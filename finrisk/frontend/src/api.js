import axios from "axios";
import { createStore } from "vuex";
import { ElMessage } from "element-plus";

// 各标签页独立登录，服务端校验令牌及数据范围。
export const store = createStore({
  state: { data: null, mode: {} },
  mutations: {
    load(s, d) {
      s.data = d;
    },
    mode(s, d) {
      s.mode = d;
    },
  },
});
export const http = axios.create({ baseURL: "/api", timeout: 200000 });
http.interceptors.request.use((config) => {
  config.headers["X-Session"] = sessionStorage.token || "";
  return config;
});
http.interceptors.response.use(
  ({ data }) => {
    if (data.error) {
      if (data.error === "请重新登录") {
        sessionStorage.removeItem("token");
        store.commit("load", null);
      }
      throw new Error(data.error);
    }
    return data;
  },
  (err) =>
    Promise.reject(
      new Error(
        err.response?.status === 413
          ? "文件不得超过 8 MB"
          : "服务连接失败，请检查 Spring Boot 与数据库"
      )
    )
);
export const post = (path, p = {}) =>
  http.post(path, p instanceof FormData ? p : new URLSearchParams(p));
export async function refresh() {
  store.commit("load", await post("list"));
}
export const roles = {
  staff: "报销员工",
  audit: "财务复核员",
  admin: "审计管理员",
};
export const money = (n) =>
  Number(n).toLocaleString("zh-CN", {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  });
export const warn = (e) => ElMessage.error(e.message);
export const action = (user, c) =>
  user !== "staff" && c.owner === store.state.data?.user
    ? ""
    : {
        staff: { 已驳回: "修改重提", 已撤回: "修改重提" },
        audit: { 待复核: "财务复核", 已通过: "登记付款" },
        admin: { 待复审: "风险复审", 已付款: "核验归档" },
      }[user]?.[c.state] || "";
