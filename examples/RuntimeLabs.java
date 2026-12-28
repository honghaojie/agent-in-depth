import java.util.*;
import java.util.function.*;

final class RuntimeLabs {
    static String lab01() {
        // 输入约定为无引号的两列，备注也可能包含 timeout。
        String csv = "status,note\ntimeout,slow\nok,timeout recovered\ntimeout,late";
        long naive = csv.lines().filter(row -> row.contains("timeout")).count();
        long count = csv.lines().skip(1).map(row -> row.split(",", -1))
            .filter(fields -> fields[0].equals("timeout")).count();
        String report = "超时行数=" + count;
        Labs.eq(3L, naive);
        Labs.eq("超时行数=2", report);
        return "CSV 全行匹配=" + naive + "，按状态列生成报告 " + report;
    }

    static String lab02() {
        // 脚本模型只提议下一步。宿主决定是否调用工具、何时停机。
        Function<String,String> model = observation -> observation.isEmpty() ? "SUM" : "结果=" + observation;
        String first = model.apply("");
        Labs.eq("SUM", first);
        Supplier<Integer> tool = () -> List.of(2, 4, 1).stream().mapToInt(n -> n).sum();
        String answer = first.equals("SUM") ? model.apply(tool.get().toString()) : first;
        Labs.eq("结果=7", answer);
        Labs.eq("SUM", model.apply("")); // 漏回填会重复提议
        return "首轮=" + first + "，工具观察回填后=" + answer;
    }

    static String lab03() {
        // 简化启动依赖图。每轮仅启动依赖已经就绪的组件。
        Map<String,Set<String>> deps = Map.of("loop", Set.of("tools"), "tools", Set.of("config"),
            "config", Set.of(), "optional", Set.of("missing"));
        List<String> ready = new ArrayList<>();
        while (true) {
            var next = deps.keySet().stream().filter(k -> !ready.contains(k) && ready.containsAll(deps.get(k)))
                .sorted().findFirst();
            if (next.isEmpty()) break;
            ready.add(next.get());
        }
        Labs.eq(List.of("config", "tools", "loop"), ready);
        Labs.eq(false, ready.contains("optional"));
        return "启动序列=" + ready + "，未就绪数=" + (deps.size() - ready.size());
    }

    static String trace(List<String> actions, int budget) {
        List<String> events = new ArrayList<>(List.of("输入"));
        boolean observed = false;
        for (String action : actions) {
            if (action.equals("回答")) {
                events.add(observed ? "完成" : "缺证据");
                break;
            }
            if (budget == 0) { events.add("耗尽"); break; }
            budget--;
            events.add(action);
            observed = action.equals("读取");
            events.add(observed ? "有数据" : "无数据");
        }
        return String.join("→", events);
    }

    static String lab04() {
        String ok = trace(List.of("读取", "回答", "读取"), 1);
        String loop = trace(List.of("读取", "读取", "回答"), 1);
        Labs.eq("输入→读取→有数据→完成", ok);
        Labs.eq("输入→读取→有数据→耗尽", loop);
        Labs.eq("输入→缺证据", trace(List.of("回答"), 1));
        return ok + "，重复调用时 " + loop;
    }

    static String lab05() {
        var files = new HashMap<>(Map.of("report", "v1"));
        Map<String,Supplier<String>> tools = Map.of("read", () -> files.get("report"),
            "write", () -> files.put("report", "v2"));
        Set<String> allowed = Set.of("read");
        Function<String,String> dispatch = name -> !tools.containsKey(name) ? "未知"
            : allowed.contains(name) ? tools.get(name).get() : "拒绝";
        String denied = dispatch.apply("write");
        Labs.eq("拒绝", denied);
        Labs.eq("未知", dispatch.apply("other"));
        Labs.eq("v1", dispatch.apply("read"));
        return "写请求=" + denied + "，只读内容=" + files;
    }

    static String lab06() {
        List<String> journal = List.of("偏好=中文", "请求统计", "读取完成", "等待批准");
        List<String> window = journal.subList(journal.size() - 2, journal.size());
        List<String> memory = journal.stream().filter(e -> e.startsWith("偏好=")).toList();
        var restored = new ArrayList<>(journal);
        boolean canResume = restored.contains("批准") && !restored.contains("已发布");
        Labs.eq(false, window.contains("请求统计"));
        Labs.eq(List.of("偏好=中文"), memory);
        Labs.eq("请求统计", restored.get(1));
        Labs.eq(false, canResume);
        return "恢复历史=" + restored.size() + "，窗口=" + window + "，长期记忆=" + memory + "，可发布=" + canResume;
    }
}
