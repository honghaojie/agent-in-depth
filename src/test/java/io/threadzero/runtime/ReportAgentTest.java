package io.threadzero.runtime;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReportAgentTest {
    private static final String HEADER = "service,status\n";
    private static final String SAMPLE = HEADER + "worker,timeout\napi,ok\napi,ok\n";
    private static final String REPORT = "| service | total | timeout |\n| --- | ---: | ---: |\n"
            + "| api | 2 | 0 |\n| worker | 1 | 1 |\n";
    private final ReportAgent agent = new ReportAgent();

    @Test void rejectsStaleReportAfterOneStatusChanges() {
        String first = HEADER + "api,ok\nworker,timeout\napi,ok\n";
        String second = HEADER + "api,ok\nworker,timeout\napi,timeout\n";
        String original = agent.run(first).report();
        assertEquals(REPORT, original);
        assertFalse(agent.verify(second, original));
        String updated = agent.run(second).report();
        assertEquals(REPORT.replace("| api | 2 | 0 |", "| api | 2 | 1 |"), updated);
        assertTrue(agent.verify(second, updated));
    }

    @Test void countsEveryRowAndKeepsTraceImmutable() {
        var result = agent.run(SAMPLE.replace("\n", "\r\n"));
        assertEquals(REPORT, result.report());
        assertEquals(List.of("1 count", "2 render", "3 finish"), result.trace());
        assertThrows(UnsupportedOperationException.class, () -> result.trace().clear());
        assertEquals(result, agent.run(SAMPLE.stripTrailing()));
        assertTrue(agent.run(SAMPLE + "api,timeout").report().contains("| api | 3 | 1 |"));
    }

    @Test void verifiesIndependentlyAndRejectsTampering() {
        var reviewer = new ReportAgent(state -> fail("verification must never ask the model"));
        assertTrue(reviewer.verify(SAMPLE, REPORT));
        assertFalse(reviewer.verify(SAMPLE, REPORT.replace("2", "1")));
        assertFalse(reviewer.verify(SAMPLE, REPORT.replace("0", "1")));
        assertFalse(reviewer.verify(SAMPLE, REPORT + "| api | 2 | 0 |\n"));
        assertFalse(reviewer.verify(SAMPLE, REPORT.stripTrailing()));
        assertFalse(reviewer.verify(SAMPLE, null));
    }

    @Test void rejectsMalformedDataBeforeCallingModel() {
        var strict = new ReportAgent(state -> fail("invalid input reached model"));
        assertThrows(IllegalArgumentException.class, () -> strict.run(null));
        for (String csv : List.of("", HEADER, "service,state\na,ok", HEADER + "\napi,ok",
                SAMPLE + "\n", HEADER + "api,ok\r", HEADER + "api,ok,x", HEADER + "api,",
                HEADER + ",ok", HEADER + "a,unknown", HEADER + "a, ok", HEADER + "a,OK",
                HEADER + "=cmd,ok", HEADER + "<tag>,ok", HEADER + "\"api\",ok",
                HEADER + "a".repeat(65) + ",ok", HEADER + "x,ok\n".repeat(1001),
                HEADER + ("a".repeat(64) + ",ok\n").repeat(1000))) {
            assertThrows(IllegalArgumentException.class, () -> strict.run(csv));
            assertThrows(IllegalArgumentException.class, () -> strict.verify(csv, REPORT));
        }
        assertTrue(agent.run(HEADER + "x,ok\n".repeat(1000)).report().contains("| x | 1000 | 0 |"));
    }

    @Test void modelCanRepeatToolsAndObservesTheUpdatedState() {
        var observations = new java.util.ArrayList<ReportAgent.State>();
        var actions = List.of("count", "render", "count", "render", "finish");
        var result = new ReportAgent(state -> {
            observations.add(state);
            return actions.get(observations.size() - 1);
        }).run(SAMPLE);
        assertEquals(REPORT, result.report());
        assertEquals(List.of(ReportAgent.State.READY, ReportAgent.State.COUNTED, ReportAgent.State.RENDERED,
                ReportAgent.State.COUNTED, ReportAgent.State.RENDERED), observations);
        assertEquals("5 finish", result.trace().getLast());
    }

    @Test void rejectsUnknownAndPrematureActionsAndBoundsRepeatedCalls() {
        for (String name : List.of("read_file", "render", "finish", "count extra")) {
            var error = assertThrows(IllegalArgumentException.class, () -> new ReportAgent(s -> name).run(SAMPLE));
            assertFalse(error.getMessage().contains(name));
        }
        var calls = new AtomicInteger();
        var stuck = new ReportAgent(state -> { calls.incrementAndGet(); return "count"; });
        assertThrows(IllegalArgumentException.class, () -> stuck.run(SAMPLE));
        assertEquals(6, calls.get());
    }
}
