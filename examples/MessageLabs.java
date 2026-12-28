import java.util.*;
import java.util.function.*;

final class MessageLabs {
    static String lab19() {
        record Node(String agent, int generation, String location) {}
        Map<String,Node> registry = new HashMap<>();
        Consumer<Node> register = next -> registry.merge(next.agent(), next,
            (old, fresh) -> fresh.generation() > old.generation() ? fresh : old);
        Node old = new Node("review", 1, "机位甲");
        register.accept(old);
        String cached = registry.get("review").location();
        register.accept(new Node("review", 2, "机位乙"));
        register.accept(old); // 迟到的旧登记
        Labs.eq(1, registry.size());
        Labs.eq("机位乙", registry.get("review").location());
        Labs.eq(false, cached.equals(registry.get("review").location()));
        return "静态地址=" + cached + "，注册中心当前记录=" + registry.get("review");
    }

    static String lab20() {
        class Lease {
            int until;
            boolean ready;
            Lease(int now) { until = now + 5; }
            boolean online(int now) { return ready && now < until; }
            boolean renew(int now) {
                if (!online(now)) return false;
                until = now + 5;
                return true;
            }
        }
        Lease node = new Lease(0);
        Labs.eq(false, node.online(1));
        node.ready = true;
        Labs.eq(true, node.renew(4));
        Labs.eq(true, node.online(5));
        Labs.eq(false, node.online(9));
        Labs.eq(false, node.renew(9));
        Lease replacement = new Lease(10);
        replacement.ready = true;
        Labs.eq(true, replacement.online(11));
        replacement.ready = false;
        Labs.eq(false, replacement.online(12));
        return "旧租约截止=" + node.until + "，截止时在线=" + node.online(9) + "，新实例下线后在线=" + replacement.online(12);
    }

    static String lab21() {
        record Node(String id, boolean up, Set<String> skills, int load) {}
        var nodes = List.of(new Node("A", true, Set.of("sum"), 0), new Node("B", false, Set.of("review"), 0),
            new Node("C", true, Set.of("review"), 4), new Node("D", true, Set.of("review"), 1));
        Function<String,String> select = skill -> nodes.stream().filter(Node::up)
            .filter(n -> n.skills().contains(skill)).min(Comparator.comparingInt(Node::load))
            .map(Node::id).orElse("无候选");
        Labs.eq("D", select.apply("review"));
        Labs.eq("A", select.apply("sum"));
        Labs.eq("无候选", select.apply("publish"));
        return "首个在线=" + nodes.stream().filter(Node::up).findFirst().orElseThrow().id() + "，复核选择=" + select.apply("review");
    }

    static String lab22() {
        record Envelope(String id, String from, String to, String space, List<Integer> sample) {}
        Deque<Envelope> inbox = new ArrayDeque<>();
        Map<String,String> status = new HashMap<>();
        Predicate<Envelope> receive = m -> {
            if (!m.to().equals("B") || !m.space().equals("复核区")) return false;
            inbox.add(m);
            status.put(m.id(), "已受理");
            return true;
        };
        Labs.eq(false, receive.test(new Envelope("m0", "A", "C", "复核区", List.of())));
        Labs.eq(true, receive.test(new Envelope("m1", "A", "B", "复核区", List.of(3, 4))));
        List<String> states = new ArrayList<>(List.of(status.get("m1")));
        Envelope job = inbox.remove();
        status.put(job.id(), "会话接纳");
        states.add(status.get("m1"));
        int result = job.sample().stream().mapToInt(n -> n).sum();
        status.put(job.id(), "完成=" + result);
        states.add(status.get("m1"));
        Labs.eq(List.of("已受理", "会话接纳", "完成=7"), states);
        Labs.eq(false, status.containsKey("m0"));
        return job.from() + "→" + job.to() + "/" + job.space() + " " + states;
    }

    static String lab23() {
        record Route(String space, String topic) {}
        var local = Map.of(new Route("甲", "汇总"), List.of("s1"), new Route("乙", "汇总"), List.of("s2"),
            new Route("甲", "复核"), List.of("s3", "s4"));
        Function<Route,String> route = key -> {
            List<String> matches = local.getOrDefault(key, List.of());
            return matches.size() == 1 ? matches.get(0) : "待分诊";
        };
        var results = List.of(route.apply(new Route("甲", "汇总")), route.apply(new Route("乙", "汇总")),
            route.apply(new Route("甲", "复核")), route.apply(new Route("丙", "汇总")));
        Labs.eq(List.of("s1", "s2", "待分诊", "待分诊"), results);
        return "两区同主题、歧义、未知路由=" + results;
    }

    static String lab24() {
        // 用单线程映射模拟原子写入。断连可能发生在投递前或提交后。
        record Receipt(int payload, int result) {}
        var ledger = new HashMap<String,Receipt>();
        BiFunction<String,Integer,String> deliver = (id, amount) -> {
            Receipt r = ledger.computeIfAbsent(id, k -> new Receipt(amount, amount * 2));
            return r.payload() == amount ? "完成=" + r.result() : "内容冲突";
        };
        Deque<String> pending = new ArrayDeque<>(List.of("job"));
        Labs.eq(null, ledger.get(pending.element())); // 首次丢包，发件箱仍在
        deliver.apply(pending.element(), 6); // 回执丢失，发送方仍未知
        Labs.eq(1, pending.size());
        String receipt = deliver.apply(pending.element(), 6);
        if (receipt.startsWith("完成=")) pending.remove();
        Labs.eq("完成=12", receipt);
        Labs.eq("内容冲突", deliver.apply("job", 7));
        Labs.eq(1, ledger.size());
        Labs.eq(0, pending.size());
        return "重试查回=" + receipt + "，账本=" + ledger + "，待发送=" + pending.size();
    }
}
