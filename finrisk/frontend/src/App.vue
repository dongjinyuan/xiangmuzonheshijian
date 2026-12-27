<script setup>
// d 为当前账号的业务视图，mode 表示数据源，groups 按岗位生成菜单。
import { computed, onMounted, reactive, ref } from "vue";
import { useRouter, useRoute } from "vue-router";

import { store, roles, refresh, post, warn, action, http } from "./api";
const router = useRouter(),
  route = useRoute();
const d = computed(() => store.state.data),
  mode = computed(() => store.state.mode);
const busy = ref(false),
  registering = ref(false),
  departments = ref([]),
  notice = ref("");
// form 登录及注册表单。target 为申请角色，审批前统一按员工权限登录。
const blank = () => ({
  login: "",
  password: "",
  name: "",
  job: "",
  dept: "",
  phone: "",
  email: "",
  target: "staff",
  reason: "",
});
const form = reactive(blank()),
  repeat = ref("");
const groups = computed(() => {
  const role = d.value.role;
  return [
    [
      "办公协同",
      ["/", "工作台"],
      [
        "/todo",
        "我的待办",
        d.value.claims.filter((c) => action(role, c)).length,
      ],
    ],
    [
      "费用管理",
      ["/claims", "报销台账"],
      role === "staff" ? ["/apply", "填写报销"] : ["/review", "智能审核"],
      ["/risk", "风险预警"],
    ],
    ["业务分析", ["/vendors", "商户档案"], ["/analysis", "经营分析"]],
    [
      "组织与权限",
      ["/profile", "我的档案"],
      ...(role !== "staff" ? [["/people", "人员档案"]] : []),
      ...(role === "admin"
        ? [
            ["/departments", "部门管理"],
            ["/access", "权限审批"],
            ["/models", "模型配置"],
          ]
        : [["/access", "权限申请"]]),
    ],
    ["系统管理", ["/events", "流程日志"], ["/rules", "费用标准"]],
  ];
});
const allowed = computed(
  () => !route.meta?.roles || route.meta.roles.includes(d.value.role)
);
onMounted(async () => {
  try {
    store.commit("mode", await post("mode"));
    if (sessionStorage.token) await refresh();
  } catch (e) {
    warn(e);
  }
});
async function toggle() {
  registering.value = !registering.value;
  notice.value = "";
  repeat.value = "";
  form.password = "";
  if (registering.value)
    try {
      departments.value = await http.get("/accounts/departments");
    } catch (e) {
      warn(e);
    }
}
async function submit() {
  if (busy.value) return;
  busy.value = true;
  try {
    if (registering.value) {
      if (!form.name.trim() || !form.dept || !form.job.trim())
        throw Error("请填写姓名、部门和岗位");
      if (!form.phone.trim() && !form.email.trim())
        throw Error("手机与邮箱至少填写一项");
      if (form.password !== repeat.value) throw Error("两次密码不一致");
      if (form.target !== "staff" && !form.reason.trim())
        throw Error("请说明申请权限的原因");
      const result = await http.post("/accounts/register", form);
      notice.value =
        "注册成功，编号 " +
        result.id +
        (form.target !== "staff"
          ? "。权限待审批，可先以员工身份登录。"
          : "。请使用账号登录。");
      Object.assign(form, blank(), { login: result.login });
      repeat.value = "";
      registering.value = false;
      return;
    }
    sessionStorage.token = (
      await http.post("/sessions", {
        user: form.login,
        password: form.password,
      })
    ).token;
    form.password = "";
    notice.value = "";
    await refresh();
    if (!allowed.value) await router.replace("/");
  } catch (e) {
    warn(e);
  } finally {
    busy.value = false;
  }
}
async function logout() {
  try {
    await post("logout");
  } catch (e) {
    warn(e);
  } finally {
    sessionStorage.removeItem("token");
    store.commit("load", null);
    router.replace("/");
    Object.assign(form, blank());
  }
}
</script>
<template>
  <div v-if="!d" class="login">
    <form :class="{ signup: registering }" @submit.prevent="submit">
      <div>
        <small>衡信　/　智能财务风控</small>
        <h1>{{ registering ? "创建个人账户" : "登录工作台" }}</h1>
        <p>
          {{
            mode.demo
              ? "演示环境 · 初始账号 staff、audit、admin，密码 demo123"
              : "MySQL · 使用个人账号登录"
          }}
          · {{ mode.cache === "redis" ? "Redis" : "内存缓存" }}
        </p>
      </div>
      <el-alert
        v-if="notice"
        type="success"
        :title="notice"
        :closable="false"
      />
      <label
        >登录账号<el-input
          v-model.trim="form.login"
          placeholder="字母开头，3 至 32 位"
          maxlength="32"
          autocomplete="username"
      /></label>
      <div :class="{ pair: registering }">
        <label
          >密码<el-input
            v-model="form.password"
            type="password"
            :placeholder="registering ? '至少 8 位' : '请输入密码'"
            show-password
            maxlength="128"
            :autocomplete="registering ? 'new-password' : 'current-password'"
        /></label>
        <label v-if="registering"
          >确认密码<el-input
            v-model="repeat"
            type="password"
            show-password
            autocomplete="new-password"
            maxlength="128"
            placeholder="再次输入"
        /></label>
      </div>
      <template v-if="registering">
        <div class="pair">
          <label
            >姓名<el-input
              v-model="form.name"
              maxlength="40"
              placeholder="真实姓名"
          /></label>
          <label
            >所属部门<el-select v-model="form.dept" placeholder="请选择部门"
              ><el-option
                v-for="dep in departments"
                :key="dep.id"
                :value="dep.id"
                :label="dep.name" /></el-select
          ></label>
          <label
            >岗位<el-input
              v-model="form.job"
              maxlength="40"
              placeholder="例如 财务助理"
          /></label>
          <label
            >申请角色<el-select v-model="form.target"
              ><el-option
                v-for="(label, key) in roles"
                :key="key"
                :value="key"
                :label="label" /></el-select
          ></label>
          <label
            >联系电话<el-input
              v-model="form.phone"
              maxlength="24"
              placeholder="手机与邮箱至少填一项"
          /></label>
          <label
            >邮箱<el-input
              v-model="form.email"
              maxlength="100"
              placeholder="name@example.com"
          /></label>
        </div>
        <label v-if="form.target !== 'staff'"
          >申请理由 · 管理员通过前按员工权限登录<el-input
            v-model="form.reason"
            maxlength="160"
            placeholder="说明岗位职责与申请原因"
        /></label>
      </template>
      <el-button type="primary" native-type="submit" :loading="busy">{{
        registering ? "注册并创建档案" : "登录工作台"
      }}</el-button>
      <button type="button" class="switch" @click="toggle" :disabled="busy">
        {{ registering ? "已有账号，返回登录" : "没有账号？注册个人账户" }}
      </button>
    </form>
  </div>
  <template v-else>
    <header>
      <h2>衡信 <span>智能财务风控</span></h2>
      <div class="account-actions">
        <router-link class="identity" to="/profile" :title="[d.profile.department, d.profile.name, roles[d.role]].join(' · ')">
          <span class="department">{{ d.profile.department }}</span>
          <span class="account-name">{{ d.profile.name }}</span>
          <span class="account-role">{{ roles[d.role] }}</span>
        </router-link>
        <button type="button" class="sign-out" @click="logout">
          <svg aria-hidden="true" width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
            <path d="M10 4H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h5M10 12h11m-5-5 5 5-5 5"/>
          </svg>
          退出登录
        </button>
      </div>
    </header>
    <aside>
      <div v-for="g in groups" :key="g[0]">
        <small>{{ g[0] }}</small>
        <router-link v-for="m in g.slice(1)" :key="m[0]" :to="m[0]"
          >{{ m[1] }} <em v-if="m[2]">{{ m[2] }}</em></router-link
        >
      </div>
    </aside>
    <main>
      <div class="row top">
        <h2>
          {{
            route.path === "/access" && d.role === "admin"
              ? "权限审批"
              : route.name
          }}
        </h2>
        <div>
          <el-button @click="refresh().catch(warn)">刷新数据</el-button>
          <el-button
            v-if="d.role === 'staff'"
            type="primary"
            @click="router.push('/apply')"
            >＋ 新建报销</el-button
          >
        </div>
      </div>
      <router-view v-if="allowed" :key="route.fullPath" :d="d" />
      <el-empty v-else description="当前角色无权访问该页面"
        ><router-link to="/">返回工作台</router-link></el-empty
      >
    </main>
  </template>
</template>
