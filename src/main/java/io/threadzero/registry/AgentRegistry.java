package io.threadzero.registry;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

@Service
public class AgentRegistry {
    private final Clock clock;
    // 同一把锁保护代次分配、校验、状态更新和读取快照。
    private final Map<String, Instance> instances = new TreeMap<>();

    public AgentRegistry() {
        this(Clock.systemUTC());
    }

    @Autowired(required = false)
    public AgentRegistry(Clock clock) {
        this.clock = Objects.requireNonNull(clock);
        addLocal("local-report", "lab", "report");
        addLocal("local-recount", "review", "recount");
    }

    private void addLocal(String id, String workspace, String capability) {
        instances.put(id, new Instance(id, workspace, capability, true, 1, Instant.MAX));
    }

    public synchronized Instance register(String id, String workspace, String capability, Duration ttl) {
        if (id == null || id.isBlank() || workspace == null || workspace.isBlank()
                || capability == null || capability.isBlank()) {
            throw new IllegalArgumentException("实例 ID、工作区和能力不能为空");
        }
        var previous = instances.get(id);
        long epoch = previous == null ? 1 : Math.incrementExact(previous.epoch());
        var instance = new Instance(id, workspace, capability, true, epoch, deadline(clock.instant(), ttl));
        instances.put(id, instance);
        return instance;
    }

    public synchronized Instance renew(String id, long epoch, Duration ttl) {
        var now = clock.instant();
        var current = requireActive(id, epoch, now);
        var next = deadline(now, ttl);
        if (!next.isAfter(current.expiresAt())) {
            return current;
        }
        var renewed = new Instance(id, current.workspace(), current.capability(), true, epoch, next);
        instances.put(id, renewed);
        return renewed;
    }

    public synchronized Instance drain(String id, long epoch) {
        var drained = requireActive(id, epoch, clock.instant()).unavailable();
        instances.put(id, drained);
        return drained;
    }

    public synchronized List<Instance> list() {
        var now = clock.instant();
        instances.replaceAll((id, instance) -> expire(instance, now));
        return List.copyOf(instances.values());
    }

    public Instance resolve(String workspace, String capability) {
        return list().stream()
                .filter(Instance::ready)
                .filter(instance -> instance.workspace().equals(workspace))
                .filter(instance -> instance.capability().equals(capability))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("没有匹配的就绪实例"));
    }

    private Instance requireActive(String id, long epoch, Instant now) {
        var current = instances.computeIfPresent(id, (key, value) -> expire(value, now));
        if (current == null || current.epoch() != epoch || !current.ready()) {
            throw new IllegalStateException("实例不存在、代次不匹配或租约已失效");
        }
        return current;
    }

    private static Instance expire(Instance instance, Instant now) {
        return instance.ready() && !now.isBefore(instance.expiresAt()) ? instance.unavailable() : instance;
    }

    private static Instant deadline(Instant now, Duration ttl) {
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("租期必须大于零");
        }
        return now.plus(ttl);
    }
}
