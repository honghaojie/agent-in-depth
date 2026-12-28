package io.threadzero.runtime;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class OllamaModel implements ReportAgent.Model {
    private static final URI ENDPOINT = URI.create("http://127.0.0.1:11434/api/generate");
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);
    private final HttpClient client;
    private final String model;

    OllamaModel(String model) {
        if (model == null || !model.matches("[A-Za-z0-9][A-Za-z0-9_.:-]{0,95}")
                || model.toLowerCase(java.util.Locale.ROOT).contains("cloud")) {
            throw new IllegalArgumentException("Local Ollama model required");
        }
        this.model = model;
        client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY)
                .followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(2)).build();
    }

    HttpRequest request(ReportAgent.State state) throws IOException {
        var schema = Map.of("type", "object", "required", List.of("tool"), "additionalProperties", false,
                "properties", Map.of("tool", Map.of("type", "string", "enum", List.of("count", "render", "finish"))));
        String prompt = "Choose one tool. READY needs count. COUNTED needs render. RENDERED needs finish. State: " + state;
        byte[] body = JSON.writeValueAsBytes(Map.of("model", model, "prompt", prompt, "stream", false,
                "format", schema, "options", Map.of("temperature", 0, "num_predict", 32)));
        return HttpRequest.newBuilder(ENDPOINT).timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
    }

    @Override public String next(ReportAgent.State state) {
        try {
            var pending = client.sendAsync(request(state), info -> new LimitedBody());
            try {
                var response = pending.get(15, TimeUnit.SECONDS);
                if (response.statusCode() == 200) return decode(response.body());
            } finally {
                if (!pending.isDone()) pending.cancel(true);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException | ExecutionException | TimeoutException | RuntimeException ignored) {
            // Do not expose transport details, parser context or model output.
        }
        throw new IllegalArgumentException("Local model request failed");
    }

    static String decode(byte[] bytes) throws IOException {
        var envelope = JSON.readTree(bytes);
        if (envelope.path("done").isBoolean() && envelope.path("done").booleanValue()
                && !envelope.has("error") && envelope.path("response").isTextual()) {
            var action = JSON.readTree(envelope.get("response").textValue());
            if (action.size() == 1 && action.path("tool").isTextual()) return action.get("tool").textValue();
        }
        throw new IllegalArgumentException("Invalid model reply");
    }

    // Enforce the cap even for chunked responses with no Content-Length.
    static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private Flow.Subscription subscription;
        private int remaining = 16_384;

        @Override public CompletionStage<byte[]> getBody() { return delegate.getBody(); }
        @Override public void onSubscribe(Flow.Subscription s) { subscription = s; delegate.onSubscribe(s); }
        @Override public void onError(Throwable error) { delegate.onError(error); }
        @Override public void onComplete() { delegate.onComplete(); }
        @Override public void onNext(List<ByteBuffer> buffers) {
            for (var buffer : buffers) {
                remaining -= buffer.remaining();
                if (remaining < 0) {
                    subscription.cancel();
                    delegate.onError(new IOException("Model reply too large"));
                    return;
                }
            }
            delegate.onNext(buffers);
        }
    }
}
