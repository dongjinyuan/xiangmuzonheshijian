<script setup>
// page 当前功能，me 个人档案，people 下级人员，requests 权限审批历史。
import { computed, ref, reactive, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { ElMessage, ElMessageBox } from "element-plus";
import { http, roles, store, refresh, warn } from "../api";
const props = defineProps(["d"]),
  page = useRoute().path,
  router = useRouter();
const me = computed(() => props.d.profile),
  admin = computed(() => props.d.role === "admin");
const people = ref([]),
  departments = ref([]),
  requests = ref([]),
  busy = ref(false),
  loaded = ref(false);
const search = ref(""),
  group = ref(""),
  filter = ref("全部");
const personal = reactive({ name: "", phone: "", email: "", job: "" });
const secret = reactive({ oldPassword: "", password: "", confirm: "" });
const apply = reactive({
  target: props.d.role === "staff" ? "audit" : "admin",
  reason: "",
});
const dept = reactive({ id: "", name: "", contact: "" });
const selected = ref(null),
  dialog = ref(false);
const pending = computed(() =>
  requests.value.filter((x) => x.decision === "待审批")
);
const visible = computed(() =>
  people.value.filter(
    (p) =>
      (!group.value || p.dept === group.value) &&
      [p.name, p.login, p.id, p.job, p.department]
        .join(" ")
        .toLowerCase()
        .includes(search.value.trim().toLowerCase())
  )
);
const history = computed(() =>
  requests.value.filter(
    (r) => filter.value === "全部" || r.decision === filter.value
  )
);
async function load() {
  try {
    const center = await http.get("/accounts/center");
    people.value = center.people;
    departments.value = center.departments;
    requests.value = center.requests;
    for (const key in personal) personal[key] = center.profile[key];
    loaded.value = true;
  } catch (e) {
    warn(e);
  }
}
watch(() => props.d, load, { immediate: true });
async function save(op, data) {
  if (busy.value) return;
  busy.value = true;
  try {
    await http.post("/accounts/" + op, data);
    if (op === "password") {
      sessionStorage.removeItem("token");
      store.commit("load", null);
      router.replace("/");
      ElMessage.success("密码已更新，请重新登录");
      return;
    }
    dialog.value = false;
    if (op === "department")
      Object.assign(dept, { id: "", name: "", contact: "" });
    if (op === "request") apply.reason = "";
    ElMessage.success(op === "request" ? "申请已提交" : "已保存");
    await refresh();
  } catch (e) {
    warn(e);
  } finally {
    busy.value = false;
  }
}
function password() {
  if (secret.password !== secret.confirm)
    return ElMessage.error("两次新密码不一致");
  save("password", {
    oldPassword: secret.oldPassword,
    password: secret.password,
  });
}
function edit(row) {
  selected.value = { ...row, enabled: row.enabled ? "1" : "0", revoke: false };
  dialog.value = true;
}
async function manage() {
  const p = selected.value;
  try {
    await ElMessageBox.confirm(
      "确认更新 " + p.login + " 的部门和权限？该用户需要重新登录。",
      "更新人员档案",
      { type: "warning" }
    );
    await save("manage", {
      id: p.id,
      dept: p.dept,
      enabled: p.enabled,
      revoke: p.revoke ? "yes" : "no",
    });
  } catch {}
}
async function decide(row, decision) {
  try {
    const { value } = await ElMessageBox.prompt(
      row.name +
        "（" +
        row.login +
        "）申请成为" +
        roles[row.target] +
        (decision === "已通过" && row.target === "admin"
          ? "，将获得审批、人员与模型管理权限。"
          : "。"),
      decision === "已通过" ? "确认授权" : "驳回申请",
      {
        inputPlaceholder: "填写审批意见",
        inputPattern: /^.{1,160}$/,
        inputErrorMessage: "请输入 1 至 160 字意见",
        confirmButtonText: decision === "已通过" ? "确认通过" : "确认驳回",
      }
    );
    await save("decide", { id: row.id, decision, opinion: value });
  } catch {}
}
</script>
<template>
  <div v-if="page === '/profile'" class="two">
    <section class="panel">
      <div class="row">
        <h3>个人基础档案</h3>
        <el-tag>{{ roles[me.role] }}</el-tag>
      </div>
      <div class="record-id">
        <small>永久识别码</small><code>{{ me.id }}</code>
      </div>
      <p>{{ me.login }}　·　{{ me.department }}　·　{{ me.created }} 注册</p>
      <el-form label-position="top" :disabled="busy || !loaded">
        <div class="pair">
          <el-form-item label="姓名"
            ><el-input v-model="personal.name" maxlength="40"
          /></el-form-item>
          <el-form-item label="岗位"
            ><el-input v-model="personal.job" maxlength="40"
          /></el-form-item>
          <el-form-item label="联系电话"
            ><el-input v-model="personal.phone" maxlength="24"
          /></el-form-item>
          <el-form-item label="邮箱"
            ><el-input v-model="personal.email" maxlength="100"
          /></el-form-item>
        </div>
        <p>手机和邮箱至少填写一项。需要调动部门时请联系管理员。</p>
        <el-button type="primary" @click="save('profile', personal)"
          >保存档案</el-button
        >
      </el-form>
    </section>
    <section class="panel">
      <h3>修改密码</h3>
      <p>修改后所有设备上的旧登录将失效。</p>
      <el-form label-position="top" :disabled="busy">
        <el-form-item label="原密码"
          ><el-input
            v-model="secret.oldPassword"
            type="password"
            show-password
            autocomplete="current-password"
        /></el-form-item>
        <el-form-item label="新密码"
          ><el-input
            v-model="secret.password"
            type="password"
            show-password
            autocomplete="new-password"
            maxlength="128"
            placeholder="至少 8 位"
        /></el-form-item>
        <el-form-item label="确认新密码"
          ><el-input
            v-model="secret.confirm"
            type="password"
            show-password
            autocomplete="new-password"
        /></el-form-item>
        <el-button @click="password">更新密码</el-button>
      </el-form>
    </section>
  </div>
  <section v-else-if="page === '/people'" class="panel">
    <div class="row">
      <h3>
        {{ admin ? "员工与财务复核员" : "报销员工" }} · {{ visible.length }} 人
      </h3>
      <div class="filters">
        <el-input
          v-model="search"
          clearable
          placeholder="姓名、登录名、岗位或识别码"
        />
        <el-select v-model="group" clearable placeholder="全部部门"
          ><el-option
            v-for="x in departments"
            :key="x.id"
            :label="x.name"
            :value="x.id"
        /></el-select>
      </div>
    </div>
    <el-table :data="visible" row-key="id" stripe>
      <el-table-column label="姓名 / 登录名" min-width="145"
        ><template #default="{ row }"
          ><b>{{ row.name }}</b
          ><br /><small>{{ row.login }}</small></template
        ></el-table-column
      >
      <el-table-column label="部门 / 岗位" min-width="145"
        ><template #default="{ row }"
          >{{ row.department }}<br /><small>{{ row.job }}</small></template
        ></el-table-column
      >
      <el-table-column label="角色" min-width="110"
        ><template #default="{ row }">{{
          roles[row.role]
        }}</template></el-table-column
      >
      <el-table-column label="联系方式" min-width="190"
        ><template #default="{ row }"
          >{{ row.phone || "—" }}<br /><small>{{
            row.email || "—"
          }}</small></template
        ></el-table-column
      >
      <el-table-column label="状态" width="82"
        ><template #default="{ row }"
          ><el-tag :type="row.enabled ? 'success' : 'info'">{{
            row.enabled ? "在用" : "停用"
          }}</el-tag></template
        ></el-table-column
      >
      <el-table-column label="操作" width="170" fixed="right"
        ><template #default="{ row }">
          <el-button link type="primary" @click="edit(row)">{{
            admin ? "管理档案" : "查看档案"
          }}</el-button>
          <el-button
            link
            type="primary"
            @click="router.push({ path: '/claims', query: { owner: row.id } })"
            >报销记录</el-button
          >
        </template></el-table-column
      >
    </el-table>
    <el-dialog v-model="dialog" title="人员基础档案" width="min(510px,94vw)">
      <div v-if="selected">
        <h3>
          {{ selected.name }} · {{ selected.login }} ·
          {{ roles[selected.role] }}
        </h3>
        <div class="record-id">
          <small>永久识别码</small><code>{{ selected.id }}</code>
        </div>
        <p>{{ selected.job }}　·　{{ selected.created }} 注册</p>
        <p>
          {{ selected.phone || "未填写电话" }}　{{
            selected.email || "未填写邮箱"
          }}
        </p>
        <el-form label-position="top" :disabled="!admin || busy">
          <el-form-item label="所属部门"
            ><el-select v-model="selected.dept"
              ><el-option
                v-for="x in departments"
                :key="x.id"
                :label="x.name"
                :value="x.id" /></el-select
          ></el-form-item>
          <el-form-item label="账户状态"
            ><el-radio-group v-model="selected.enabled"
              ><el-radio value="1">启用</el-radio
              ><el-radio value="0">停用</el-radio></el-radio-group
            ></el-form-item
          >
          <el-checkbox
            v-if="admin && selected.role === 'audit'"
            v-model="selected.revoke"
            >收回复核权限，恢复为报销员工</el-checkbox
          >
        </el-form>
      </div>
      <template #footer
        ><el-button @click="dialog = false">关闭</el-button
        ><el-button v-if="admin" type="primary" @click="manage"
          >保存变更</el-button
        ></template
      >
    </el-dialog>
  </section>
  <div v-else-if="page === '/departments'" class="two">
    <section class="panel">
      <h3>部门档案 · {{ departments.length }}</h3>
      <el-table :data="departments"
        ><el-table-column prop="name" label="部门名称" min-width="120" />
        <el-table-column prop="contact" label="办公联系方式" min-width="145" />
        <el-table-column width="72"
          ><template #default="{ row }"
            ><el-button link type="primary" @click="Object.assign(dept, row)"
              >编辑</el-button
            ></template
          ></el-table-column
        ></el-table
      >
    </section>
    <section class="panel">
      <h3>{{ dept.id ? "编辑部门" : "新建部门" }}</h3>
      <div v-if="dept.id" class="record-id">
        <small>部门编号</small><code>{{ dept.id }}</code>
      </div>
      <el-form label-position="top"
        ><el-form-item label="部门名称"
          ><el-input v-model="dept.name" maxlength="60"
        /></el-form-item>
        <el-form-item label="办公联系方式"
          ><el-input
            v-model="dept.contact"
            maxlength="80"
            placeholder="办公电话或部门邮箱"
        /></el-form-item>
        <el-button
          type="primary"
          :loading="busy"
          @click="save('department', dept)"
          >保存部门</el-button
        >
        <el-button
          @click="Object.assign(dept, { id: '', name: '', contact: '' })"
          >清空</el-button
        ></el-form
      >
    </section>
  </div>
  <template v-else-if="page === '/access'">
    <section v-if="!admin" class="panel">
      <h3>申请更高权限</h3>
      <p v-if="pending.length">申请已提交，请等待管理员决定。</p>
      <template v-else>
        <p>
          通过后需重新登录。岗位权限将切换，员工填报入口将关闭，请先处理尚未提交的草稿。
        </p>
        <div class="filters">
          <el-select v-model="apply.target"
            ><el-option
              v-if="d.role === 'staff'"
              label="财务复核员"
              value="audit" /><el-option label="审计管理员" value="admin"
          /></el-select>
          <el-input
            v-model="apply.reason"
            maxlength="160"
            placeholder="填写申请理由"
          />
          <el-button
            type="primary"
            :disabled="busy || !loaded"
            @click="save('request', apply)"
            >提交申请</el-button
          >
        </div></template
      >
    </section>
    <section class="panel">
      <div class="row">
        <h3>
          {{ admin ? "权限审批记录" : "我的申请" }} · 待审批
          {{ pending.length }}
        </h3>
        <el-radio-group v-model="filter"
          ><el-radio-button
            v-for="x in ['全部', '待审批', '已通过', '已驳回']"
            :key="x"
            :value="x"
            >{{ x }}</el-radio-button
          ></el-radio-group
        >
      </div>
      <el-table :data="history" stripe>
        <el-table-column label="申请人" min-width="148"
          ><template #default="{ row }"
            >{{ row.name }} · {{ row.login }}<br /><small>{{
              row.department
            }}</small></template
          ></el-table-column
        >
        <el-table-column label="申请角色" min-width="132"
          ><template #default="{ row }"
            >{{ roles[row.target] }}<br /><small>{{
              row.created
            }}</small></template
          ></el-table-column
        >
        <el-table-column label="申请理由" prop="reason" min-width="142" />
        <el-table-column label="状态" width="100"
          ><template #default="{ row }"
            ><el-tag
              :type="
                row.decision === '已通过'
                  ? 'success'
                  : row.decision === '已驳回'
                  ? 'danger'
                  : 'warning'
              "
              >{{ row.decision }}</el-tag
            ></template
          ></el-table-column
        >
        <el-table-column label="审批人 / 意见" min-width="170"
          ><template #default="{ row }">
            <template v-if="admin && row.decision === '待审批'"
              ><el-button
                link
                type="primary"
                :disabled="busy"
                @click="decide(row, '已通过')"
                >通过</el-button
              ><el-button
                link
                type="danger"
                :disabled="busy"
                @click="decide(row, '已驳回')"
                >驳回</el-button
              ></template
            >
            <template v-else
              >{{ row.reviewer || "—" }} {{ row.opinion }}<br /><small>{{
                row.decided
              }}</small></template
            ></template
          ></el-table-column
        >
      </el-table>
    </section>
  </template>
</template>
