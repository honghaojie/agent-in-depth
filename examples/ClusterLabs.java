import java.util.*;
import java.util.function.*;

final class ClusterLabs {
    static String lab31() {
        record Model(String name, int window, int load) {}
        List<Model> live = new ArrayList<>(List.of(new Model("小", 4, 0), new Model("甲", 12, 2), new Model("乙", 12, 1)));
        Map<String,String> affinity = new HashMap<>();
        BiFunction<String,Integer,String> route = (session, size) -> {
            Comparator<Model> order = Comparator.<Model,Boolean>comparing(m -> !m.name().equals(affinity.get(session)))
                .thenComparingInt(Model::load);
            var chosen = live.stream().filter(m -> m.window() >= size).min(order);
            chosen.ifPresent(m -> affinity.put(session, m.name()));
            return chosen.map(Model::name).orElse("超限");
        };
        String first = route.apply("s1", 8);
        Labs.eq("乙", first);
        Labs.eq("乙", route.apply("s1", 2));
        Labs.eq("小", route.apply("s2", 2));
        live.removeIf(m -> m.name().equals(first));
        String fallback = route.apply("s1", 8);
        Labs.eq("甲", fallback);
        Labs.eq("超限", route.apply("s1", 13));
        return "长输入首选=" + first + "，下线后=" + fallback + "，会话绑定=" + new TreeMap<>(affinity);
    }

    static String lab32() {
        // 一个空格分词单元按 4 点计，连续前缀命中按 1 点计。
        record Bill(int units, int hits) {
            int cost() { return 4 * (units - hits) + hits; }
        }
        BiFunction<String,String,Bill> bill = (old, next) -> {
            String[] a = old.split(" "), b = next.split(" ");
            int prefix = 0;
            while (prefix < Math.min(a.length, b.length) && a[prefix].equals(b[prefix])) prefix++;
            return new Bill(b.length, prefix);
        };
        String previous = "规则 样本 统计";
        var stable = bill.apply(previous, previous + " 复核");
        var shifted = bill.apply(previous, "新规则 样本 统计 复核");
        Labs.eq(3, stable.hits());
        Labs.eq(0, shifted.hits());
        Labs.eq(7, stable.cost());
        Labs.eq(16, shifted.cost());
        Labs.eq(24, bill.apply("", previous + " 复核 重算 归档").cost());
        return "相同长度，稳定前缀费用=" + stable.cost() + "，首项变更费用=" + shifted.cost();
    }

    static String lab33() {
        record Task(String id, int remaining) {}
        Deque<Task> ready = new ArrayDeque<>(List.of(new Task("长", 9), new Task("短", 2)));
        Map<String,Integer> used = new TreeMap<>();
        List<String> events = new ArrayList<>();
        int serialFinish = ready.stream().mapToInt(Task::remaining).sum();
        int cap = 4, tick = 0, shortFinish = -1;
        while (!ready.isEmpty()) {
            Task t = ready.remove();
            tick++;
            int spent = used.merge(t.id(), 1, Integer::sum);
            if (t.remaining() == 1) {
                events.add(t.id() + "完成@" + tick);
                if (t.id().equals("短")) shortFinish = tick;
            } else if (spent >= cap) events.add(t.id() + "限额@" + tick);
            else ready.add(new Task(t.id(), t.remaining() - 1));
        }
        Labs.eq(List.of("短完成@4", "长限额@6"), events);
        Labs.eq(Map.of("短", 2, "长", 4), used);
        Labs.eq(true, shortFinish > 0 && shortFinish < serialFinish);
        return "串行短任务完成时刻=" + serialFinish + "，轮转调度=" + events + "，消耗=" + used;
    }

    static String lab34() {
        // 外部账本与任务快照是两个存储；丢失的是工作进程及其本地进度。
        class Store {
            int generation = 1;
            final Map<String,Integer> effects = new HashMap<>();
            final Set<String> done = new HashSet<>();
            String run(String id, int worker, boolean crash) {
                if (worker != generation) return "旧实例";
                if (done.contains(id)) return "跳过";
                Integer prior = effects.putIfAbsent(id, 5);
                if (crash) return "中断";
                done.add(id);
                return prior == null ? "新执行" : "对账恢复";
            }
        }
        Store store = new Store();
        Labs.eq("中断", store.run("T", 1, true));
        Labs.eq(false, store.done.contains("T"));
        store.generation++;
        Labs.eq("旧实例", store.run("T", 1, false));
        String result = store.run("T", 2, false);
        Labs.eq("对账恢复", result);
        Labs.eq("跳过", store.run("T", 2, false));
        Labs.eq(5, store.effects.values().stream().mapToInt(n -> n).sum());
        return result + "，账本=" + store.effects + "，完成标记=" + store.done;
    }

    static String lab35() {
        record Release(int binary, int config) {
            boolean healthy() { return binary == config; }
        }
        Release baseline = new Release(1, 1);
        List<Release> fleet = new ArrayList<>(Collections.nCopies(30, baseline));
        Function<Release,Integer> rollout = candidate -> {
            List<Release> prior = List.copyOf(fleet);
            int canaries = fleet.size() / 10;
            Collections.fill(fleet.subList(0, canaries), candidate);
            if (!fleet.stream().allMatch(Release::healthy)) {
                Collections.copy(fleet, prior);
                return canaries;
            }
            Collections.fill(fleet, candidate);
            return fleet.size();
        };
        int touched = rollout.apply(new Release(2, 1));
        Labs.eq(3, touched);
        Labs.eq(30, Collections.frequency(fleet, baseline));
        var good = new Release(2, 2);
        Labs.eq(30, rollout.apply(good));
        Labs.eq(30, Collections.frequency(fleet, good));
        return "不匹配时回退实例数=" + touched + "，修正后全量一致数=" + Collections.frequency(fleet, good);
    }

    static String lab36() {
        record Replica(String id, int version, boolean live, Set<String> capabilities) {
            OptionalLong probe(List<String> rows) {
                if (!live || !capabilities.contains("统计")) return OptionalLong.empty();
                return OptionalLong.of(rows.stream().filter("timeout"::equals).count());
            }
        }
        int desired = 2;
        List<String> sample = List.of("timeout", "ok", "timeout");
        var fleet = List.of(new Replica("A", 1, true, Set.of("统计")), new Replica("B", 2, true, Set.of()),
            new Replica("C", 2, false, Set.of("统计")), new Replica("D", 2, true, Set.of("统计")));
        List<Replica> deployed = fleet.stream().filter(n -> n.version() == desired).toList();
        var ready = deployed.stream().filter(n -> n.probe(sample).orElse(-1) == 2).map(Replica::id).toList();
        Labs.eq(3, deployed.size());
        Labs.eq(2L, deployed.stream().filter(Replica::live).count());
        Labs.eq(List.of("D"), ready);
        Labs.eq(2L, fleet.get(0).probe(sample).orElseThrow()); // 能答题但版本不符
        return "目标版本=" + desired + "，实际匹配数=" + deployed.size() + "，版本与业务均通过=" + ready;
    }
}
