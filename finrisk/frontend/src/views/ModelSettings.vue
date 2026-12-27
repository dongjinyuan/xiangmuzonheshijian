<script setup>
// list 各平台公开的模型名和状态。密钥仅在本次保存时提交，不写入浏览器存储。
import { ref, watch } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import { http, warn } from "../api";
const props = defineProps(["d"]),
  list = ref({}),
  busy = ref(false),
  testing = ref(""),
  diagnostics = ref({});
// savedModel 是已生效的模型 ID。输入框发生变化后需先保存再测试，避免误用旧配置。
const savedModel = ref({});
const dirty = (id, p) => !!p.key || p.model !== savedModel.value[id];
async function test(id, p) {
  if (busy.value || dirty(id, p)) return;
  if (id !== "local") {
    try {
      await ElMessageBox.confirm(
        "将向" +
          platforms[id][0] +
          "发送一份虚构的 120 元办公采购样例，不含业务数据。可能调用 1 至 2 次并产生费用，是否继续？",
        "测试 " + p.model,
        { confirmButtonText: "发送测试", cancelButtonText: "取消" }
      );
    } catch {
      return;
    }
  }
  busy.value = true;
  testing.value = id;
  delete diagnostics.value[id];
  try {
    const r = await http.post("/models/" + id + "/test", {
      consent: id !== "local",
    });
    diagnostics.value[id] = {
      type: "success",
      text:
        r.model +
        " 返回有效内容，用时 " +
        r.elapsedMs +
        " 毫秒，" +
        r.characters +
        " 字符 · " +
        (r.toolUsed ? "已调用核对工具" : "模型直接回答") +
        "。未写入审核记录。",
    };
  } catch (e) {
    diagnostics.value[id] = { type: "error", text: e.message };
  } finally {
    busy.value = false;
    testing.value = "";
  }
}
const platforms = {
  deepseek: ["DeepSeek 直连", "api.deepseek.com"],
  doubao: ["火山方舟 · 豆包平台", "ark.cn-beijing.volces.com"],
  gpt: ["OpenAI GPT", "api.openai.com"],
  local: ["本地模型", "本机 Chat Completions"],
};
async function load() {
  try {
    list.value = await http.get("/models");
    savedModel.value = Object.fromEntries(
      Object.entries(list.value).map(([id, p]) => [id, p.model])
    );
    diagnostics.value = {};
  } catch (e) {
    warn(e);
  }
}
watch(() => props.d, load, { immediate: true });
async function save(id, p, clear = false) {
  busy.value = true;
  try {
    const result = await http.put("/models/" + id, {
      model: p.model,
      key: p.key || "",
      clear: clear ? "yes" : "no",
    });
    list.value[id] = result[id];
    savedModel.value[id] = result[id].model;
    delete diagnostics.value[id];
    ElMessage.success("本次运行配置已更新");
  } catch (e) {
    warn(e);
  } finally {
    p.key = "";
    busy.value = false;
  }
}
</script>
<template>
  <section class="panel">
    <h3>模型服务</h3>
    <p>
      规则与近邻评分始终保留。审核人选择云端服务后，需单独确认每次发送的数据。保存配置后，可用虚构票据测试连接。已配置只表示字段齐全。
    </p>
    <el-alert
      :closable="false"
      type="info"
      :title="
        d.demo
          ? '演示模式只读。请在 MySQL 模式配置。'
          : '密钥仅保存在后端内存，重启后恢复环境变量。请使用轮换后的密钥，并确认所属平台。'
      "
    />
  </section>
  <div class="two">
    <section v-for="(p, id) in list" :key="id" class="panel">
      <div class="row">
        <h3>{{ platforms[id][0] }}</h3>
        <el-tag :type="p.configured ? 'success' : 'info'">{{
          p.configured ? "已配置" : "未配置"
        }}</el-tag>
      </div>
      <p>{{ platforms[id][1] }}</p>
      <el-form label-position="top" :disabled="busy || d.demo">
        <el-form-item label="模型或接入点 ID"
          ><el-input v-model.trim="p.model" maxlength="140"
        /></el-form-item>
        <el-form-item label="API 密钥"
          ><el-input
            v-model="p.key"
            type="password"
            autocomplete="new-password"
            placeholder="留空保留当前密钥"
        /></el-form-item>
        <el-button type="primary" @click="save(id, p)">本次运行使用</el-button>
        <el-button
          @click="test(id, p)"
          :loading="testing === id"
          :disabled="!p.configured || dirty(id, p)"
          >测试连接</el-button
        >
        <el-popconfirm
          title="仅清除当前进程中的密钥，确认继续？"
          @confirm="save(id, p, true)"
          ><template #reference
            ><el-button>清除密钥</el-button></template
          ></el-popconfirm
        >
      </el-form>
      <p v-if="dirty(id, p)">先点击“本次运行使用”，再测试新配置。</p>
      <el-alert
        v-else-if="diagnostics[id]"
        style="margin-top: 14px"
        :closable="false"
        show-icon
        :type="diagnostics[id].type"
        :title="diagnostics[id].text"
      />
    </section>
  </div>
</template>
