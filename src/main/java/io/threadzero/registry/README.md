# 实例注册与租约

`AgentRegistry` 是单进程内存服务。Spring 有可注入的 `Clock` 时使用它，缺省用 UTC 系统时钟。单测可以直接调用 `new AgentRegistry(clock)`。

```java
var registry = new AgentRegistry();
var worker = registry.register("worker-1", "demo", "sum", Duration.ofSeconds(30));
var target = registry.resolve("demo", "sum");
registry.renew(worker.id(), worker.epoch(), Duration.ofSeconds(60));
registry.drain(worker.id(), worker.epoch());
```

- 实例 ID 在本注册表内全局唯一。同 ID 注册立即替换旧实例，代次从 1 递增。实例进程应保存注册返回的代次，续租和排空时原样传回。服务在同一把锁内校验代次并更新记录。
- 租期必须为正。续租取原截止时间与当前时刻加租期中的较晚值。到达截止时刻即过期，读取或操作时惰性标记。排空立即停止接收新请求，已经交给调用方的任务由调用方收尾。
- 未知 ID、旧代次、排空或过期后的续租和排空会抛出 `IllegalStateException`。重新注册可恢复就绪。
- `list()` 按 ID 升序返回不可变快照，保留每个 ID 的最后一代，已排空和过期的实例显示为 `ready=false`。`resolve` 精确匹配工作区和能力，返回排序最靠前的就绪实例，无可用实例时抛出 `IllegalStateException`。
- 内置 `local-report`（`lab/report`）和 `local-recount`（`review/recount`）以 `Instant.MAX` 表示无需心跳。可显式排空，同 ID 重新注册后按普通租约处理。

进程重启后只恢复两个内置助手，代次不跨进程持久化。该实现保留每个 ID 的最新记录，适合少量固定实例的教学演示。

在工程根目录使用 Java 21 运行 `mvn -Dtest=AgentRegistryTest test`。单测不启动 Spring 容器，也不依赖真实等待。
