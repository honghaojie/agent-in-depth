import java.util.*;
import java.util.function.*;

final class WorkspaceLabs {
    static String lab07() {
        // 先排队，等第二个请求到达后才执行，稳定复现共享变量被覆盖。
        class Host { String current; }
        Host host = new Host();
        List<Supplier<String>> shared = new ArrayList<>(), bound = new ArrayList<>();
        for (String user : List.of("A", "B")) {
            host.current = user;
            shared.add(() -> host.current);
            bound.add(() -> user);
        }
        var wrong = shared.stream().map(Supplier::get).toList();
        var right = bound.stream().map(Supplier::get).toList();
        Labs.eq(List.of("B", "B"), wrong);
        Labs.eq(List.of("A", "B"), right);
        return "全局当前用户=" + wrong + "，提交时绑定=" + right;
    }

    static String lab08() {
        record Space(int id, String owner, String label) {}
        var spaces = new HashMap<String,Space>();
        Function<String,Space> open = user -> spaces.computeIfAbsent(user,
            key -> new Space(spaces.size() + 1, key, "草稿"));
        Space a = open.apply("A"), b = open.apply("B");
        Labs.eq(a.label(), b.label());
        Labs.eq(false, a.id() == b.id());
        Labs.eq(a, open.apply("A"));
        Labs.eq(2, spaces.size());
        return "同名工作区的独立编号=" + List.of(a.id(), b.id()) + "，重复打开后总数=" + spaces.size();
    }

    static String lab09() {
        // POSIX ACL 局部模型。所有者独立，命名用户优先于组，组权限取并后套 mask。
        record Acl(int owner, Map<String,Integer> named, Map<String,Integer> groups, int mask) {
            int bits(String user, Set<String> memberships) {
                if (user.equals("A")) return owner;
                int union = memberships.stream().mapToInt(g -> groups.getOrDefault(g, 0)).reduce(0, (a,b) -> a | b);
                return named.getOrDefault(user, union) & mask;
            }
        }
        Acl acl = new Acl(6, Map.of("B", 0), Map.of("team", 6), 4);
        var team = Set.of("team");
        var bits = List.of(acl.bits("A", team), acl.bits("B", team), acl.bits("C", team), acl.bits("D", Set.of()));
        Labs.eq(List.of(6, 0, 4, 0), bits);
        return "所有者、命名用户、组员、其他人的有效权限位=" + bits;
    }

    static String lab10() {
        record Key(String space, String session, String kind) {}
        Map<Key,String> store = new HashMap<>();
        Map<String,String> unscoped = new HashMap<>();
        for (String kind : List.of("会话", "附件", "上下文")) {
            for (String space : List.of("A", "B")) {
                String value = space + kind;
                unscoped.put("s1" + kind, value);
                store.put(new Key(space, "s1", kind), value);
            }
            Labs.eq("B" + kind, unscoped.get("s1" + kind));
            Labs.eq("A" + kind, store.get(new Key("A", "s1", kind)));
            Labs.eq(null, store.get(new Key("A", "s2", kind)));
        }
        return "只按会话与类型保留=" + unscoped.size() + "，加工作区后=" + store.size();
    }

    static String lab11() {
        record Item(String area, String owner, String content) {
            boolean visible(String user) {
                return switch (area) {
                    case "私人" -> owner.equals(user);
                    case "团队" -> Set.of("A", "B").contains(user);
                    case "公共" -> true;
                    default -> false;
                };
            }
        }
        Item raw = new Item("私人", "A", "样本,超时\n样本,成功");
        Item summary = new Item("团队", "A", "行数=" + raw.content().lines().count());
        var items = List.of(raw, new Item("私人", "B", "复核笔记"), summary, new Item("公共", "A", "待复核"));
        Function<String,List<String>> view = user -> items.stream().filter(i -> i.visible(user)).map(Item::content).toList();
        Labs.eq(List.of(raw.content(), "行数=2", "待复核"), view.apply("A"));
        Labs.eq(List.of("复核笔记", "行数=2", "待复核"), view.apply("B"));
        Labs.eq(List.of("待复核"), view.apply("C"));
        return "团队成员 B 可见=" + view.apply("B") + "，访客可见=" + view.apply("C");
    }

    static String lab12() {
        class Policy {
            int epoch = 1;
            boolean member = true;
            boolean valid(int bound) { return member && epoch == bound; }
        }
        Policy policy = new Policy();
        Map<String,Integer> issued = Map.of("连接", policy.epoch, "排队任务", policy.epoch, "工具", policy.epoch);
        LongSupplier active = () -> issued.values().stream().filter(policy::valid).count();
        long before = active.getAsLong();
        policy.member = false;
        policy.epoch++;
        Labs.eq(3L, before);
        Labs.eq(0L, active.getAsLong());
        policy.member = true;
        Labs.eq(0L, active.getAsLong());
        Labs.eq(true, policy.valid(policy.epoch));
        return "撤权前有效=" + before + "，重新加入后仍有效的旧授权=" + active.getAsLong();
    }
}
