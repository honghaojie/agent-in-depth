package io.threadzero.runtime;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OllamaModelTest {
    @Test void requiresExplicitLocalModel() throws Exception {
        assertDoesNotThrow(() -> { new ReportAgent(false, "").run("service,status\na,ok"); });
        for (String name : List.of("", "https://example.invalid", "model:cloud", "a\nb")) {
            assertThrows(IllegalArgumentException.class, () -> new ReportAgent(true, name));
        }
        var request = new OllamaModel("qwen2.5:3b").request(ReportAgent.State.READY);
        assertEquals("http://127.0.0.1:11434/api/generate", request.uri().toString());
        assertEquals("POST", request.method());
        assertEquals(15, request.timeout().orElseThrow().toSeconds());
    }

    @Test void requiresCompleteStructuredReply() throws Exception {
        String reply = "{\"done\":true,\"response\":\"{\\\"tool\\\":\\\"count\\\"}\"}";
        assertEquals("count", OllamaModel.decode(reply.getBytes(StandardCharsets.UTF_8)));
        for (String broken : List.of(reply.replace("true", "false"), "{}", reply.replace("tool", "other"))) {
            assertThrows(IllegalArgumentException.class, () -> OllamaModel.decode(broken.getBytes(StandardCharsets.UTF_8)));
        }
    }

    @Test void stopsAtResponseByteBudgetAcrossChunks() {
        var body = new OllamaModel.LimitedBody();
        var subscription = new java.util.concurrent.Flow.Subscription() {
            boolean cancelled;
            public void request(long n) {}
            public void cancel() { cancelled = true; }
        };
        body.onSubscribe(subscription);
        body.onNext(List.of(ByteBuffer.allocate(16_384)));
        assertFalse(subscription.cancelled);
        body.onNext(List.of(ByteBuffer.allocate(1)));
        assertTrue(subscription.cancelled);
        assertTrue(body.getBody().toCompletableFuture().isCompletedExceptionally());
    }
}
