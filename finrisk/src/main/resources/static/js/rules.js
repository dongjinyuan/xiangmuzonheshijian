// area 页面容器，limits 限额表，k 类别，v 限额。
function rules(area, limits) {
    area.innerHTML = `<section class="panel"><h3>单笔报销限额</h3>${Object.entries(limits).map(([k, v]) => '<p>' + k + '　¥ ' + money(v) + '</p>').join('')}<hr><h3>评分方法</h3>
        <p>与未撤回、未驳回单据的发票号重复加 80 分，超过限额加 35 分。</p><p>将金额除以类别限额，取与同类别已通过样本的第 5 近邻距离，乘以 65 后取整，最高 55 分。样本少于 15 笔时使用模拟基线。</p><p>总分最高 100 分。低风险 0–34，中风险 35–69，高风险 70–100。所有单据均由财务人工复核。高风险单还需审计管理员复审。同一发票只能通过一次。</p></section>`;
}
