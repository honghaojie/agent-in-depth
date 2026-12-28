package io.threadzero.registry;

import java.time.Instant;

/** 注册表在某一时刻返回的不可变快照。 */
public record Instance(String id, String workspace, String capability,
                       boolean ready, long epoch, Instant expiresAt) {
    Instance unavailable() {
        return new Instance(id, workspace, capability, false, epoch, expiresAt);
    }
}
