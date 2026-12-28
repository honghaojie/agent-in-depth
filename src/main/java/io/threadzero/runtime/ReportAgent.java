package io.threadzero.runtime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class ReportAgent {
    private static final int MAX_STEPS = 6;
    private static final int MAX_ROWS = 1000;
    private static final int MAX_CHARS = 65_536;
    private static final Pattern ROW = Pattern.compile("([A-Za-z0-9][A-Za-z0-9._-]{0,63}),(ok|timeout)");
    private static final String TABLE = "| service | total | timeout |\n| --- | ---: | ---: |\n";
    private final Model model;

    public record Result(String report, List<String> trace) {
        public Result { trace = List.copyOf(trace); }
    }

    // The planning boundary carries no input rows, counts or rendered text.
    enum State { READY, COUNTED, RENDERED }
    interface Model { String next(State state); }
    private record Row(String service, boolean timeout) {}
    private record Counts(int total, int timeouts) {
        Counts plus(Counts other) { return new Counts(total + other.total, timeouts + other.timeouts); }
    }

    public ReportAgent() { this(ReportAgent::script); }

    @Autowired
    public ReportAgent(@Value("${report.ollama.enabled:false}") boolean enabled,
                       @Value("${report.ollama.model:}") String modelName) {
        this(enabled ? new OllamaModel(modelName) : ReportAgent::script);
    }

    ReportAgent(Model model) { this.model = model; }

    private static String script(State state) {
        return switch (state) {
            case READY -> "count";
            case COUNTED -> "render";
            case RENDERED -> "finish";
        };
    }

    public Result run(String csv) {
        var rows = parse(csv);
        var trace = new ArrayList<String>();
        State state = State.READY;
        Map<String, Counts> counts = Map.of();
        String report = null;
        for (int step = 1; step <= MAX_STEPS; step++) {
            String action = model.next(state);
            switch (action) {
                case "count" -> {
                    counts = count(rows);
                    report = null;
                    state = State.COUNTED;
                }
                case "render" -> {
                    if (state == State.READY) throw new IllegalArgumentException("Missing counts");
                    report = render(counts);
                    state = State.RENDERED;
                }
                case "finish" -> {
                    if (state != State.RENDERED) throw new IllegalArgumentException("Missing report");
                    trace.add(step + " finish");
                    return new Result(report, trace);
                }
                case null, default -> throw new IllegalArgumentException("Unsupported tool");
            }
            trace.add(step + " " + action);
        }
        throw new IllegalArgumentException("Step limit reached");
    }

    private static List<Row> parse(String csv) {
        if (csv == null || csv.length() > MAX_CHARS) throw new IllegalArgumentException("Invalid CSV size");
        String text = csv.replace("\r\n", "\n");
        if (text.endsWith("\n")) text = text.substring(0, text.length() - 1);
        String[] lines = text.split("\n", MAX_ROWS + 2);
        if (lines.length < 2 || lines.length > MAX_ROWS + 1 || !lines[0].equals("service,status")) {
            throw new IllegalArgumentException("Invalid CSV header or row count");
        }
        var rows = new ArrayList<Row>(lines.length - 1);
        for (int i = 1; i < lines.length; i++) {
            var match = ROW.matcher(lines[i]);
            if (!match.matches()) throw new IllegalArgumentException("Invalid CSV row");
            rows.add(new Row(match.group(1), match.group(2).equals("timeout")));
        }
        return rows;
    }

    private static Map<String, Counts> count(List<Row> rows) {
        var counts = new TreeMap<String, Counts>();
        for (Row row : rows) {
            counts.merge(row.service, new Counts(1, row.timeout ? 1 : 0), Counts::plus);
        }
        return counts;
    }

    private static String render(Map<String, Counts> counts) {
        var table = new StringBuilder(TABLE);
        counts.forEach((service, n) -> table.append("| ").append(service).append(" | ")
                .append(n.total).append(" | ").append(n.timeouts).append(" |\n"));
        return table.toString();
    }

    /** Share only the input grammar and table header. Check every reported row against two histograms. */
    public boolean verify(String csv, String report) {
        var rows = parse(csv);
        if (report == null || report.length() > TABLE.length() + rows.size() * 96
                || !report.startsWith(TABLE) || !report.endsWith("\n")) return false;
        var ok = new HashMap<String, Integer>();
        var timeout = new HashMap<String, Integer>();
        for (Row row : rows) (row.timeout ? timeout : ok).merge(row.service, 1, Integer::sum);
        int position = TABLE.length();
        String previous = "";
        while (position < report.length()) {
            int end = report.indexOf('\n', position);
            String line = report.substring(position, end);
            int separator = line.indexOf(" | ", 2);
            if (separator < 3 || !line.startsWith("| ")) return false;
            String service = line.substring(2, separator);
            int failures = timeout.getOrDefault(service, 0);
            int total = failures + ok.getOrDefault(service, 0);
            if (total == 0 || service.compareTo(previous) <= 0
                    || !line.equals("| " + service + " | " + total + " | " + failures + " |")) return false;
            ok.remove(service);
            timeout.remove(service);
            previous = service;
            position = end + 1;
        }
        return ok.isEmpty() && timeout.isEmpty();
    }
}
