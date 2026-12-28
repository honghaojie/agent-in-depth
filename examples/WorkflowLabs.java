import java.util.*;
import java.util.function.*;

final class WorkflowLabs {
    static String lab25() {
        record Subject(String role, String team, int clearance) {}
        record Resource(String team, int level, boolean reviewed) {}
        Set<String> publishers = Set.of("editor", "owner");
        BiPredicate<Subject,Resource> publish = (s, r) -> publishers.contains(s.role())
            && s.team().equals(r.team()) && s.clearance() >= r.level() && r.reviewed();
        Subject editor = new Subject("editor", "甲", 2);
        var decisions = List.of(new Resource("甲", 2, true), new Resource("乙", 2, true),
            new Resource("甲", 3, true), new Resource("甲", 2, false)).stream()
            .map(r -> publish.test(editor, r)).toList();
        Labs.eq(List.of(true, false, false, false), decisions);
        Labs.eq(false, publish.test(new Subject("reader", "甲", 3), new Resource("甲", 1, true)));
        return "角色允许后再检查团队、级别和审阅状态=" + decisions;
    }

    static String lab26() {
        record Action(String task, String operation, String target, int revision) {}
        record Approval(Action approved, int expires) {}
        class Checkpoint {
            final Set<Action> completed = new HashSet<>();
            String resume(Action next, Approval decision, int now, boolean stillAllowed) {
                if (completed.contains(next)) return "已完成";
                if (decision == null) return "暂停";
                if (!decision.approved().equals(next) || now >= decision.expires() || !stillAllowed) return "需复核";
                completed.add(next);
                return "发布";
            }
        }
        Action draft = new Action("T", "发布", "团队", 1);
        Checkpoint state = new Checkpoint();
        Approval permit = new Approval(draft, 5);
        Labs.eq("暂停", state.resume(draft, null, 1, true));
        Labs.eq("需复核", state.resume(new Action("T", "发布", "团队", 2), permit, 2, true));
        Labs.eq("需复核", state.resume(draft, permit, 2, false));
        Labs.eq("需复核", state.resume(draft, permit, 5, true));
        Labs.eq(0, state.completed.size());
        // 各项拒绝测试共用未提交的快照，下面独立选择有效时间。
        Labs.eq("发布", state.resume(draft, permit, 3, true));
        Labs.eq("已完成", state.resume(draft, permit, 4, true));
        Labs.eq(1, state.completed.size());
        return "复核后实际发布的动作=" + state.completed;
    }

    static String lab27() {
        record Grant(String task, int begin, int end) {}
        Map<String,Grant> active = new HashMap<>(Map.of("A", new Grant("T", 3, 6)));
        BiPredicate<String,Integer> allowed = (task, now) -> {
            Grant g = active.get("A");
            return g != null && task.equals(g.task()) && now >= g.begin() && now < g.end();
        };
        var checks = List.of(2, 3, 5, 6).stream().map(t -> allowed.test("T", t)).toList();
        Labs.eq(List.of(false, true, true, false), checks);
        Labs.eq(false, allowed.test("U", 4));
        active.values().removeIf(g -> g.end() <= 7); // 即使清理延后，截止点已拒绝
        Labs.eq(0, active.size());
        return "时刻 2、3、5、6 的临时权限=" + checks + "，清理后剩余=" + active.size();
    }

    static String lab28() {
        record Job(String id, String worker, Map<String,Integer> context) {}
        record Reply(String id, String worker, int result) {}
        Map<String,Integer> source = Map.of("ok", 4, "timeout", 2, "草稿编号", 9);
        var selected = new TreeMap<String,Integer>();
        for (String key : List.of("ok", "timeout")) selected.put(key, source.get(key));
        Job job = new Job("review-1", "B", Map.copyOf(selected));
        Reply answer = new Reply(job.id(), job.worker(), job.context().values().stream().mapToInt(n -> n).sum());
        Map<String,Integer> accepted = new HashMap<>();
        Predicate<Reply> collect = r -> job.id().equals(r.id()) && job.worker().equals(r.worker())
            && accepted.putIfAbsent(r.id(), r.result()) == null;
        Labs.eq(false, job.context().containsKey("草稿编号"));
        Labs.eq(false, collect.test(new Reply("other", "B", 1)));
        Labs.eq(false, collect.test(new Reply(job.id(), "C", 1)));
        Labs.eq(true, collect.test(answer));
        Labs.eq(false, collect.test(answer));
        Labs.eq(Map.of("review-1", 6), accepted);
        return "下发字段=" + selected.keySet() + "，归并结果=" + accepted;
    }

    static String lab29() {
        record Step(String state, String role, String event) {}
        Map<Step,String> transitions = Map.of(
            new Step("草拟", "作者", "提交"), "待审",
            new Step("待审", "复核", "打回"), "草拟",
            new Step("待审", "复核", "通过"), "待发",
            new Step("待发", "发布者", "发布"), "完成");
        List<String> history = new ArrayList<>(List.of("草拟"));
        BiPredicate<String,String> step = (role, event) -> {
            String next = transitions.get(new Step(history.get(history.size() - 1), role, event));
            return next != null && history.add(next);
        };
        Labs.eq(true, step.test("作者", "提交"));
        Labs.eq(false, step.test("作者", "通过"));
        Labs.eq(true, step.test("复核", "打回"));
        Labs.eq(false, step.test("发布者", "发布"));
        step.test("作者", "提交");
        step.test("复核", "通过");
        step.test("发布者", "发布");
        Labs.eq(List.of("草拟", "待审", "草拟", "待审", "待发", "完成"), history);
        return "含打回的合法状态序列=" + history;
    }

    static String lab30() {
        record Entry(String task, String actor, String operation, int before, int after) {}
        List<Entry> audit = new ArrayList<>();
        List<String> notices = new ArrayList<>();
        int version = 1;
        Entry change = new Entry("T", "编辑", "升级", version, version + 1);
        audit.add(change);
        version = change.after();
        notices.add("启用 v" + version);
        // 仅当现值仍是本次写入值才允许回退。已送出的通知只能追加更正。
        IntPredicate reversible = current -> current == change.after();
        Labs.eq(false, reversible.test(3));
        if (reversible.test(version)) {
            audit.add(new Entry(change.task(), "复核", "回退", version, change.before()));
            version = change.before();
            notices.add("更正为 v" + version);
        }
        Labs.eq(1, version);
        Labs.eq(2, audit.size());
        Labs.eq(audit.get(0).after(), audit.get(1).before());
        Labs.eq(List.of("启用 v2", "更正为 v1"), notices);
        return "版本=" + version + "，审计条数=" + audit.size() + "，不可撤回的通知记录=" + notices;
    }
}
