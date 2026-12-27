<script setup>
// queue 可见队列，c 选中单据，rev 附件下标，url 原件预览地址，consent 单次外发授权。
import { ref, computed, watch, onUnmounted } from "vue";
import { useRoute, useRouter } from "vue-router";
import { ElMessage } from "element-plus";
import { action, store, post, http, money, warn } from "../api";
const props = defineProps(["d"]),
  router = useRouter(),
  route = useRoute();
const queue = computed(() =>
  [...props.d.claims].sort(
    (a, b) =>
      Number(!!action(props.d.role, b)) - Number(!!action(props.d.role, a))
  )
);
const c = computed(() =>
  route.params.id
    ? queue.value.find((x) => x.id === Number(route.params.id))
    : queue.value[0]
);
const info = ref(null),
  url = ref(""),
  rev = ref(0),
  opinion = ref(""),
  provider = ref("local"),
  consent = ref(false),
  busy = ref(false);
const file = computed(() => info.value?.files[rev.value]),
  role = computed(() => props.d.role);
const task = computed(() => (c.value ? action(role.value, c.value) : ""));
const names = {
  local: "本地模型",
  deepseek: "DeepSeek",
  doubao: "火山方舟",
  gpt: "OpenAI GPT",
};
let stopped = false;
function release() {
  if (url.value) URL.revokeObjectURL(url.value);
  url.value = "";
}
onUnmounted(() => {
  stopped = true;
  release();
});
watch(
  c,
  async (row) => {
    if (!row) return;
    info.value = null;
    rev.value = 0;
    consent.value = false;
    try {
      const result = await post("invoice/info", { id: row.id });
      if (!stopped && c.value === row) info.value = result;
    } catch (e) {
      warn(e);
    }
  },
  { immediate: true }
);
watch(file, async (f) => {
  release();
  consent.value = false;
  if (!f) return;
  try {
    const blob = await http.get("/invoice/download", {
      params: { id: c.value.id, fileId: f.fileId },
      responseType: "blob",
    });
    if (!blob.type.startsWith(f.mime)) throw Error("原件不可用，请刷新");
    if (!stopped && f === file.value) url.value = URL.createObjectURL(blob);
  } catch (e) {
    warn(e);
  }
});
async function ask() {
  busy.value = true;
  const f = file.value;
  try {
    const advice = await http.post("/claims/" + c.value.id + "/reviews", {
      fileId: f.fileId,
      provider: provider.value,
      consent: consent.value,
    });
    if (!stopped && f === file.value)
      info.value.reports[f.fileId].unshift(advice);
  } catch (e) {
    warn(e);
  } finally {
    busy.value = false;
    consent.value = false;
  }
}
// 审批和登记由服务端再次检查身份与单据状态，模型无写入审批权限。
async function handle(state) {
  const row = c.value;
  const op = {
    staff: "withdraw",
    audit: row.state === "已通过" ? "pay" : "review",
    admin: row.state === "已付款" ? "archive" : "confirm",
  }[role.value];
  busy.value = true;
  try {
    const result = await post(op, {
      id: row.id,
      state,
      opinion: opinion.value,
      reference: opinion.value,
    });
    store.commit("load", result);
    ElMessage.success("已更新处理记录");
    router.push("/todo");
  } catch (e) {
    warn(e);
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <el-empty v-if="!c" description="暂无可查看的报销申请" />
  <template v-else>
    <section class="panel">
      <el-select
        :disabled="busy"
        :model-value="c.id"
        @change="(id) => router.push('/review/' + id)"
        filterable
      >
        <el-option
          v-for="x in queue"
          :key="x.id"
          :value="x.id"
          :label="
            'BX' +
            x.id +
            ' · ' +
            x.vendor +
            ' · ' +
            x.state +
            ' · ¥ ' +
            money(x.amount)
          "
      /></el-select>
    </section>
    <div class="two">
      <div>
        <section class="panel">
          <h3>发票原件</h3>
          <template v-if="file">
            <el-select v-model="rev" :disabled="busy"
              ><el-option
                v-for="(f, i) in info.files"
                :key="f.fileId"
                :value="i"
                :label="
                  'V' +
                  f.revision +
                  ' · ' +
                  f.name +
                  (i ? '（历史）' : '（当前）')
                "
            /></el-select>
            <template v-if="url"
              ><p><a :href="url" :download="file.name">下载原件</a></p>
              <embed
                v-if="file.mime === 'application/pdf'"
                :src="url"
                type="application/pdf"
                width="100%"
                height="490" />
              <img v-else :src="url" alt="发票原件" style="width: 100%"
            /></template>
            <h3>票面识别</h3>
            <pre>{{ file.text || "未识别到文字，请手工核对" }}</pre>
          </template>
          <p v-else>{{ info ? "该历史申请没有附件" : "读取中…" }}</p>
        </section>
        <section class="panel">
          <h3>处理时间线</h3>
          <div
            v-for="(e, i) in d.events.filter((e) => e.id === c.id)"
            :key="i"
            class="event"
          >
            <strong>{{ e.action }} · {{ d.names[e.actor] }}</strong
            >　<small>{{ e.time }}</small>
            <p>{{ e.opinion }}</p>
          </div>
        </section>
      </div>
      <div>
        <section class="panel">
          <div class="row">
            <h2>¥ {{ money(c.amount) }}</h2>
            <el-tag>{{ c.state }}</el-tag>
          </div>
          <p>{{ c.vendor }} · {{ c.category }} · {{ c.invoice }}</p>
          <p>{{ c.purpose }}</p>
          <h3>规则与 KNN　{{ c.score }} 分</h3>
          <p>{{ c.evidence }}</p>
        </section>
        <section
          class="panel"
          v-if="role !== 'staff' && c.owner !== d.user && info && file"
        >
          <h3>AI 辅助核验</h3>
          <el-select
            v-model="provider"
            @change="consent = false"
            :disabled="busy"
            ><el-option
              v-for="(p, k) in info.providers"
              :key="k"
              :value="k"
              :label="names[k] + ' · ' + (p.model || '未配置')"
          /></el-select>
          <p v-if="provider !== 'local'">
            <label
              ><input type="checkbox" v-model="consent" /> 同意向{{
                names[provider]
              }}发送商户、票号、金额、分类、事由、风险依据和识别文字。可能含个人信息，不发送原件。</label
            >
          </p>
          <p v-else>仅调用本机服务。模型建议不改变审批状态。</p>
          <p v-if="!info.providers[provider]?.configured">
            请联系管理员，在模型配置中设置平台密钥和模型。
          </p>
          <el-button
            :disabled="
              rev !== 0 ||
              !info.providers[provider]?.configured ||
              (provider !== 'local' && !consent)
            "
            :loading="busy"
            @click="ask"
            >生成审核建议</el-button
          >
          <div v-for="(a, i) in info.reports[file.fileId]" :key="i">
            <p>{{ names[a.provider] }} · {{ a.model }} · {{ a.time }}</p>
            <pre>{{ a.report }}</pre>
          </div>
        </section>
        <section
          class="panel"
          v-if="!rev && (task || (role === 'staff' && c.state === '待复核'))"
        >
          <h3>{{ task || "撤回申请" }}</h3>
          <el-button
            v-if="task === '修改重提'"
            @click="router.push('/apply/' + c.id)"
            >修改并上传新版发票</el-button
          >
          <template v-else
            ><el-input
              v-if="task"
              v-model="opinion"
              maxlength="160"
              :placeholder="
                task === '登记付款'
                  ? '仅登记线下付款凭证号，不会转账'
                  : '填写处理意见'
              "
            />
            <p>
              <el-button
                type="primary"
                :loading="busy"
                @click="handle('已通过')"
                >{{
                  task === "财务复核" && c.score >= 70
                    ? "转审计复审"
                    : task.endsWith("复核") || task === "风险复审"
                    ? "通过"
                    : task || "确认撤回"
                }}</el-button
              >
              <el-button
                v-if="['财务复核', '风险复审'].includes(task)"
                :disabled="busy"
                @click="handle('已驳回')"
                >驳回修改</el-button
              >
            </p></template
          >
        </section>
      </div>
    </div>
  </template>
</template>
