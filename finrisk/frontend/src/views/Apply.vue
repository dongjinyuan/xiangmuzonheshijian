<script setup>
// d 当前账号数据，id 原单号（0 为新单），fields 可恢复字段，revision 草稿版本。文件不写入草稿。
import { reactive, ref, onMounted } from "vue";
import { useRoute, useRouter } from "vue-router";
import { ElMessage } from "element-plus";
import { http, post, store, warn } from "../api";
const { d } = defineProps(["d"]),
  router = useRouter(),
  id = Number(useRoute().params.id || 0);
const old = d.claims.find((c) => c.id === id);
const allowed =
  d.role === "staff" && (id === 0 || ["已驳回", "已撤回"].includes(old?.state));
const fields = reactive({
  vendor: "",
  category: Object.keys(d.limits)[0],
  amount: "",
  invoice: "",
  purpose: "",
});
const revision = ref(""),
  file = ref(null),
  busy = ref(false),
  ready = ref(false),
  message = ref("");
const path = "/drafts/" + id;
async function load() {
  busy.value = true;
  try {
    const draft = await http.get(path);
    revision.value = draft.revision || "";
    const values = draft.fields ? JSON.parse(draft.fields) : old || {};
    for (const key of Object.keys(fields))
      fields[key] = String(
        values[key] ?? (key === "category" ? Object.keys(d.limits)[0] : "")
      );
    message.value = revision.value
      ? "已恢复草稿，请重新选择附件。"
      : "草稿最多保留 24 小时，缓存重启后可能丢失。附件仅随正式申请提交。";
    ready.value = true;
  } catch (e) {
    warn(e);
  } finally {
    busy.value = false;
  }
}
onMounted(() => {
  if (allowed) load();
});
async function save() {
  const result = await http.put(path, { ...fields, revision: revision.value });
  revision.value = result.revision;
  message.value =
    "已保存 · " +
    new Date().toLocaleTimeString() +
    "，草稿最多保留 24 小时，缓存重启后可能丢失。";
}
async function perform(submit) {
  if (busy.value) return;
  busy.value = true;
  try {
    if (submit && (!file.value || file.value.size > 8388608))
      throw Error("请选择不超过 8 MB 的发票文件");
    await save();
    if (!submit) return;
    const body = new FormData();
    for (const [k, v] of Object.entries(fields)) body.append(k, v);
    if (id) body.append("id", id);
    body.append("attachment", file.value);
    body.append("draftVersion", revision.value);
    const result = await post(id ? "resubmit" : "submit", body);
    store.commit("load", result);
    if (result.draftWarning) ElMessage.warning(result.draftWarning);
    ElMessage.success("已提交 BX" + result.savedId);
    router.push("/claims");
  } catch (e) {
    warn(e);
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <div v-if="allowed" class="two">
    <section class="panel">
      <h3>{{ id ? "修改 BX" + id : "新建申请" }}</h3>
      <el-form label-position="top" :disabled="busy || !ready">
        <el-form-item label="收款商户"
          ><el-input v-model="fields.vendor" maxlength="80"
        /></el-form-item>
        <el-form-item label="费用类别"
          ><el-select v-model="fields.category"
            ><el-option
              v-for="(v, k) in d.limits"
              :key="k"
              :value="k" /></el-select
        ></el-form-item>
        <el-form-item label="金额（元）"
          ><el-input v-model="fields.amount" inputmode="decimal"
        /></el-form-item>
        <el-form-item label="发票号"
          ><el-input
            v-model="fields.invoice"
            maxlength="40"
            placeholder="4–40 位字母、数字或短横线"
        /></el-form-item>
        <el-form-item label="报销事由"
          ><el-input
            type="textarea"
            v-model="fields.purpose"
            maxlength="160"
            show-word-limit
        /></el-form-item>
        <el-form-item label="发票原件 · 必填"
          ><input
            type="file"
            accept=".jpg,.jpeg,.pdf,.png"
            :disabled="busy"
            @change="file = $event.target.files[0]"
        /></el-form-item>
        <el-button @click="perform(false)">暂存草稿</el-button
        ><el-button type="primary" @click="perform(true)" :loading="busy"
          >提交报销</el-button
        >
      </el-form>
    </section>
    <div>
      <section class="panel">
        <h3>
          过程保护 ·
          {{ store.state.mode.cache === "redis" ? "Redis" : "演示内存" }}
        </h3>
        <p>{{ message }}</p>
        <el-button :disabled="busy" @click="load">重新读取并覆盖表单</el-button>
      </section>
      <section class="panel">
        <h3>填报检查</h3>
        <p>{{ fields.category }} 单笔限额 ¥ {{ d.limits[fields.category] }}</p>
        <el-alert
          v-if="Number(fields.amount) > d.limits[fields.category]"
          title="申请超限，请在事由里说明原因"
          type="warning"
          :closable="false"
        />
        <p>
          支持 JPG、PNG 或不超过 5 页的 PDF，单个文件最大 8
          MB。退回后重提会保留旧版本。
        </p>
        <p v-if="old">
          上次意见　{{ d.events.find((e) => e.id === id)?.opinion }}
        </p>
      </section>
    </div>
  </div>
  <el-empty v-else description="当前账号或状态不能编辑该单据" />
</template>
