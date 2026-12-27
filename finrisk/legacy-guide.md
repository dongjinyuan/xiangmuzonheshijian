# 衡信 · 智能财务风控系统

在 IDEA 打开 `G:\xiangmuzonhe`，按 Alt+1 展开 **finrisk → src → main**。只想看业务代码时，直接打开 `G:\xiangmuzonhe\finrisk` 也可以。按两次 Shift 搜索下表的文件名。若没有识别 Maven，右键 pom.xml，选择 Add as Maven Project，使用 JDK 17。

## 发票与智能审核

员工在新建和修改重提时上传一张 JPG、PNG 或一份 PDF，单文件最多 8 MB，图片最多 2400 万像素，PDF 最多五页。多张扫描件请合并为一份 PDF。每次重提都保留原件和原版本的建议。首次识别可能需要数秒。

财务复核员和审计管理员登录后进入 [智能审核](http://127.0.0.1:8096/ui/index.html#/review)。选择报销单，对照左侧发票、提取文字和右侧申报金额、商户、票号。规则与 KNN 在提交时自动算分。大模型由审核人手动触发，选择平台后点“生成审核建议”。云端每次调用都要确认外发范围，建议仅用脱敏票据。系统不向模型上传原文件，但提取文字可能包含姓名、税号、账号等信息。模型不会改变审批状态，也不会核对税务机关的验真数据库。无识别文字、OCR 有误或模型不可用时，请对照原件人工核实。

### 在 IDEA 设置模型

在“运行 → 编辑配置 → Finrisk MySQL → 环境变量”中保留原有登录参数，按需设置下表变量，保存后重启。Finrisk Demo 需要单独配置。不要把真实密钥写入 JavaScript、源码、共享配置或截图。

| 平台 | 环境变量 | 说明 |
| --- | --- | --- |
| DeepSeek | DEEPSEEK_API_KEY、DEEPSEEK_MODEL | 模型名默认 deepseek-flash |
| 豆包 | ARK_API_KEY、DOUBAO_MODEL | 使用火山方舟北京区域的 API Key 和已开通模型名或推理接入点 ID，亦支持 DOUBAO_API_KEY |
| 本地 | LOCAL_MODEL_URL、LOCAL_MODEL、LOCAL_MODEL_KEY | 默认 http://127.0.0.1:11434/v1/chat/completions 和 qwen2.5:1.5b，密钥可选。需提前启动兼容 Chat Completions 的本机服务，模型名须与已安装模型一致 |

本机解析器为 src/main/resources/invoice_reader.py。默认使用 C:/ProgramData/Miniconda3/python.exe，依赖 Pillow 与 pypdfium2，可用 INVOICE_PYTHON 指定其他解释器。Windows 扫描识别使用 TESSERACT_HOME（默认 E:/tessseract-ocr）下的 libtesseract-5.dll 和 tessdata/chi_sim.traineddata、eng.traineddata。优先读 PDF 文字层，每页文字不足 24 个字符时尝试 OCR，合并后最多留存前 6000 字符。图片模糊或缺少 OCR 库时可能无法自动读取。审核页显示的文本就是提供给模型的票面文字。

### 表与代码

在已有库上只执行一次 src/main/resources/db/invoice.sql。原 claims、events 保持不变。invoice_file 按 claim_id 和 revision 关联每版发票，invoice_part 按 file_id 和 part_no 存放 256 KiB 分块，model_review 按 file_id 保存模型、发起人、时间和结果。旧单据没有原件会明确标注，仍可查看。不导入演示样本。备份时包含五张表。

- controller/ClaimController.java 处理 multipart 上传、会话鉴权、版本检查和下载。
- repository/InvoiceStore.java 负责附件存取和审核建议，service/InvoiceReader.java 调用本地解析器，service/ModelAuditService.java 调用模型。
- static/js/review.js 为报销表单，static/js/invoice.js 为审核工作区与模型历史。
- SpringSmoke 测试真实 HTTP 上传、下载、角色权限和云端确认。设置 LOCAL_MODEL_URL=http://127.0.0.1:19099/v1/chat/completions 并清空 LOCAL_MODEL_KEY 后运行该测试，可启用进程内模拟模型服务。该测试地址不要用于日常运行。

## 登录与完整工作流

MySQL 模式的角色密码取自运行配置，和数据库密码分别设置。登录页选择角色后展开登录帮助，查看对应的变量名。重启后台后按 Ctrl+F5 刷新。演示模式的 demo123 不适用于 MySQL 模式。

1. 员工新建报销。提交时系统自动评分，财务复核前可以撤回，修改后沿用单号重新评分。
2. 财务在“我的待办”检查票据，填写意见。驳回后员工可修改重提。通过时，低中风险进入待付款，高风险（70 分及以上）进入审计复审。
3. 审计管理员在待办里处理高风险申请，可以驳回或通过。同票已有通过记录时须驳回核实。
4. 财务核实线下付款后登记唯一凭证号，系统不执行银行转账。审计管理员填写核验意见并归档。
5. 在台账搜索单号，查看时间线。重提覆盖原表单字段，日志保留历次事由与意见，不保留整份历史表单。单实例运行，避免两个服务同时操作同一数据库。

**演示建议** 仅在 Demo 中使用新票号 TEST-3001，办公采购填 90000 元触发高风险，切换角色演练复审。普通流程可用新票号 TEST-3002 和 600 元。MySqlWorkflowSmoke 为数据库集成测试，通过 HTTP 登录、事务内调用业务服务，测试结束回滚。

## 从一次报销看懂项目

1. 在 `resources/static/js/review.js` 的 openForm 填写报销。common.js 的 api 将表单 POST 到 /api/submit。
2. 在 `java/cn/fin/controller/ClaimController.java` 的 handle 接收请求，交给 service/ClaimService.java 的 call 校验身份和字段。
3. submit 检查票号，取同类已通过样本，调用 risk/Risk.java 的 assess。算法按规则分和第五近邻距离生成评分依据。
4. repository/MysqlStore.java 的 save 在同一事务内写报销单 claims 和日志 events。复核走 /api/review，由 review 更新待复核状态并追加日志。
5. 列表通过 /api/list 读取，员工仅能看自己的报销。工作台的金额和风险统计来自当前可见单据。

## 功能文件速查

后端相对目录为 `src/main/java/cn/fin`，前端相对目录为 `src/main/resources/static`。

| 要改的功能 | 文件 |
| --- | --- |
| 启动、切换存储、数据库启动检查 | Application.java |
| 接口入口、表单和会话请求头 | controller/ClaimController.java |
| 登录、权限、提交、复核、查询 | service/ClaimService.java |
| 限额、重复票、KNN 风险分 | risk/Risk.java |
| 单据字段、审计字段 | model/Claim.java、model/Event.java |
| 存储接口、MySQL 读写 | repository/Store.java、repository/MysqlStore.java |
| 内存样本 | demo/DemoData.java |
| 网页骨架与脚本顺序 | index.html、js/main.js |
| 登录页、背景 | js/login.js、images/sky.png |
| 导航和风险预警入口 | js/navigation.js |
| 工作台卡片、趋势和分布 | js/dashboard.js |
| 台账、风险预警筛选、表格 | js/claims.js |
| 新建、详情、复核弹窗 | js/review.js |
| 日志、评分规则说明 | js/audit.js、js/rules.js |
| 接口请求、金额格式、图标 | js/common.js |
| 颜色、布局、响应式样式 | css/style.css |

网页内容由 JavaScript 动态填入 index.html。修改算法后同步检查 rules.js 的说明和 navigation.js 的分级阈值。重新运行后按 Ctrl+F5 刷新页面。

## 在 IDEA 运行

在右上角选择运行配置，启动成功后打开 [本机工作台](http://127.0.0.1:8096)。两个应用共用端口，切换前先停止另一个。

| 配置 | 用途 |
| --- | --- |
| Finrisk MySQL | 本机数据库，重启后保留记录。不要选没有环境变量的临时 Application 配置。 |
| Finrisk Demo | 内存演示，三个角色密码均为 demo123，重启恢复 38 条样本。 |
| Finrisk Check | 只读诊断，不启动网站。默认检测本机握手，填写 DB_USER 和 DB_PASSWORD 后验证表的查询权限。 |

运行 → 编辑配置 → 环境变量中查看本地设置。DB_USER 是数据库账号，DB_PASSWORD 是数据库密码。STAFF_PASSWORD、AUDIT_PASSWORD、ADMIN_PASSWORD 分别为员工、复核员和审计管理员的网页登录密码，每项至少 8 位。不要把本地 .run 配置随源码发送。父目录和模块目录各有一份运行配置，修改时以当前打开的项目为准。

## 用 IDEA 管理 MySQL

1. 在视图 → 工具窗口 → Database 中打开 finrisk@127.0.0.1 的属性。如果没有显示，点加号，选择 Data Source → MySQL。主机填 127.0.0.1，端口 3306，数据库和用户均填 finrisk。密码使用 MySQL 运行配置的 DB_PASSWORD。
2. 若提示缺少驱动，点 Download missing driver files。离线时在 Drivers 的 Driver Files 中添加本机已有的 `E:\IDEAintellij\maven\m2\repository\com\mysql\mysql-connector-j\9.7.0\mysql-connector-j-9.7.0.jar`，驱动类 com.mysql.cj.jdbc.Driver。
3. 点击 Test Connection，通过后在 Schemas 勾选 finrisk，保存并刷新。展开 Tables，双击 claims 看报销单，双击 events 看审计日志。可在查询控制台运行 `src/main/resources/db/queries.sql` 中的只读查询。
4. 在网页以员工身份提交一张实际需要保留的单据，记录 BX 后面的编号。财务复核后，在最后一条查询里替换数字单号，可看到提交和复核两条事件。不要直接改状态列，以免遗漏审计记录。

数据库配置在 `src/main/resources/application.properties`。已有库默认不建表。只有全新空库才需先创建 finrisk 库并依次执行 `src/main/resources/db/schema.sql` 和 `src/main/resources/db/invoice.sql`，也可以在首次启动设置 DB_INIT=always。模拟数据不会写入 MySQL。

连接超时先在本机服务管理器检查 MySQL 是否运行。Access denied 表示核对数据库账号及权限，Unknown database 表示核对库名。若网页提示角色密码缺失，检查 IDEA 运行配置。IDEA 的 Database 数据源和 Spring Boot 的数据源独立设置。

## 其他目录

- pom.xml 管理 Maven 依赖。src/test/java/cn/fin 下的 SpringSmoke 运行演示接口测试，DatabaseCheck 检查数据库。
- spring-demo.cmd 启动 Spring Boot 演示。demo.cmd 同样使用 Spring Boot，支持上传与审核。offline 文件夹保留旧版 JDK 参考代码，不支持新版附件接口。
- build、target 是编译输出，修改源代码请回到 src。设计与验收.md 记录算法和测试场景。
