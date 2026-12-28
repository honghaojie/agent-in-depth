# 复现实验与可选扩展

[返回首页](README.md)

## HTTP 工作流

先在本机运行带控制台的 JAR。以下示例使用演示角色请求头，不能替代认证。首次请求使用新编号，原样重试会返回同一条任务。故意换一行数据再用旧编号，期望 HTTP 409。

```sh
curl -i http://127.0.0.1:8080/api/tasks -H 'Content-Type: application/json' -H 'X-Demo-Actor: author' \
  --data '{"requestId":"example-01","csv":"service,status\napi,ok\nworker,timeout\napi,ok"}'
```

把下表的 `{id}` 换成返回的 `id`。每个请求均需携带 `X-Demo-Actor`；POST 使用 JSON。版本号以服务端当前值为准。以下为全新成功路径。

| 角色 | 方法与路径 | 请求体或观察 |
| --- | --- | --- |
| reviewer | GET `/api/assignments/{id}` | 只返回仍在收件箱的待复核输入 |
| reviewer | POST `/api/tasks/{id}/review` | `{"version":1}`，重新统计后进入待审批 |
| author | POST `/api/tasks/{id}/approve` | `{"version":2}`，返回稳定的操作号 |
| author | POST `/api/dispatch` | `{}`，第一次成功后再发返回 `delivered=0`（无其他任务时） |
| reader | GET `/api/publications` | 只返回共享结果，不返回原始数据 |
| author | GET `/api/state` | 最近 100 条任务、300 条事件与本地能力目录 |

拒绝使用 `reject`，待复核或待审批阶段可用 `cancel`。过期版本或重复审批返回 409，角色不符返回 403。独立复核客户端采用 `POST /api/assignments/{id}` 提交 `{"version":1,"matches":true}`，与人工触发 Java 复核竞争同一个待复核状态。客户端超时后先刷新状态，不要凭超时推断任务未创建。

## 复现丢回执

```sh
mvn -Dtest=RecoveryTest test
```

测试在临时文件库内建立任务，调用接收事务，跳过发送端确认，关闭 Spring 上下文。第二个上下文打开同一数据库，重复执行投递。断言仍然只有一份共享报告、一次接收事件。另一个测试故意改变批准后的内容，确认旧发件记录不能完成写入。这里模拟的是确定的事务窗口，未模拟断电或真实网络分区。

## 独立 MCP 示例

`python3 mcp/test_stdio.py` 会启动一次无监听端口的子进程，通过换行分隔的 JSON-RPC 消息验证初始化、工具列表、正常调用、非法参数与未知工具。手动接入支持 stdio 的本地客户端时，指定 Python 3.10+ 解释器和 `mcp/report_server.py` 的绝对路径。只实现 `2025-06-18` 的初始化、ping 与工具子集，无文件或命令工具；它与 Java 工作流独立，Java 默认不调用它。参考 [MCP 工具规范](https://modelcontextprotocol.io/specification/2025-06-18/server/tools)。

## 可选本机 Ollama

先自行准备支持结构化输出的本地模型，确认模型许可与运行资源。以下模型标识是示例，请换成已经安装在本机的名称。

```sh
java -jar target/agent-in-depth.jar --report.ollama.enabled=true --report.ollama.model=qwen2.5:3b
```

适配器仅向本机 `127.0.0.1:11434` 传递固定工具规则和当前状态，不上传 CSV。模型只选择 `count`、`render` 和 `finish`，工具负责实际计算。最大 6 步，每步最多等待 15 秒，拒绝未知动作。不会自动回退到远程服务。默认策略按固定顺序选择三个动作。参考 [Ollama 结构化输出](https://docs.ollama.com/capabilities/structured-outputs)。

## 可选 Docker Compose 与 PostgreSQL

在可信的个人电脑上安装 Docker Compose v2。先在环境变量 `DEMO_DB_PASSWORD` 中设置仅限本次演示的独立随机值，不要把值写入仓库或日志。首次构建需要下载公开依赖和镜像。

```sh
docker compose up --build
# 结束时，另开终端，保留同样的环境变量
docker compose down
```

容器使用端口 8080，仅映射到宿主机回环地址；数据库只在 Compose 网络内可见。命名卷会保留，修改初始化变量不会改变已有数据库的口令。H2 与 PostgreSQL 是独立数据集。请勿将此演示发布到局域网或公网。

## 公开使用边界

代码和文档用于个人学习与独立验证。外部依赖的许可请查阅各项目，例如 [Spring Boot](https://github.com/spring-projects/spring-boot)、[Vue](https://github.com/vuejs/core)、[Lucide](https://lucide.dev/license)、[H2](https://h2database.com/html/license.html)、[Flyway](https://github.com/flyway/flyway) 及 [PostgreSQL JDBC](https://github.com/pgjdbc/pgjdbc)。分发二进制前应另行核对实际打包依赖与许可。仓库未指定再分发许可证。
