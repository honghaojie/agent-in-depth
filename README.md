# Agent In Depth · 零号线程

**从零搭建企业级 AI Agent 平台｜Java 21 · Spring Boot · Vue 3**

给助手三行 CSV。它应该把两条相同的正常记录都算进去，把唯一一次超时交给另一位复核者核对，在人批准后才允许发布。若报告已经保存、回执还没写入就退出，下次执行能否找回同一份结果？

这里有一套可以在本机复现这条路径的教学工程，以及 [36 篇技术文章](#文章与配套实验) 和 [36 个小实验](examples/README.md)。默认不需要推理密钥，所有业务输入请使用合成数据。

> **仅限单人本地实验。** 界面通过 `X-Demo-Actor` 切换演示角色，任何能访问接口的人都可以选择角色。禁止用于真实多租户、私密资料或公网服务。这里的发布只会向演示库写入一份统计结果，程序没有向 GitHub、知识社区或其他内容平台投稿的功能。

## 从一个问题开始

| 我想验证 | 阅读与动手 | 观察点 |
| --- | --- | --- |
| Agent 说完成，证据在哪里？ | [第一篇](articles/01.md) · [结果复核](src/test/java/io/threadzero/runtime/ReportAgentTest.java) | 改一行后旧报告必须被拒绝 |
| 两人能共用一个会话号吗？ | [会话隔离](articles/10.md) · [实验 10](examples/WorkspaceLabs.java) | 附件读取也需要限定范围 |
| 工具被发现就能调用吗？ | [MCP](articles/14.md) · [权限](articles/15.md) | 区分协议校验和资源授权 |
| 回执丢了能重发吗？ | [消息语义](articles/24.md) · [恢复测试](src/test/java/io/threadzero/RecoveryTest.java) | 检查最终可见的记录数 |
| 审批后重启怎么办？ | [审批](articles/26.md) · [恢复](articles/34.md) · [接收与回执](src/main/java/io/threadzero/Publisher.java) | 对照业务结果和任务状态 |

[六卷实验索引](examples/README.md) · [本地 API](GUIDE.md) · [数据库迁移](src/main/resources/db/migration/) · [控制台](web/src/) · [注册表设计](src/main/java/io/threadzero/registry/README.md)

## 快速开始

**Windows PowerShell** 在仓库根目录用 JDK 21 和 Maven 3.9 先验证第一篇。单测无需启动前端或外部模型。

```powershell
New-Item -ItemType Directory -Force examples/target | Out-Null
javac --release 17 -encoding UTF-8 -d examples/target examples/*.java
java -cp examples/target Labs 01
mvn "-Dtest=ReportAgentTest" test
```

### 路线 A · 只用 JDK 做一个实验

在仓库根目录执行，要求 JDK 17 或更高版本。以下命令使用 POSIX shell。

```sh
mkdir -p examples/target
javac --release 17 -encoding UTF-8 -d examples/target examples/*.java
java -cp examples/target Labs 24
java -cp examples/target Labs all
```

第 24 个实验比较请求丢失与回执丢失。将末尾编号换成 `01` 至 `36`，可以分别运行每一篇对应的实验。这些小程序通过内存对象和固定事件顺序说明机制，不能证明真实集群满足相同的保证。

### 路线 B · 一次跑完全部检查

使用 JDK 21、Maven 3.9、Node.js 22.12+ 或 24、npm、Python 3.10+。首次构建需要访问公开依赖仓库。请使用干净的实验环境，不要带入其他应用的 Spring 配置、数据源或代理凭据。

```sh
sh scripts/verify.sh
```

脚本构建 Vue，运行 Java 测试，编译 36 个实验，验证 MCP 子进程和 Python 复核逻辑，最后运行内存数据库演示。成功时末行包含 `PUBLISHED · 1 report · replay added 0`。整个演示无需启动 Web 监听。

### 路线 C · 打开本地管理台

完成路线 B 后可直接运行最后一条命令。Windows 可以在 `web` 目录运行 `npm ci`、`npm run build`，返回根目录后运行 Maven 和 Java 命令。

```sh
(cd web && npm ci && npm run build)
mvn clean package
java -jar target/agent-in-depth.jar
```

打开 <http://127.0.0.1:8080>。前端资源在 Maven 构建时从 `web/dist` 加入 JAR；只运行 Maven 可以测试后端，但全新目录需要先构建前端才有管理台。默认 H2 文件数据库位于当前目录的 `data/`。在相同目录重启可继续处理任务，同一数据库不要并行启动多个实例。按 Ctrl+C 退出。

1. **作者** → 新建任务，保留三行默认样例并提交。打开任务详情，核对 `api` 为 2 条、超时 0，`worker` 为 1 条、超时 1。
2. **复核员** → 选择待复核任务，执行复核。也可以跳过界面这一步，运行 `python3 worker/reviewer.py 任务UUID`，然后刷新。两种复核方式二选一。
3. **作者** → 核实报告和复核意见，点批准。此时读者还看不到报告。要验证拒绝分支，另建一条任务点拒绝。
4. **作者** → 执行发件箱。这会处理至多 100 个待发送项。再次执行，已送达的报告不应出现第二份。
5. **读者** → 查看发布报告。切换回作者，在事件记录中对照 `ACCEPTED` 和 `PUBLISHED` 两个发生时间。

## 在哪里读代码

```mermaid
flowchart LR
  UI[Vue 管理台] --> API[Spring MVC]
  API --> W[任务工作流]
  W --> A[报告 Agent]
  A --> M{动作选择}
  M --> S[默认确定性策略]
  M --> O[可选本机 Ollama]
  W --> I[(任务和复核收件箱)]
  I --> R[Java 或 Python 复核]
  R --> H[人工批准]
  H --> B[(事务发件箱)]
  B --> P[接收端幂等落库]
  P --> Q[发件端确认]
```

| 入口 | 建议带着什么问题读 |
| --- | --- |
| [报告运行时](src/main/java/io/threadzero/runtime/ReportAgent.java) | 为什么保留重复记录？模型反复提出同一动作时何时退出？ |
| [本机模型适配器](src/main/java/io/threadzero/runtime/OllamaModel.java) | 如何只把阶段交给模型，并限制工具集合、响应大小和时间？ |
| [实例目录](src/main/java/io/threadzero/registry/AgentRegistry.java) | 旧进程迟到续租，能否覆盖新一代实例？ |
| [接口](src/main/java/io/threadzero/Api.java) · [任务工作流](src/main/java/io/threadzero/Workflow.java) | 谁能批准？同请求号换输入和旧版本审批如何拒绝？ |
| [数据库迁移](src/main/resources/db/migration/V1__platform.sql) · [投递器](src/main/java/io/threadzero/Publisher.java) | 哪些状态一起提交？丢失回执怎样补记？ |
| [复核客户端](worker/reviewer.py) · [MCP 示例](mcp/report_server.py) | 两个独立进程如何交换确定范围内的数据？ |
| [Vue 控制台](web/src/App.vue) · [HTTP 客户端](web/src/api.ts) | 角色切换后如何重新加载可见内容？ |
| [接口集成测试](src/test/java/io/threadzero/PlatformTest.java) · [崩溃窗口测试](src/test/java/io/threadzero/RecoveryTest.java) | 如何断言并发批准只有一个赢家、重启后不重复发布？ |

### 数据与协议边界

- `service,status` 两列，最多 1000 条记录、请求中的 CSV 最多 32768 字符。服务名以英文字母或数字起始，可含点、下划线、连字符，最长 64 字符。状态只接受 `ok` 与 `timeout`，不解析带引号或内嵌换行的通用 CSV。
- 作者的 `requestId` 对同一份原始输入返回已有任务，修改输入再复用会得到 409。业务记录有唯一约束；并发首次请求仍可能重复计算，不能据此推断模型费用只产生一次。
- 主程序使用同一进程中的两个逻辑工作区，使用独立算法复算。可选的 Python 客户端通过本机 HTTP 读取待复核的样本，按版本回传判断。服务端也自行复算。实例目录是内存实现，进程重启后动态注册消失，默认两项本机能力重新创建。
- 任务通过版本号和状态进行条件更新。批准和发件记录一起提交；接收与回执分两个事务，使用同一关系数据库模拟接收端。接收成功、回执未到时，读者可能已看到报告，作者仍看到已批准。重新执行发件箱完成对账。默认由人触发发件箱，无后台自动重投。
- 应用是可运行的模块化单体。文章里讨论的真实组织登录、系统级工作区隔离、跨主机注册集群、消息中间件、模型网关和灰度调度没有接入生产基础设施。DeepSeek Harness 是文章的公开研究样本，Java 代码独立实现，不含其运行环境或私有扩展。

更多示例见 [HTTP 与本地扩展](GUIDE.md)。

## 文章与配套实验

文章使用笔名 **零号线程 · Thread Zero**。每篇末尾保留资料出处。文中的模拟故障、用量与部署规模都是教学材料。实验按主题提取最小机制，可能使用更小或不同的样本。完整清单见 [manifest.json](manifest.json)。

### 第一卷｜从零搭建第一台 AI Agent

| 篇号 | 技术文章 | 实验方法 |
| --- | --- | --- |
| 01 | [从零搭建一台属于自己的 AI Agent，究竟需要哪些组件？](articles/01.md) | [lab01()](examples/RuntimeLabs.java) |
| 02 | [为什么选择开源 Agent 框架，而不是直接调用大模型 API？](articles/02.md) | [lab02()](examples/RuntimeLabs.java) |
| 03 | [深入 DeepSeek Harness：一个 Agent 框架是如何运行起来的？](articles/03.md) | [lab03()](examples/RuntimeLabs.java) |
| 04 | [从用户输入到任务完成，拆解 Agent 的完整执行链路](articles/04.md) | [lab04()](examples/RuntimeLabs.java) |
| 05 | [Agent 为什么能够操作文件、执行命令和调用外部工具？](articles/05.md) | [lab05()](examples/RuntimeLabs.java) |
| 06 | [一个 Agent 如何保存会话、管理上下文和长期记忆？](articles/06.md) | [lab06()](examples/RuntimeLabs.java) |

### 第二卷｜从一个人使用到多人共享

| 篇号 | 技术文章 | 实验方法 |
| --- | --- | --- |
| 07 | [一台 Agent 如何支持多人同时使用？从单用户架构到多用户架构](articles/07.md) | [lab07()](examples/WorkspaceLabs.java) |
| 08 | [如何为每个用户创建独立工作区？Workspace 的设计与实现](articles/08.md) | [lab08()](examples/WorkspaceLabs.java) |
| 09 | [仅仅隔离目录就够了吗？深入 Linux 用户、用户组与 ACL](articles/09.md) | [lab09()](examples/WorkspaceLabs.java) |
| 10 | [如何保证不同用户之间的会话、附件和上下文相互隔离？](articles/10.md) | [lab10()](examples/WorkspaceLabs.java) |
| 11 | [如何构建个人工作区、团队共享区与公共任务区？](articles/11.md) | [lab11()](examples/WorkspaceLabs.java) |
| 12 | [用户离职、调岗、授权变更后，Agent 如何完成权限回收？](articles/12.md) | [lab12()](examples/WorkspaceLabs.java) |

### 第三卷｜让 Agent 真正具备业务执行能力

| 篇号 | 技术文章 | 实验方法 |
| --- | --- | --- |
| 13 | [如何让 Agent 接入 Git、数据库、日志和运维平台？](articles/13.md) | [lab13()](examples/ToolLabs.java) |
| 14 | [为什么需要 MCP？从零散工具调用到统一能力接入](articles/14.md) | [lab14()](examples/ToolLabs.java) |
| 15 | [同一台 Agent，不同用户如何拥有不同的工具权限？](articles/15.md) | [lab15()](examples/ToolLabs.java) |
| 16 | [如何构建统一的 Credentials 凭据管理与授权体系？](articles/16.md) | [lab16()](examples/ToolLabs.java) |
| 17 | [如何设计 AGENTS.md、Skills、Memory 和知识库的分层架构？](articles/17.md) | [lab17()](examples/ToolLabs.java) |
| 18 | [如何建设 Agent 插件市场与技能发布机制？](articles/18.md) | [lab18()](examples/ToolLabs.java) |

### 第四卷｜从一台 Agent 到多台 Agent

| 篇号 | 技术文章 | 实验方法 |
| --- | --- | --- |
| 19 | [为什么需要 Agent 注册中心？从单机实例到统一纳管](articles/19.md) | [lab19()](examples/MessageLabs.java) |
| 20 | [一台新 Agent 是如何注册、上线、续租和下线的？](articles/20.md) | [lab20()](examples/MessageLabs.java) |
| 21 | [Agent 如何发现其他 Agent？从服务发现到能力发现](articles/21.md) | [lab21()](examples/MessageLabs.java) |
| 22 | [两个不同服务器上的 Agent，究竟是如何通信的？](articles/22.md) | [lab22()](examples/MessageLabs.java) |
| 23 | [一条消息如何准确投递到目标工作区和会话？](articles/23.md) | [lab23()](examples/MessageLabs.java) |
| 24 | [Agent 通信如何解决消息丢失、重复消费和执行结果未知？](articles/24.md) | [lab24()](examples/MessageLabs.java) |

### 第五卷｜权限控制、审批与多 Agent 协作

| 篇号 | 技术文章 | 实验方法 |
| --- | --- | --- |
| 25 | [如何构建 Agent 权限中心？从 RBAC 到 ABAC 与资源级授权](articles/25.md) | [lab25()](examples/WorkflowLabs.java) |
| 26 | [Agent 如何实现人工审批、暂停执行与断点恢复？](articles/26.md) | [lab26()](examples/WorkflowLabs.java) |
| 27 | [如何实现临时高权、授权到期与权限自动回收？](articles/27.md) | [lab27()](examples/WorkflowLabs.java) |
| 28 | [Agent 之间如何分配任务、传递上下文与回收执行结果？](articles/28.md) | [lab28()](examples/WorkflowLabs.java) |
| 29 | [如何构建多角色 Agent 协作与工作流调度系统？](articles/29.md) | [lab29()](examples/WorkflowLabs.java) |
| 30 | [如何保证 Agent 的操作可追踪、可审计、可回滚？](articles/30.md) | [lab30()](examples/WorkflowLabs.java) |

### 第六卷｜从能用到稳定运行，再到规模化部署

| 篇号 | 技术文章 | 实验方法 |
| --- | --- | --- |
| 31 | [如何构建统一模型网关？多模型路由、负载均衡与会话亲和性](articles/31.md) | [lab31()](examples/ClusterLabs.java) |
| 32 | [为什么长对话越来越贵？Token、Prompt Cache 与模型成本治理](articles/32.md) | [lab32()](examples/ClusterLabs.java) |
| 33 | [多人共用 Agent，如何避免一个任务拖垮整台服务器？](articles/33.md) | [lab33()](examples/ClusterLabs.java) |
| 34 | [Agent 服务重启后，如何恢复正在执行的任务？](articles/34.md) | [lab34()](examples/ClusterLabs.java) |
| 35 | [如何实现几十台 Agent 的统一部署、配置下发与灰度升级？](articles/35.md) | [lab35()](examples/ClusterLabs.java) |
| 36 | [从单机到集群：一套完整的企业级 Agent 平台架构复盘](articles/36.md) | [lab36()](examples/ClusterLabs.java) |
