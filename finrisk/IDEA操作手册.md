# 衡信智能财务风控系统 · IDEA 操作手册

适用项目 `G:\xiangmuzonhe\finrisk`　｜　Windows · JDK 17 · Vue 3 · Spring Boot 3.5.16　｜　2026-12-27

> 日常使用先启动 MySQL 和 Redis，再在 IDEA 运行 **Finrisk MySQL**。浏览器访问 [工作台 8096](http://127.0.0.1:8096/)。要修改 Vue 源码时再启动 [开发页面 8085](http://127.0.0.1:8085/)。首次测试大模型请直接看第 5 节，无需上传发票。

## 01　选对目录和启动方式

| 要做的事 | 在 IDEA 中运行 | 打开页面 | 数据去向 |
|---|---|---|---|
| 日常使用、验证真实 AI | Finrisk MySQL | [8096](http://127.0.0.1:8096/) | MySQL 保存账号和业务，Redis 缓存会话和草稿 |
| 修改 Vue 页面 | 保持上面的后端运行，再启动 npm | [8085](http://127.0.0.1:8085/) | Vue 将 /api 转发给同一个 8096 后端 |
| 无外部服务演示 | Finrisk Demo | [8096](http://127.0.0.1:8096/) | H2 内存账号库与模拟业务数据，重启重置 |
| 只验证 Redis | 运行 RedisSmoke.main | 查看运行控制台 | 只创建两个独立测试键，结束后删除 |

1. 打开 IDEA，选择 **文件 → 打开**，选择 `G:\xiangmuzonhe\finrisk`。根目录应同时看到 `pom.xml`、`src` 和 `frontend`。不要继续修改 `G:\workspace\finrisk-vue` 旧副本。
2. 按 **Alt+1** 打开项目树。若看不到隐藏的 `.run`，按 **Ctrl+Shift+N** 搜索 `Finrisk-MySQL.run.xml`。其中有本地口令，切勿截图或提交到 Git。
3. 按 **Ctrl+Alt+Shift+S**，进入「项目结构 → 项目」，将 SDK 设为 17。若列表没有，选「添加 JDK」，定位到 `E:\IDEAintellij\jdk\jdk-17.0.12`，选择 JDK 根目录。
4. 在 **设置 → 构建、执行、部署 → 构建工具 → Maven** 核对 Maven 和本地仓库。本机可使用 IDEA 自带 Maven，原依赖仓库为 `E:\IDEAintellij\maven\m2\repository`。若已有自定义 settings.xml，请保留。Maven 的导入器和运行器 JDK 也选 17。
5. 若工程未识别，右击 `pom.xml`，选择 **添加为 Maven 项目**。在右侧 Maven 工具窗口点击「重新加载所有 Maven 项目」。等索引和依赖同步完成，再按 **Ctrl+F9** 构建。离线模式只适用于本机已有完整依赖的情况。

**检查点**　打开 `src/main/java/cn/fin/Application.java` 应能识别 Spring 类，`ProcessCache.java` 应能识别 Jedis。两个运行配置共用 8096，同一时间只运行一个。

## 02　启动 MySQL、Redis 和后端

### MySQL 8.0.29 已切换（以下为迁移记录，请勿重复执行）

**先确认版本。** 在 IDEA 的 Database 查询控制台执行下面的 SQL。若已经是 8.0.29、3306、finrisk，跳过迁移。若仍为 5.5.27，即使网页可以登录，服务也未切换。

```sql
SELECT VERSION(), @@port, DATABASE(), @@datadir;
```

| 阶段 | 3306 | 3307 |
|---|---|---|
| 切换前 | MySQL，5.5.27，自动 | 8.0.29 的原配置端口 |
| 迁移期间 | 旧库只作读取，暂停业务写入 | MySQL80 临时启动，导入并比对 |
| 成功后 | MySQL80，8.0.29，自动 | 空闲。旧 MySQL 停止并改为手动，保留原目录 |

1. 关闭 IDEA 中的 Finrisk 后端，断开 Database 会话，暂停其他会写入这两个实例的程序。保持原 MySQL 5.5 运行。不要清空目标数据目录。原有 sales_platform 与新库共用 8.0.29，切换后其客户端也需要把 3307 改为 3306。脚本不会改其他项目。
2. 用 **以管理员身份运行** 打开 Windows PowerShell。在本机执行下列两行。服务操作需要 Windows 管理权限。密码提示处输入已有 **MySQL 8 的 root 密码**，不要使用网页 admin 密码或 5.5 密码。切勿把密码发到聊天中。

```powershell
Set-Location 'G:\xiangmuzonhe\finrisk'
.\tools\Switch-MySQL8.ps1
```

3. 脚本读取本地 .run 里的应用凭据，重新对旧库做一致性导出，在当前用户的 `%LOCALAPPDATA%\Finrisk\backup-时间戳` 下保留 SQL、服务信息和原 my.ini。备份包含账号摘要和个人资料，请勿提交 Git。脚本先在 3307 核对目标版本与数据目录，遇到已有 finrisk 库或用户即停止，防止覆盖。只为新库创建回环地址用户，不迁移系统库。
4. 切换前后核对八张 InnoDB 表及按主键导出的完整数据摘要。成功标志为 `PASS MySQL 8.0.29 @ 3306 / finrisk`。在 Windows 服务中确认 MySQL80 正在运行并自动启动，MySQL 已停止且为手动。切换中出现错误时脚本尝试恢复原配置。若已部分导入，请先核对现场，不要删除已有库。
5. 重新打开 IDEA，断开并重连 finrisk@127.0.0.1，检查属性使用 3306 和下文 JDBC 地址。若窗口仍显示旧元数据，执行「断开连接 → 测试连接 → 刷新」。运行 Finrisk MySQL 后，控制台应显示 `Finrisk MySQL 8.0.29 @ 3306 / finrisk`，再执行第 8 节的 MySQL 测试。不要把 13307 填入常用配置。
6. 如需回退，先停应用并备份新库的新增数据，再停止 MySQL80 并设为手动，恢复本次保存的 8.0 my.ini，把旧 MySQL 设为自动并启动，查询确认 5.5.27。旧库不包含切换后新增的数据，恢复业务前应核对差异。两个服务不得同时占用 3306。

**2026-12-27 验证范围**　已从 5.5.27 导出八张表，在独立的 MySQL 8.0.29 临时实例 13307 恢复。3 个账号、4 个部门，其余六张表为空。全表数据摘要一致，MySQL 与 Redis 工作流、模拟 AI 接口和十个 Vue 页面通过。随后于 09:59 完成正式切换。已复查 3306 返回 8.0.29，finrisk 八张表齐全。MySQL80 自动启动，原 MySQL 手动启动。

### 先查本机端口

在 IDEA 底部「终端」打开 PowerShell。以下命令只检查端口，不修改服务。

```powershell
Set-Location 'G:\xiangmuzonhe\finrisk'
Get-NetTCPConnection -State Listen -LocalPort 3306,6379,8096,8085,11434 -ErrorAction SilentlyContinue |
    Select-Object LocalAddress,LocalPort,OwningProcess
```

| 端口 | 对应服务 | 启动前的预期 |
|---|---|---|
| 3306 | MySQL 8.0.29（切换后） | 启动 MySQL80，确认服务端版本 |
| 6379 | Redis 8.0.3 | 已监听。已运行时保持原窗口，不要重复启动 |
| 8096 | Spring Boot | 首次运行前应空闲，已运行时直接访问页面 |
| 8085 | Vue CLI | 只在开发前端时使用 |
| 11434 | 本地模型默认端口 | 只有选用本地模型时才需要 |

Redis 安装目录为 `D:\Tools\Redis-8.0.3-Windows-x64-msys2`。在项目终端运行下列命令。

```powershell
.\redis.cmd
```

看到 `Running Redis 8.0.3 on port 6379` 表示已检测到现有服务。没有服务时脚本会加载安装目录中的 `redis.local.conf`，此时请保留运行窗口，另开一个终端进行其他操作。不要启动课程旧版 Redis。需要单独确认服务响应时执行以下命令。

```powershell
& 'D:\Tools\Redis-8.0.3-Windows-x64-msys2\redis-cli.exe' -h 127.0.0.1 -p 6379 PING
```

预期返回 `PONG`。如启用了认证，用本机受保护的配置设置 REDIS_PASSWORD，避免将密码拼入命令行。PING 只能证明服务响应，第 8 节会实际检查缓存写入和过期时间。

### 在 IDEA 运行

1. 右上角选 **Finrisk MySQL**，点击绿色三角，或按 **Shift+F10**。不要另点 Application 的绿色箭头重复启动。单独运行主类也可能缺少已保存的环境变量。
2. 如果没有现成配置，打开 **运行 → 编辑配置 → + → 应用程序**，按下表恢复。若没有看到环境变量，可从「修改选项」显示。
3. 在运行窗口确认 MySQL 连接池启动，出现 Redis 版本、Tomcat 实际端口和 Finrisk ready。浏览器未自动打开时，手动访问 [http://127.0.0.1:8096/](http://127.0.0.1:8096/)。
4. 登录页应显示 **MySQL · 使用个人账号登录 · Redis**。如果显示演示环境或内存缓存，请核对当前配置。使用 **Ctrl+F2** 停止自己启动的后端。停止后 8096 页面无法继续请求。

| 配置项 | Finrisk MySQL 的值 |
|---|---|
| 主类 | cn.fin.Application |
| 模块 / 类路径 | finrisk，JDK 17 |
| 工作目录 | $PROJECT_DIR$，对应 G:\xiangmuzonhe\finrisk |
| 程序实参 | --open-browser=true |
| Spring Profile | 保持默认，勿填写 demo |
| 数据库变量 | DB_USER 为 finrisk，DB_PASSWORD 使用数据库口令，默认库为 finrisk |
| 缓存变量 | CACHE_MODE=redis，REDIS_PORT=6379。无认证时可不填 REDIS_PASSWORD |
| 初始账号变量 | STAFF_PASSWORD、AUDIT_PASSWORD、ADMIN_PASSWORD 仅用于首次创建内置账号。保留现有值 |
| 数据库初始化 | 已有库保持 DB_INIT=never。不要重建已有表或清空数据 |

若只想离线演示，选 **Finrisk Demo**。其程序实参为 `--spring.profiles.active=demo --open-browser=true`，内置示例账号可使用 `demo123`。Demo 的模型配置页只读，报销审核仅允许本地模型。临时设置 `CACHE_MODE=memory` 可调试 MySQL，但不能据此判定 Redis 已接入，验证 Redis 前要恢复为 redis 并重启。

## 03　在 Database 面板查看数据

**三个入口使用不同凭据。** Database 用 MySQL 用户，网页用个人登录名，大模型用所属平台的 API 密钥。数据库侧栏显示“无数据源”时，即使后端能启动，也需要为当前 IDEA 项目单独建立数据源。

1. 选择 **视图 → 工具窗口 → 数据库（Database）**。已有 `finrisk@127.0.0.1` 时，右键「属性」，优先复用。若没有，点击 **+ → 数据源 → MySQL**。若连工具窗口也找不到，按 Ctrl+Alt+S，在插件中确认 Database Tools and SQL 已启用。
2. 身份验证选用户名与密码。主机 `127.0.0.1`，端口 `3306`，用户名 `finrisk`，数据库 `finrisk`，密码与运行配置的 `DB_PASSWORD` 一致。不要用 Windows 登录名，也不要用网页管理员密码。
3. 如果提示缺少驱动，点击「下载缺失的驱动程序文件」。离线时可在驱动文件列表中添加本机已有的 Connector/J，路径见下。驱动类为 `com.mysql.cj.jdbc.Driver`。
4. 点击 **测试连接**。成功后打开「架构 / Schemas」勾选 `finrisk`，应用并确定。选中数据源按 **Ctrl+F5** 或点击工具栏刷新按钮。展开 `finrisk → tables`，双击表查看数据。
5. 右键数据源选择 **新建 → 查询控制台**，执行下面的只读查询。IDEA 中选中一条 SQL 后按 **Ctrl+Enter**。更多示例在 `src/main/resources/db/queries.sql`。

```text
E:\IDEAintellij\maven\m2\repository\com\mysql\mysql-connector-j\9.7.0\mysql-connector-j-9.7.0.jar
jdbc:mysql://127.0.0.1:3306/finrisk?sslMode=PREFERRED&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai
```

```sql
SELECT DATABASE(), CURRENT_USER(), VERSION();
SHOW TABLES FROM finrisk;
SELECT a.account_id, a.login_name, a.full_name, d.dept_name, a.role_code, a.enabled
FROM finrisk.fin_account a JOIN finrisk.fin_department d ON a.dept_id=d.dept_id
ORDER BY a.created_at DESC;
SELECT id, invoice, amount, score, state FROM finrisk.claims ORDER BY id DESC LIMIT 10;
```

| 表名 | 核对内容 |
|---|---|
| fin_account | 个人永久编号、登录名、姓名、岗位、角色、启用状态 |
| fin_department | 部门编号、名称、办公联系方式 |
| fin_role_request | 权限申请、申请人、审批人、意见和时间 |
| claims | 报销申请、所有人编号、风险分、状态 |
| events | 按单号追踪每次状态变化 |
| invoice_file | 附件名称、版本及 OCR 文字 |
| invoice_part | 附件二进制分块，查看时避免加载整列 |
| model_review | 按附件版本保存的模型建议，单纯测试连接不写入此表 |

## 04　注册、登录和审批权限

| 初始登录名 | 主要入口 | 可见范围 |
|---|---|---|
| staff | 填写报销、我的档案、权限申请 | 自己的单据和自己的草稿 |
| audit | 智能审核、人员档案、登记付款 | 员工基础档案、全体报销单 |
| admin | 权限审批、部门管理、模型配置、风险复审和归档 | 员工和复核员档案、全体报销单 |

1. 在登录页点 **没有账号？注册个人账户**。输入 3 至 32 位、以英文字母开头的登录名，密码 8 至 128 位。填写姓名、部门、岗位，手机和邮箱至少填写一项。登录名不区分大小写。
2. 选择普通员工，或申请财务复核员、审计管理员并填写理由。完成注册后，在“我的档案”核对独立的 32 位识别码。两个同名人员的识别码应不同。登录时使用登录名。
3. 高权限待批期间保持员工权限。在另一个独立标签页登录 admin，打开 **组织与权限 → 权限审批**，核对申请人、部门和理由，选择通过或驳回并填写意见。不要用申请人本人审批。
4. 通过后旧会话失效，申请人重新登录，查看新角色菜单。升权前请处理个人草稿和在途单据。驳回后可在“权限申请”查看意见并重新申请。
5. 在“部门管理”新增或更名部门，在“人员档案”筛选部门、查看下级报销记录、调整部门、停用或启用。停用会使旧会话失效。修改个人密码后也需要重新登录。

**密码查找**　内置账号首次建档时使用运行配置里的初始密码。修改过密码后，只能用修改后的密码。初始变量不会重置数据库中的密码。普通注册账户使用注册时自设的密码。不要把密码、密钥或登录令牌写进报告。


## 05　配置并验证 AI 接口

### 方法 A　管理员页面临时配置

1. 用 **Finrisk MySQL** 启动，在网页以管理员身份登录，进入 **组织与权限 → 模型配置**。若看不到入口，请核对角色、运行模式和是否使用新前端，按 Ctrl+F5 刷新。
2. 选择下表中的一个平台。确认平台、模型 ID 和密钥属于同一服务。将密钥填入「API 密钥」，只填密钥值，不含 Bearer 前缀或引号。曾经发到聊天里的密钥请在平台轮换后再用。
3. 点击 **本次运行使用**。输入框会清空。已配置只代表字段齐全，尚未验证网络和权限。更改模型或重新输入密钥后，需要再次保存才能测试。
4. 点击 **测试连接**。选择云端时确认目标平台和模型，点击「发送测试」。后端发送固定的虚构办公采购样例，票号 DEMO-120，金额 120.00 元，不读取真实单据或附件。一次测试会发起一至两次请求，可能产生费用。
5. 成功后卡片显示实际使用的模型 ID、耗时、结果字符数，以及“模型直接回答”或“已调用核对工具”。两种都可能是有效结果。测试不会写入 model_review，也不会通过或驳回报销单。
6. 如果失败，记录平台、模型 ID 和页面提示，在第 9 节定位问题。不要截图密钥。切换页面、刷新数据或重启后，测试提示会重置。点击“清除密钥”只清除本次运行中的值，重启会重新读取环境变量。

| 平台 | 本项目的密钥变量 | 模型变量与默认值 |
|---|---|---|
| DeepSeek 直连 | DEEPSEEK_API_KEY | DEEPSEEK_MODEL，默认 deepseek-flash |
| 火山方舟 | ARK_API_KEY，兼容 DOUBAO_API_KEY | DOUBAO_MODEL，默认 deepseek-v4-1-flash-economy-261214 |
| OpenAI 官方 | FINRISK_GPT_KEY | FINRISK_GPT_MODEL，默认 gpt-4.1-mini |
| 本地服务 | 可选 LOCAL_MODEL_KEY | LOCAL_MODEL，默认 qwen2.5:1.5b |

**平台区别**　方舟栏中按你提供的示例填写了方舟托管的 DeepSeek 模型。若要比较豆包与 DeepSeek，请把方舟栏改为自己已开通的豆包模型 ID 或接入点 ID。GPT 入口固定指向 OpenAI 官方。请先确认密钥签发平台。第三方平台的密钥不要填到官方入口。系统不会自动使用其他项目的 OPENAI_API_KEY。

### 方法 B　用 IDEA 环境变量配置

1. 打开 **运行 → 编辑配置 → Finrisk MySQL → 环境变量**。保留已有的 DB_USER、DB_PASSWORD 和账号初始化变量。可在本机用户环境中设置密钥，并让运行配置继承父环境。不要把包含密钥的共享运行配置提交到版本库。
2. 按上表只设置需要的平台，变量名和值分开填写。确认后停止旧的后端进程，重新运行。如果修改了 Windows 用户环境变量，完全退出并重启 IDEA 再运行。
3. 在模型配置页核对模型名，点击“测试连接”。若平台明确不支持工具调用，可将 `AI_TOOLS=false` 加到该运行配置，重启后再试。此变量对当前后端的所有平台生效。要验证智能体工具调用时恢复为 true。
4. 本地模型先启动兼容 Chat Completions 的服务。将 LOCAL_MODEL 设为实际安装的名称，LOCAL_MODEL_URL 填完整回环地址。若本机使用 Ollama，可在 PowerShell 执行 `ollama list` 查看已有模型。找不到该命令时不能据此假设服务已经安装。

### 接口地址与判断标准

| 服务 | 项目发出的 POST 地址 |
|---|---|
| DeepSeek | https://api.deepseek.com/chat/completions |
| 火山方舟 | https://ark.cn-beijing.volces.com/api/v3/chat/completions |
| OpenAI | https://api.openai.com/v1/chat/completions |
| 本地默认地址 | http://127.0.0.1:11434/v1/chat/completions |

前端只向本机 `POST /api/models/{provider}/test` 发请求，provider 取 deepseek、doubao、gpt 或 local。后端发送 JSON，密钥放在 Authorization 请求头中，不放进 URL。接口要求返回可解析的 choices[0].message。若模型要求调用工具，后端只允许一次 check_expense，返回当前品类限额和票面匹配结果，再等待模型给出文字建议。

**重要区别**　端口通只说明服务可能在线。HTTP 401 表示收到服务响应但认证失败。页面“测试连接”成功说明固定样例获得了可解析的文本。要确认真实报销审核能保存建议，还应做第 6 节的脱敏单据测试。

## 06　完整报销流程与 AI 验收

### 先做普通报销

1. 用员工身份进入 **填写报销**。例如商户填“教学测试商户”，类别选办公采购，金额 120.00，发票号使用本次唯一值如 `DEMO-1226-01`，事由填写“课程演示”。每次重复测试更换票号。
2. 点“暂存草稿”，切到台账再返回，应能恢复文字。草稿不保存附件。恢复后重新选择 **脱敏的 JPG、PNG 或 PDF**。单个文件不超过 8 MB，PDF 最多 5 页，图片不超过 2400 万像素。点击“提交报销”，记下 BX 单号。
3. 另开标签页，以财务复核员登录，进入 **智能审核**，按 BX 单号选择单据。对照原件、OCR 文字、金额、风险分和规则依据。若没有附件，请检查是否选中了未上传原件的历史样本。
4. 选择已测试成功的平台。云端审核前阅读数据范围并单独勾选同意，点击“生成审核建议”。系统会发送商户、票号、金额、类别、事由、风险信息和识别文字，必要时追加核对结果。不会发送原始文件，识别文字仍可能包含个人信息。
5. 核对模型建议，刷新后确认仍能看到。模型只提供辅助意见。复核员可填写意见并驳回，员工修改并重新上传后重提。切换历史版本，确认旧建议仍归旧附件。
6. 财务通过低风险单据后，在“我的待办”登记线下付款凭证，例如 `PAY-1226-01`，每次更换凭证号。最后由管理员核验归档。系统仅登记凭证，不实际转账。

### 再验证高风险复审

用一张新票号的脱敏测试单，类别选办公采购，在模拟基线下填 15,000 元。限额为 5,000 元。系统同时计算超限和第五近邻异常分。历史样本会改变得分，以页面为准。当总分达到 70，财务选择通过后转“待复审”，管理员必须给出复审意见。初审和复审不能由同一人完成，任何人都不能经办自己的申请。重复票号会触发风控，同票已有通过记录时不能再通过。

在 IDEA 查询控制台执行下列只读 SQL，将 1001 换成实际数字单号，不要包括 BX。

```sql
SELECT claim_id, actor, action_name, opinion, occurred
FROM finrisk.events WHERE claim_id=1001 ORDER BY seq;

SELECT f.claim_id, f.revision, f.filename, m.provider, m.model_name, m.reviewed
FROM finrisk.invoice_file f
LEFT JOIN finrisk.model_review m ON m.file_id=f.file_id
WHERE f.claim_id=1001 ORDER BY f.revision, m.reviewed;
```

仅测试模型连接时，第二条 SQL 不应新增记录。实际生成并成功保存建议后，当前附件版本会出现对应平台及模型名。

## 07　前后端联调和断点

### 修改 Vue 页面

保持后端 8096 运行。在 IDEA 新开一个 PowerShell 终端执行以下命令。

```powershell
Set-Location 'G:\xiangmuzonhe\finrisk\frontend'
npm.cmd run serve
```

访问 [开发页 8085](http://127.0.0.1:8085/)，修改并保存 .vue 文件即可热更新。8085 和 8096 的浏览器会话彼此独立，切换端口后需要重新登录。若 8085 被占用，以终端实际显示的地址为准。项目已有依赖时无需重新安装。只有缺少 node_modules 且网络和 npm 仓库可用时才在 frontend 中执行 `npm.cmd ci`。

前端修改完成后，在 frontend 中运行构建命令。

```powershell
npm.cmd run build
```

构建结果输出至 `src/main/resources/static/ui`。回到 IDEA 选择“构建项目”并重新启动后端，再访问 8096，按 Ctrl+F5 强制刷新。不要直接编辑生成的带哈希文件名的 JS 和 CSS，下一次构建会覆盖它们。

### 在 IDEA 定位代码

按两次 Shift 搜索类名，按 Ctrl+Shift+N 搜索文件。Java 目录以 `src/main/java/cn/fin` 为起点。

| 想观察什么 | 文件或方法 | 验证动作 |
|---|---|---|
| 登录、注册和角色菜单 | frontend/src/App.vue、frontend/src/api.js | 切换账号后核对菜单与请求 |
| 组织档案、权限申请 | frontend/src/views/AccountCenter.vue | 提交申请后查看待审记录 |
| 模型配置、连接测试 | frontend/src/views/ModelSettings.vue | 保存后点击测试连接 |
| 真实单据智能审核 | frontend/src/views/Audit.vue | 核对当前附件版本和建议 |
| 注册、批准和会话失效 | service/AccountService.java | 观察 register、decide、current |
| 草稿版本冲突 | service/ProcessCache.java | 两个标签页先后保存同一版草稿 |
| 审核请求 | controller/ClaimController.java | 测试走 testModel，业务审核走 review |
| 大模型调用 | service/ModelAuditService.java | probe、review、request、send |
| 规则与异常分 | risk/Risk.java | 比较限额内和超限金额 |
| 原件及建议入库 | repository/InvoiceStore.java | save、add、history |

**调试步骤**　先停止普通运行的后端。在目标 Java 方法的可执行行左侧点击行号边缘设置断点，选择 Finrisk MySQL，按 **Shift+F9** 调试。在网页触发对应操作。按 **F8** 单步、**F7** 进入方法、**F9** 继续。可观察 provider、模型 ID、HTTP 状态码及单号。不要展开 key、Authorization、完整令牌或真实票面文字。若长时间停在断点，前端请求可能超时，先继续执行再核对单据，勿重复提交。


## 08　在 IDEA 重跑验证

### A　两分钟检查 Redis

1. 保持 Redis 8.0.3 运行。按 Ctrl+Shift+N 搜索 `RedisSmoke.java`，打开 `src/test/java/cn/fin/RedisSmoke.java`。
2. 点击 main 左侧绿色三角，选择 **运行 RedisSmoke.main()**。默认使用 127.0.0.1 和 6379。如配置过认证或自定义端口，需在此测试的运行配置内单独设置 REDIS_PASSWORD、REDIS_PORT，确保 CACHE_MODE 为 redis。
3. 检查控制台出现以下两行。TTL 是读取时距离键自动过期的剩余秒数，运行时允许有几秒差异。

```text
PASS session TTL=7200s, draft TTL=86400s
PASS draft removal and logout
```

会话有效期为 2 小时，草稿为 24 小时。测试生成随机标识写入两个独立临时键，核对版本、删除草稿、注销并检查两个键都不存在。无需查看其他人的登录令牌，也不要在 Redis 执行清库命令。

### B　测试草稿冲突、权限和 AI 调用

在项目根目录的 IDEA 终端执行下列命令。请留出 19099 端口给模拟模型。

```powershell
Set-Location 'G:\xiangmuzonhe\finrisk'
.\demo.cmd redis-test
```

此命令用本机 Maven 离线运行 `cn.fin.SpringSmoke`，应用端口随机分配，使用真实 Redis、演示数据及回环地址的模拟模型。直接运行 demo.cmd 只会启动演示系统。检查以下项目都通过，最后出现 **BUILD SUCCESS**。

| 验证项目 | 通过条件 |
|---|---|
| 草稿 | 可保存并恢复。旧版本写入被拒绝，其他员工无法读取，提交后清理 |
| 账户 | 能注册、审批、修改密码和停用。原会话按规则失效 |
| 云端请求格式 | 三个平台的地址、请求体、认证头和同意检查符合程序约定，模拟异常不泄露密钥 |
| 连接测试 | 管理员可以发起，权限不足时被拒绝，测试不产生报销记录和审核建议 |
| 工具调用 | 模拟模型请求 check_expense，收到带原调用编号的结果后返回建议 |

手动演示冲突时，用两个窗口登录同一个员工账号，打开同一份已保存草稿。先在窗口 A 修改并保存，再在 B 里修改并保存旧版本。应收到冲突提示。先复制 B 中未保存的文字，再重新载入最新版合并。

### C　验证真实 MySQL 业务流程

1. 选用本地实习库，先确认第 3 节的八张表已存在。避免其他人同时增删数据，以免干扰前后行数比对。此测试会登录内置账号，并在回滚事务中执行写操作，可能留下自增序号间隔。
2. 在 `src/test/java/cn/fin/MySqlWorkflowSmoke.java` 找到 main。右击选择「修改运行配置」或从「运行 → 编辑配置」新建应用程序。主类为 `cn.fin.MySqlWorkflowSmoke`，模块 finrisk，工作目录为项目根目录，JDK 17。不加 demo 和打开浏览器的参数。
3. 在本地测试配置中使用与 **Finrisk MySQL** 相同的 DB_USER、DB_PASSWORD，设置 CACHE_MODE=redis，以及 staff、audit、admin 三个内置账号的**当前**密码，变量名仍为 STAFF_PASSWORD、AUDIT_PASSWORD、ADMIN_PASSWORD。测试包含一次拒绝演示口令的检查。若你改过密码，请勿拿旧初始值反复尝试。
4. 点击运行。先看三个角色能否登录并查询，再看业务用例。出现 BLOCKED 表示程序按预期拒绝了越权或无效操作。最终确认 **PASS rollback**，核对测试前后的记录数相同，进程正常退出。此项不验证外部模型计费和密钥。

## 09　按报错定位问题

| 看到的现象 | 优先处理 |
|---|---|
| Port 8096 was already in use | 按第 2 节查 OwningProcess，用 `Get-Process -Id 具体进程号` 确认。如果是本项目旧实例，在对应 IDEA 运行窗口停止后再运行。不要结束未知进程 |
| 启动成功后出现 Graceful shutdown 和 130 | 若刚在 IDEA 点击停止或按 Ctrl+C，这是进程收到中断后退出。若未主动停止，向前查第一条异常和触发停止的操作 |
| Database 空白或 1045，djy@localhost，using password: NO | 在当前项目创建或编辑数据源，把用户名明确改成 finrisk，填写 DB_PASSWORD 对应的实际密码并测试。数据源显示名称不决定认证用户名 |
| 网页登录失败 | 检查当前模式、个人账号密码与账号启用状态。数据库密码无法登录网页。权限变化后需要重新登录 |
| Redis 连接被拒绝、NOAUTH 或版本不符 | 先核对 6379 和 Redis 8.0.3。已启用认证时 redis.cmd 的匿名 INFO 探测可能失败，此时检查运行配置中的 REDIS_PASSWORD 和 INFO 权限，用 RedisSmoke 再测 |
| Maven 离线找不到依赖或 JDK 不符 | 核对本地仓库路径与 JDK 17。依赖不全时关闭 Maven 离线模式，在能访问已配置仓库的环境重新加载项目 |
| 8085 能打开但 /api 报错 | 检查 8096 是否运行、前端代理地址是否一致。8096 看不到新按钮时重新 build、构建后端、重启并强制刷新 |
| OCR 失败或为空 | 检查格式、大小、页数和清晰度。核对本机 Python、Pillow、pypdfium2、Tesseract 动态库和 chi_sim、eng 语言包，路径见 legacy-guide.md |
| 模型测试按钮不可用 | 确认 MySQL 模式、管理员身份、有效模型名。填写密钥后先点击「本次运行使用」，再测试 |
| 连接失败、超时或 TLS 错误 | 尚未获得可用的 HTTP 响应。检查运行后端的电脑能否访问对应域名、443 出站权限、系统时间和证书。项目 HTTP 客户端使用直连。不要停用证书校验 |
| 本地模型连接失败 | 确认服务及 11434 实际监听，LOCAL_MODEL_URL 指向完整的本机兼容地址，模型名称与已安装模型一致 |
| HTTP 400 或 422 | 核对模型 ID、请求参数及工具调用支持情况。可用 AI_TOOLS=false 重启后作对照 |
| HTTP 401 | 检查密钥是否有效、属于该平台，是否误粘贴 Bearer、引号或空格 |
| HTTP 402、403 或 404 | 分别检查账户余额、访问授权、模型 ID 或接入点与接口地址 |
| HTTP 429 或 5xx | 前者检查限流和额度，后者查看平台服务状态。不要连续点击测试 |
| 响应为空或 JSON 无法解析 | 核对服务是否返回非流式 Chat Completions，是否有有效文本或受支持的工具调用。仅 HTTP 200 仍不足以通过本项目测试 |

## 10　本次复测记录

**2026-12-26　测试环境**　Windows、本机 JDK 17、IDEA 自带 Maven、MySQL 5.5.27、Redis 8.0.3。以下结论对应本次运行，密钥和服务状态变化后应重新测试。

| 项目 | 结果 | 依据 |
|---|---|---|
| Redis 实例和有效期 | 通过 | 127.0.0.1:6379 返回 8.0.3。实读会话 7200 秒、草稿 86400 秒，删除和注销后均不存在 |
| Redis 与应用联调 | 通过 | 草稿恢复、版本冲突、跨用户隔离、提交清理通过 |
| MySQL 业务 | 通过 | 三角色登录、档案审批、附件两版、建议隔离、撤回、驳回重提、复审、付款、归档和 9 条事件通过。回滚后 0 张报销、0 条事件、3 个账号、4 个部门、0 条权限申请，与测试前一致 |
| AI 请求与权限 | 模拟通过 | 三个平台的请求构造与错误处理通过。回环模拟服务完成两轮工具交互和管理员测试，测试未写业务记录 |
| DeepSeek、火山方舟、OpenAI | 未验证鉴权 | 当前执行环境进行无密钥预检时超时或连接失败，没有取得平台 HTTP 状态码。未向平台发送密钥或真实票据，无法评价密钥、模型权限和余额 |
| 本地模型 | 未连接 | 127.0.0.1:11434 未能建立连接。模拟服务 19099 的结果仅证明程序调用流程可运行 |
| Vue | 构建通过 | 10 个页面检查通过，构建完成，另有 3 条包体积相关警告 |

**复测时建议记录**　运行时间、平台、模型 ID、测试是否返回有效文字、耗时、是否调用工具、经脱敏的错误状态。云端测试用第 5 节的管理员入口。要验证落库，再按第 6 节检查测试单和附件版本。请勿保存或分享密钥、令牌及真实票据内容。

### 参考资料

- [JetBrains · 连接 MySQL](https://www.jetbrains.com/help/idea/mysql.html)
- [JetBrains · 程序参数与环境变量](https://www.jetbrains.com/help/idea/program-arguments-and-environment-variables.html)
- [DeepSeek · 模型名称](https://api-docs.deepseek.com/quick_start/pricing/)
- [DeepSeek · 工具调用](https://api-docs.deepseek.com/guides/tool_calls/)
- [火山方舟 · 对话接口](https://docs.volcengine.com/docs/ark/chat-api?lang=zh)
- [OpenAI · Chat Completions](https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create)
