# 衡信 · 智能财务风控系统

[更新报告](更新报告.md) · 每次 Git 发布时同步记录改动、验证结果和部署说明。

IDEA 打开 `G:\xiangmuzonhe\finrisk`，使用 JDK 17 并重新加载 Maven。此目录包含 pom.xml、前端、后端与运行配置。也可以打开上一级目录，只需启动其中一个 Finrisk 实例。

详细操作见 [IDEA操作手册.md](IDEA操作手册.md)，或用浏览器打开 [IDEA操作手册.html](IDEA操作手册.html) 查看目录和打印。第 5 节说明如何测试模型，第 8 节可复测 Redis 与 MySQL。

## 从 GitHub 首次启动

进入仓库里的 finrisk 目录，用 IDEA 打开 pom.xml 所在文件夹。安装 JDK 17 和 Maven，首次联网加载依赖。在项目目录执行以下命令即可启动演示。

~~~powershell
mvn spring-boot:run "-Dspring-boot.run.profiles=demo"
~~~

访问 [本机工作台](http://127.0.0.1:8096/)。演示账号 staff、chen、wu 是员工，audit 是复核员，admin 是审计管理员，演示密码均为 demo123。演示模式只允许本地模型。公开示例账号不可用于实际部署。

正式模式使用 MySQL 8 和 Redis 8。准备空的 finrisk 库和仅限该库的用户，启动 Redis。运行主类 cn.fin.Application，不启用 demo。通过本机环境设置 DB_USER、DB_PASSWORD、STAFF_PASSWORD、AUDIT_PASSWORD、ADMIN_PASSWORD，后三项分别设置不同的初始口令。空库第一次启动时设 DB_INIT=always，完成建表后改为 never。已有库请先备份并核对表结构。MySQL 地址默认为 127.0.0.1:3306，可用 DB_URL 修改。使用 SELECT VERSION(), @@port, DATABASE() 核对实际实例。

本机口令、个人 IDEA 配置、数据库备份和 Windows 服务迁移脚本不随项目发布。手册中的盘符为本地示例，请按实际安装位置调整。不要对已有实例重复执行迁移。

## 先运行

1. 无外部服务演示：双击 demo.cmd 或在 IDEA 运行 Finrisk Demo。打开 http://127.0.0.1:8096/ ，密码 demo123。38 笔模拟数据，内存缓存，重启重置。运行时只需后端进程，已构建的 Vue 资源由 Spring Boot 提供。
2. 连接 MySQL 和 Redis 时，先确认本机 MySQL 已运行，再双击 redis.cmd 或在 PowerShell 运行 .\redis.cmd。脚本复用 127.0.0.1:6379 上的 Redis 8，无服务时从 D:\Tools\Redis-8.0.3-Windows-x64-msys2 加载 redis.local.conf 启动，启动后保持窗口打开。随后在 IDEA 运行 Finrisk MySQL。控制台应出现 Finrisk Redis 8.0.3 @ 127.0.0.1:6379，登录页显示 MySQL 和 Redis。自定义端口使用 REDIS_PORT，认证口令使用 REDIS_PASSWORD。启动检查需要 INFO server 权限。
3. MySQL 可用但暂时没有 Redis 时，在运行配置中明确设置 CACHE_MODE=memory，再重启即可调试。删除此变量恢复 MySQL 默认 Redis 模式。正式模式不会在 Redis 故障时自动放行。MySQL 库仍为 finrisk，保留原五张业务表，首次启动会增加三张账户管理表，无需重新建库。不要分享 .run 中的真实口令。
4. 联合开发：先运行后端，在 frontend 下执行 npm.cmd run serve，打开 http://127.0.0.1:8085/ 。开发代理将 /api 保留原路径交给 8096。修改 Vue 页面后执行 npm.cmd run build 并重新运行后端。已复制本机课程依赖，换机时先执行 npm ci。仅重建前端不需要修改数据库。
5. 若 8096 已被占用，先检查 IDEA 是否已有 Finrisk 实例在运行。测试使用随机应用端口，完成后释放。模拟模型测试会短暂使用 19099。

## 账号与权限

登录时输入个人登录名和密码。原有 staff、audit、admin 仍可使用。首次升级时分别读取 STAFF_PASSWORD、AUDIT_PASSWORD、ADMIN_PASSWORD，为已有身份生成档案并保存密码摘要。之后修改环境变量不会重置密码。在“我的档案”修改密码后，重新登录即可。三个初始账号的联系方式留空，首次编辑时补全。

1. 在注册页填写登录名、姓名、部门、岗位、密码，并在电话和邮箱中至少填一项。登录名忽略大小写，允许不同人员同名。查看“我的档案”中的永久识别码，姓名、联系方式或权限改变后它仍然不变。
2. 普通员工注册完成即可使用。注册时可以一并申请财务复核员或审计管理员，已有员工也能在“权限申请”中提交理由。上一条申请结案前不能重复申请。待审或被驳回时保留当前权限。
3. 使用 admin 登录“组织与权限 → 权限审批”，核对申请人登录名、部门及理由，填写意见后通过或驳回。通过后旧会话失效，申请人重新登录获得新菜单。每个账号只有一个当前角色，升为复核员或管理员后不再显示填报入口。建议先完成个人在途报销再申请升权。
4. 复核员可查看员工档案，管理员可查看员工与复核员档案。可按姓名、编号或部门检索，在“报销记录”查看该人的单据。财务和审计按岗位访问全体报销单，不可经办本人单据。员工只看自己的单据。个人草稿仅本人可读写。
5. 管理员在“部门管理”新建和更名部门，在“人员档案”调动部门、停用、重新启用或收回复核权限。管理操作会让该用户的旧登录失效。管理员不能修改同级管理员。
6. 在 IDEA 的 Database 面板刷新 finrisk，查看 fin_account、fin_department、fin_role_request。src/main/resources/db/queries.sql 提供已关联姓名和部门的只读查询。演示模式使用独立 H2 内存账号库，每次重启恢复样本。

## 代码地图

| 入口 | 用途 |
| --- | --- |
| frontend/src/main.js、App.vue | Vue Router 哈希路由、角色菜单、登录和退出 |
| frontend/src/api.js | Axios 请求头、会话过期处理、Vuex 状态、角色待办 |
| frontend/src/views/AccountCenter.vue | 个人档案、人员、部门、权限审批 |
| frontend/src/views/ModelSettings.vue | 模型状态与本次运行的配置 |
| src/main/java/cn/fin/controller/AccountController.java | 注册、档案与管理接口 |
| service/AccountService.java、Passwords.java | 身份、权限、账号初始化、密码校验 |
| src/main/resources/db/accounts.sql | 三张账户管理表与唯一约束 |
| frontend/src/views/Apply.vue | 新建、手动暂存、恢复、重提上传 |
| frontend/src/views/Board.vue | 工作台、台账、商户归集、费用构成、预警、流程日志、费用标准 |
| frontend/src/views/Audit.vue | 原件预览、OCR、模型建议、复审、付款登记与归档 |
| src/main/java/cn/fin/controller/ClaimController.java | HTTP 接口、草稿和上传事务 |
| service/ProcessCache.java | Jedis、会话失效、草稿版本控制 |
| service/ModelAuditService.java | 模型请求、只读工具及返回验证 |
| service/ClaimService.java、risk/Risk.java | 工作流状态和权限、KNN 与规则 |
| repository/MysqlStore.java、InvoiceStore.java | 单据、事件、附件版本和模型结果 |
| src/main/resources/static/ui | Vue 自动生成的发布文件，不直接编辑 |
| src/main/resources/db | 原库建表及查询脚本 |

旧页面保留在 /classic.html，仅供比对。旧版说明见 legacy-guide.md，实际启动方式和路由以本页为准。原子目录 offline 的纯 JDK 演示不用于本版本。

## 如何演示一次完整流程

- 员工进入填写报销，填写商户和金额并暂存。切到台账再返回，可恢复文本。两个标签页读取相同版本后，先保存的一方成功，后一方被提示重新读取。重新读取会覆盖当前表单。
- 选择一份脱敏 JPG、PNG 或 PDF，最多 8 MB，PDF 最多五页。附件不进入草稿，恢复后需重新选择。重提保留原件历史版本。点击提交，系统校验并评分。新建草稿按账号保存一份，重提按单号分别保存。
- 财务在待办中核对原件、OCR、风险与限额，可选生成建议。驳回后员工修改并重提。通过时高风险送审计复审。付款只登记外部凭证，不转账。审计核验后归档。
- 商户档案基于当前可见单据按商户名称归集，点击查看往来可检索业务单。经营分析按类别分别统计申请和已登记付款。它们没有另建客户或合同主表。
- 多人演示请用不同浏览器标签页分别登录。测试环境请使用模拟姓名与联系方式。

## Redis 与接口

本机 redis.local.conf 关闭了 RDB 定时快照和 AOF。只重启 Spring Boot，Redis 中未过期的会话和草稿仍可使用。重启 Redis 会丢失未持久化的草稿并要求重新登录。已提交的单据、发票、审核建议和操作日志存入 MySQL，不依赖缓存恢复。

会话采用随机令牌，客户端仅在 sessionStorage 持有，通过 X-Session 传递。Redis 键按 demo 和 mysql 分离。session 生存 7200 秒，退出删除。draft 按用户和单号隔离，保存后 86400 秒过期。Lua 在一次操作内比较 revision、修改字段并刷新过期时间。提交前再次比较版本，MySQL 提交后仅清除本次版本。缓存没有原件、密码或 API Key。正式业务仍依赖 MySQL 事务。当前适用于单个 Spring Boot 实例。

| 方法 | URL | 说明 |
| --- | --- | --- |
| POST | /api/accounts/register | 登录名、姓名、岗位、部门、联系方式、密码和可选权限申请 |
| GET | /api/accounts/departments、/api/accounts/center | 注册的部门下拉列表、当前用户有权读取的档案与申请 |
| POST | /api/accounts/profile、password、request | 个人资料、改密与申请 |
| POST | /api/accounts/department、manage、decide | 部门管理、下级管理、权限审批 |
| GET、PUT | /api/models、/api/models/{provider} | 管理员读取状态、更新指定模型的本次配置 |
| POST | /api/sessions | JSON 登录，user、password，仅返回 token |
| GET、PUT、DELETE | /api/drafts/{id} | 读取、按版本保存或删除，0 代表新建，删除时传 revision 查询参数 |
| POST | /api/submit、/api/resubmit | multipart，含 attachment、draftVersion 和申请字段 |
| POST | /api/invoice/info | 表单 id，取有权查看的附件和审核信息 |
| GET | /api/invoice/download | id、fileId 作为查询参数，令牌不写入 URL |
| POST | /api/claims/{id}/reviews | JSON，含 fileId、provider、consent，不允许浏览器指定任意模型 URL |
| POST | /api/review、/api/confirm、/api/pay、/api/archive | 角色审批、复审、凭证登记、归档 |

## AI 智能体与配置

在 MySQL 模式用管理员进入“组织与权限 → 模型配置”，保存本次配置后点击“测试连接”。系统仅发送 120 元虚构样例，不读取发票，不写入审核历史。云端测试需确认，可能产生一至两次请求费用。

按课件路线 A 实现可选的一轮函数调用。后端发送 JSON POST，请求头携带 Bearer 认证。模型可直接回答，或返回 tool_calls。仅接受 check_expense 的空参数调用。程序绑定当前单据，查询类别限额并比对票号、金额字样，带原 tool_call_id 发回模型。第二次请求关闭工具，模型不得直接审批、写库或调用其他地址。最终意见按发票版本保存。文字匹配不等于税务验真。模型不兼容工具时在 IDEA 中设 AI_TOOLS=false。

用 MySQL 版管理员打开“组织与权限 → 模型配置”。在对应平台输入轮换后的密钥，点击“本次运行使用”。密钥只留在当前后端进程，不返回给其他用户，重启后恢复环境变量。演示模式的配置页面只读。请勿在模型 ID 栏输入密钥。界面的“已配置”只表示字段齐全，不代表已验证额度或接入权限。

- GPT 使用 OpenAI 官方 https://api.openai.com/v1/chat/completions ，环境变量为 FINRISK_GPT_KEY 和 FINRISK_GPT_MODEL。默认模型 gpt-4.1-mini。第三方中转密钥不要填到官方入口。
- DeepSeek 直连使用 DEEPSEEK_API_KEY、DEEPSEEK_MODEL。固定 https://api.deepseek.com/chat/completions
- 火山方舟使用 ARK_API_KEY 和 DOUBAO_MODEL。按本机请求示例，预填方舟托管的 deepseek-v4-1-flash-economy-261214，若使用豆包模型需换为已开通的豆包模型 ID。固定 https://ark.cn-beijing.volces.com/api/v3/chat/completions
- 本地：LOCAL_MODEL、LOCAL_MODEL_URL、可选 LOCAL_MODEL_KEY，默认 http://127.0.0.1:11434/v1/chat/completions 。只接受回环地址，不允许 URL 携带凭证、查询串或片段。
- 每次云端审核须确认外发范围。发送业务字段、风险信息、票面文字及必要的工具结果，不发送原件。OCR 使用本机 Python、Pillow、pypdfium2 与 Tesseract，详见 legacy-guide.md。

## 课程依据与验收

参考 Vue 基础与 Vue CLI 课件的单文件组件、响应式表单与路由，全栈 Web 课件的 Axios 请求，以及教师 examapp 的 Element Plus、Vuex、开发代理。参考 project/README.md 整理的登录 Mock、前端代理、路由刷新课堂记录及 project/demo1 的分层思路。项目创建与项目过程文档用于组织接口、业务、测试；redis使用.docx 用于会话与过期机制；AI 智能体课件第 20、37、40、41 页用于函数调用与托管接口的区分。实习方案第 50 题按单体分层完成，未引入微服务、注册中心或独立物流模块。

- 在 frontend 目录执行 node check.cjs 和 npm.cmd run build，检查十个页面的组件渲染和发布构建。
- 在项目目录执行 .\demo.cmd redis-test，使用真实 Redis、模拟单据及模拟模型，检查登录、草稿保存和恢复、旧版本冲突、权限、附件上传和提交后清理。每次测试有独立的 Redis 键前缀。
- MySqlWorkflowSmoke 使用实际 MySQL，默认连接 Redis。设置 CACHE_MODE=memory 可单独验收 MySQL。验证账户审批、三种角色、附件分块与版本、撤回、驳回重提、复审、付款登记、归档与九条事件。测试事务回滚并核对原单据和事件数量。运行时沿用 Finrisk MySQL 的环境变量。
- 测试未连接实际模型服务。真实推理效果和计费情况由实际接入的平台决定。
