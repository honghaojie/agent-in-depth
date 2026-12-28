import java.util.*;
import java.util.function.*;

final class ToolLabs {
    static String lab13() {
        // 用本地表代表四个只读适配器，按实际运行版本关联证据。
        Map<String,String> revisions = Map.of("v1", "旧逻辑", "v2", "改动");
        Map<String,String> running = Map.of("node", "v1");
        Map<String,Integer> counts = Map.of("v1", 2, "v2", 0);
        List<String> logs = List.of("v1 timeout", "v2 ok", "v1 timeout");
        String actual = running.get("node");
        long observed = logs.stream().filter(line -> line.equals(actual + " timeout")).count();
        Labs.eq(counts.get(actual).longValue(), observed);
        Labs.eq(false, observed == counts.get("v2"));
        return "运行版本=" + actual + "，变更=" + revisions.get(actual) + "，日志与表一致的超时数=" + observed;
    }

    static String lab14() {
        // 只建模工具发现、参数约束与分派，不实现 MCP 传输协议。
        record Tool(String parameter, IntUnaryOperator invoke) {}
        Map<String,Tool> catalog = Map.of("double", new Tool("n", n -> n * 2));
        BiFunction<String,Map<String,Object>,String> call = (name, args) -> {
            Tool tool = catalog.get(name);
            if (tool == null) return "无此工具";
            if (args.size() != 1 || !(args.get(tool.parameter()) instanceof Integer n)) return "参数不符";
            return Integer.toString(tool.invoke().applyAsInt(n));
        };
        String name = catalog.keySet().iterator().next();
        String result = call.apply(name, Map.of(catalog.get(name).parameter(), 6));
        Labs.eq("12", result);
        Labs.eq("参数不符", call.apply(name, Map.of("n", "6")));
        Labs.eq("无此工具", call.apply("other", Map.of()));
        return "发现=" + catalog.keySet() + "，类型校验通过后结果=" + result;
    }

    static String lab15() {
        record Row(String area, int value) {}
        var rows = List.of(new Row("北", 2), new Row("南", 7), new Row("北", 1));
        var scopes = Map.of("A", Set.of("北"), "B", Set.of("南"));
        BiFunction<String,Set<String>,Integer> sum = (user, requested) -> rows.stream()
            .filter(r -> scopes.getOrDefault(user, Set.of()).contains(r.area()))
            .filter(r -> requested.contains(r.area())).mapToInt(Row::value).sum();
        Set<String> all = Set.of("南", "北");
        var totals = List.of(sum.apply("A", all), sum.apply("B", all), sum.apply("C", all));
        Labs.eq(List.of(3, 7, 0), totals);
        Labs.eq(0, sum.apply("A", Set.of("南")));
        return "同一聚合工具请求全部区域，A、B、未授权者分别得到=" + totals;
    }

    static String lab16() {
        // 只用非敏感的授权元数据。调用者拿到统计值，底层资源选择留在代理内部。
        record Scope(String user, String tool, String dataset) {}
        class Broker {
            final Set<Scope> grants = new HashSet<>();
            final Map<String,List<Integer>> data = Map.of("样本集", List.of(4, 9));
            OptionalInt count(Scope scope) {
                if (!grants.contains(scope) || !scope.tool().equals("count")) return OptionalInt.empty();
                return OptionalInt.of(data.get(scope.dataset()).size());
            }
        }
        Broker broker = new Broker();
        Scope scope = new Scope("A", "count", "样本集");
        broker.grants.add(scope);
        var first = broker.count(scope);
        Labs.eq(2, first.orElseThrow());
        Labs.eq(OptionalInt.empty(), broker.count(new Scope("B", "count", "样本集")));
        Labs.eq(OptionalInt.empty(), broker.count(new Scope("A", "count", "别集")));
        broker.grants.remove(scope);
        Labs.eq(OptionalInt.empty(), broker.count(scope));
        return "代理返回计数=" + first.getAsInt() + "，撤销后有值=" + broker.count(scope).isPresent();
    }

    static String lab17() {
        Set<String> rules = Set.of("read", "sum");
        List<String> skill = List.of("read", "sum", "publish");
        Map<String,String> memory = Map.of("A", "中文", "B", "英文");
        Map<String,String> knowledge = Map.of("timeout", "超时", "ok", "正常");
        var executable = skill.stream().filter(rules::contains).toList();
        String label = memory.get("A").equals("中文") ? knowledge.get("timeout") : "timeout";
        Labs.eq(List.of("read", "sum"), executable);
        Labs.eq(false, executable.contains("publish"));
        Labs.eq("超时", label);
        return "规则筛选后的技能步骤=" + executable + "，按偏好从知识表取词=" + label;
    }

    static String lab18() {
        class Market {
            final Map<Integer,Set<String>> releases = Map.of(1, Set.of("read"), 2, Set.of("read", "write"));
            final NavigableSet<Integer> reviewed = new TreeSet<>();
            Set<String> available(Set<String> user) {
                if (reviewed.isEmpty()) return Set.of();
                Set<String> actions = new TreeSet<>(releases.get(reviewed.last()));
                actions.retainAll(user);
                return actions;
            }
        }
        Market market = new Market();
        Set<String> editor = Set.of("read", "write");
        Labs.eq(Set.of(), market.available(editor));
        market.reviewed.add(1);
        Labs.eq(Set.of("read"), market.available(editor));
        market.reviewed.add(2);
        var upgraded = market.available(editor);
        Labs.eq(editor, upgraded);
        Labs.eq(Set.of("read"), market.available(Set.of("read")));
        market.reviewed.remove(2);
        Labs.eq(Set.of("read"), market.available(editor));
        return "编辑者升级后=" + upgraded + "，撤回新版后=" + market.available(editor);
    }
}
