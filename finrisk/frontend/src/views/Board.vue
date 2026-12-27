<script setup>
// rows 筛选结果，band 风险档位，todo 当前角色待办，paid 已登记付款的单据。
import { ref, computed } from "vue";
import { useRoute } from "vue-router";
import { money, action } from "../api";
const props = defineProps(["d"]),
  route = useRoute(),
  page = route.path;
const keyword = ref(route.query.vendor || ""),
  status = ref(""),
  level = ref("");
const all = computed(() =>
  route.query.owner
    ? props.d.claims.filter((c) => c.owner === route.query.owner)
    : props.d.claims
);
const band = (c) =>
  c.score >= 70 ? "高风险" : c.score >= 35 ? "中风险" : "低风险";
const todo = (c) => !!action(props.d.role, c);
const risky = (c) => c.score >= 35 && ["待复核", "待复审"].includes(c.state);
const rows = computed(() =>
  all.value.filter(
    (c) =>
      (page === "/" || page === "/todo"
        ? todo(c)
        : page === "/risk"
        ? risky(c)
        : true) &&
      (!status.value || c.state === status.value) &&
      (!level.value || band(c) === level.value) &&
      ("BX" + c.id + c.invoice + c.vendor + props.d.names[c.owner])
        .toLowerCase()
        .includes(keyword.value.trim().toLowerCase())
  )
);
// 按分累加以免小数尾差。付款与申请金额分别统计。
const sum = (cs) =>
  cs.reduce((a, c) => a + Math.round(c.amount * 100), 0) / 100;
const paid = (c) => ["已付款", "已归档"].includes(c.state);
const cards = computed(() => [
  ["累计申请金额", "¥ " + money(sum(all.value)), "/claims"],
  ["已登记付款", "¥ " + money(sum(all.value.filter(paid))), "/analysis"],
  ["我的待办", all.value.filter(todo).length, "/todo"],
  ["未结风险", all.value.filter(risky).length, "/risk"],
]);
function group(key) {
  const map = new Map();
  for (const c of all.value) {
    if (!map.has(c[key])) map.set(c[key], []);
    map.get(c[key]).push(c);
  }
  return [...map]
    .map(([name, cs]) => ({
      name,
      count: cs.length,
      total: sum(cs),
      paid: sum(cs.filter(paid)),
      high: cs.filter((c) => c.score >= 70).length,
    }))
    .sort((a, b) => b.total - a.total);
}
const categories = computed(() => group("category"));
</script>
<template>
  <section v-if="page === '/'" class="panel welcome">
    <div>
      <small>{{ d.profile.department }} · {{ d.profile.job }}</small>
      <h3>
        {{ d.profile.name }}，{{
          d.role === "staff"
            ? "在这里填写报销、跟踪进度"
            : d.role === "audit"
            ? "请核对待复核的票据与付款凭证"
            : "请核验高风险单据与权限申请"
        }}
      </h3>
    </div>
    <router-link
      class="shortcut"
      :to="
        d.role === 'admin'
          ? '/access'
          : d.role === 'audit'
          ? '/review'
          : '/profile'
      "
      >{{
        d.role === "admin"
          ? "审批权限申请"
          : d.role === "audit"
          ? "进入审核中心"
          : "查看个人档案"
      }}
      <svg aria-hidden="true" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
        <path d="M4 12h16m-6-6 6 6-6 6"/>
      </svg>
    </router-link>
  </section>
  <section class="panel" v-if="route.query.owner">
    当前申请人　{{
      d.names[route.query.owner] || route.query.owner
    }}　<router-link to="/claims">查看全部单据</router-link>
  </section>
  <template v-if="['/', '/analysis'].includes(page)">
    <div class="cards">
      <router-link
        v-for="(item, i) in cards"
        :key="i"
        :to="item[2]"
        class="panel"
        ><small>{{ item[0] }}</small
        ><b>{{ item[1] }}</b></router-link
      >
    </div>
    <div class="two">
      <section class="panel">
        <h3>费用构成 · 申请金额</h3>
        <div v-for="c in categories" :key="c.name" class="bar">
          <span>{{ c.name }}</span
          ><el-progress
            :percentage="Math.round((c.total / Math.max(0.01, sum(all))) * 100)"
            :show-text="false"
            :stroke-width="10"
          /><span>¥ {{ money(c.total) }}</span>
        </div>
        <p v-if="!categories.length">提交报销后显示分类统计</p>
      </section>
      <section class="panel">
        <h3>风险分布 · 全部单据</h3>
        <div
          v-for="(name, i) in ['低风险', '中风险', '高风险']"
          :key="name"
          class="bar"
        >
          <span>{{ name }}</span
          ><el-progress
            :color="['#14a598', '#ee9d3b', '#e05a61'][i]"
            :percentage="
              Math.round(
                (all.filter((c) => band(c) === name).length /
                  Math.max(1, all.length)) *
                  100
              )
            "
            :show-text="false"
            :stroke-width="10"
          /><span>{{ all.filter((c) => band(c) === name).length }} 笔</span>
        </div>
      </section>
    </div>
  </template>
  <section class="panel" v-if="['/vendors', '/analysis'].includes(page)">
    <h3>
      {{
        page === "/vendors" ? "商户往来档案 · 按报销商户归集" : "分类支出明细"
      }}
    </h3>
    <el-table :data="page === '/vendors' ? group('vendor') : categories">
      <el-table-column
        prop="name"
        :label="page === '/vendors' ? '商户名称' : '费用类别'"
        min-width="180"
      />
      <el-table-column label="申请笔数" prop="count" /><el-table-column
        label="申请金额"
        ><template #default="{ row }">{{
          money(row.total)
        }}</template></el-table-column
      >
      <el-table-column label="已付款"
        ><template #default="{ row }">{{
          money(row.paid)
        }}</template></el-table-column
      >
      <el-table-column label="高风险笔数" prop="high" />
      <el-table-column v-if="page === '/vendors'" label="明细"
        ><template #default="{ row }"
          ><router-link :to="{ path: '/claims', query: { vendor: row.name } }"
            >查看往来</router-link
          ></template
        ></el-table-column
      >
    </el-table>
  </section>
  <section class="panel" v-else-if="page === '/events'">
    <el-table :data="d.events"
      ><el-table-column label="时间" prop="time" width="180" /><el-table-column
        label="单号"
        ><template #default="{ row }"
          ><router-link :to="'/review/' + row.id"
            >BX{{ row.id }}</router-link
          ></template
        ></el-table-column
      >
      <el-table-column label="操作人"
        ><template #default="{ row }">{{
          d.names[row.actor]
        }}</template></el-table-column
      >
      <el-table-column label="操作" prop="action" /><el-table-column
        label="处理意见"
        prop="opinion"
        min-width="200"
    /></el-table>
  </section>
  <section class="panel" v-else-if="page === '/rules'">
    <h3>单笔限额</h3>
    <p v-for="(v, k) in d.limits" :key="k">{{ k }}　¥ {{ money(v) }}</p>
    <h3>审批制度</h3>
    <p>
      重复票号加 80 分，超过限额加 35 分。按同类金额比例计算第五近邻距离，乘 65
      取整，上限 55 分。历史样本不足 15 笔时使用模拟基线。
    </p>
    <p>
      总分不超过 100 分。35 分起提示中风险，70
      分起需要审计复审。大模型只提供建议。通过后登记线下付款凭证，最后由审计管理员归档。
    </p>
  </section>
  <section v-else class="panel">
    <div class="row">
      <h3>{{ page === "/" ? "我的待办" : rows.length + " 笔单据" }}</h3>
      <div class="filters">
        <el-input
          v-model="keyword"
          clearable
          placeholder="单号、商户、票号、姓名"
        />
        <el-select v-model="status" clearable placeholder="全部状态"
          ><el-option
            v-for="s in [...new Set(all.map((c) => c.state))]"
            :key="s"
            :value="s"
        /></el-select>
        <el-select v-model="level" clearable placeholder="全部风险"
          ><el-option
            v-for="s in ['高风险', '中风险', '低风险']"
            :key="s"
            :value="s"
        /></el-select>
      </div>
    </div>
    <el-table :data="rows" empty-text="暂无符合条件的单据">
      <el-table-column label="报销单号" width="102"
        ><template #default="{ row }">BX{{ row.id }}</template></el-table-column
      >
      <el-table-column label="商户 / 申请人" min-width="160"
        ><template #default="{ row }"
          >{{ row.vendor }}<br /><small>{{
            d.names[row.owner]
          }}</small></template
        ></el-table-column
      >
      <el-table-column prop="category" label="费用类别" width="100" />
      <el-table-column label="金额（元）" min-width="120"
        ><template #default="{ row }">{{
          money(row.amount)
        }}</template></el-table-column
      >
      <el-table-column label="风险评估" width="138"
        ><template #default="{ row }"
          ><el-tag
            :type="
              row.score >= 70
                ? 'danger'
                : row.score >= 35
                ? 'warning'
                : 'success'
            "
            >{{ band(row) }} · {{ row.score }}</el-tag
          ></template
        ></el-table-column
      >
      <el-table-column prop="state" label="状态" /><el-table-column
        prop="created"
        label="提交时间"
        min-width="164"
      />
      <el-table-column label="操作" fixed="right" width="100"
        ><template #default="{ row }"
          ><router-link :to="'/review/' + row.id">{{
            action(d.role, row) || "查看详情"
          }}</router-link></template
        ></el-table-column
      >
    </el-table>
  </section>
</template>
