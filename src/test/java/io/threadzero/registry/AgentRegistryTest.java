package io.threadzero.registry;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AgentRegistryTest {
    private static final Duration TTL = Duration.ofSeconds(10);
    private final TestClock clock = new TestClock();
    private final AgentRegistry registry = new AgentRegistry(clock);

    @Test
    void localAssistantsStayAvailableWithoutHeartbeats() {
        clock.now = Instant.parse("2300-01-01T00:00:00Z");
        var report = registry.resolve("lab", "report");
        assertTrue(report.ready());
        assertTrue(registry.resolve("review", "recount").ready());
        assertThrows(IllegalStateException.class, () -> registry.resolve("review", "report"));
        assertThrows(IllegalStateException.class, () -> registry.resolve("lab", "recount"));
        assertEquals(report, registry.renew(report.id(), report.epoch(), TTL));
    }

    @Test
    void renewalExtendsLeaseAndExactDeadlineRejectsTrafficAndLateHeartbeat() {
        var first = registry.register("worker", "demo", "sum", TTL);
        clock.now = first.expiresAt().minusSeconds(1);
        var renewed = registry.renew("worker", first.epoch(), TTL);
        assertEquals(clock.now.plus(TTL), renewed.expiresAt());
        clock.now = first.expiresAt();
        assertEquals(renewed, registry.resolve("demo", "sum"));
        clock.now = renewed.expiresAt();
        assertThrows(IllegalStateException.class, () -> registry.renew("worker", renewed.epoch(), TTL));
        assertThrows(IllegalStateException.class, () -> registry.resolve("demo", "sum"));
        assertFalse(registry.list().stream().filter(i -> i.id().equals("worker")).findFirst().orElseThrow().ready());
        assertTrue(registry.register("worker", "demo", "sum", TTL).epoch() > renewed.epoch());
    }

    @Test
    void drainRoutesToNextReadyInstanceAndCannotBeUndoneByHeartbeat() {
        var first = registry.register("a", "demo", "sum", TTL);
        var second = registry.register("b", "demo", "sum", TTL);
        assertEquals(first, registry.resolve("demo", "sum"));
        var snapshot = registry.list();
        assertFalse(registry.drain("a", first.epoch()).ready());
        assertTrue(snapshot.contains(first));
        assertThrows(IllegalStateException.class, () -> registry.renew("a", first.epoch(), TTL));
        assertEquals(second, registry.resolve("demo", "sum"));
    }

    @Test
    void replacementRejectsBothKindsOfStaleWrites() {
        var old = registry.register("a", "demo", "sum", TTL);
        var current = registry.register("a", "demo", "sum", TTL);
        assertEquals(old.epoch() + 1, current.epoch());
        assertThrows(IllegalStateException.class, () -> registry.drain("a", old.epoch()));
        assertThrows(IllegalStateException.class, () -> registry.renew("a", old.epoch(), TTL.multipliedBy(2)));
        assertEquals(current, registry.resolve("demo", "sum"));
    }

    @Test
    void concurrentRegistrationsHaveDistinctGenerations() throws Exception {
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Instance> register = () -> {
                start.await(5, TimeUnit.SECONDS);
                return registry.register("worker", "demo", "sum", TTL);
            };
            var left = pool.submit(register);
            var right = pool.submit(register);
            assertNotEquals(left.get().epoch(), right.get().epoch());
            assertEquals(2L, registry.resolve("demo", "sum").epoch());
        }
    }

    @Test
    void invalidLeaseDoesNotReplaceCurrentInstance() {
        var current = registry.register("worker", "demo", "sum", TTL);
        assertThrows(IllegalArgumentException.class, () -> registry.register("worker", "demo", "sum", Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> registry.renew("worker", current.epoch(), TTL.negated()));
        assertEquals(current, registry.resolve("demo", "sum"));
    }

    private static final class TestClock extends Clock {
        private Instant now = Instant.EPOCH;
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
        @Override public Instant instant() { return now; }
    }
}
