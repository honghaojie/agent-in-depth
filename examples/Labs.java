import java.util.*;
import java.util.function.Supplier;

public final class Labs {
    // 不依赖 JVM 的 -ea。失败时给出实际值，方便修改样本后观察差异。
    static void eq(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("预期 " + expected + "，实际 " + actual);
        }
    }

    public static void main(String[] args) {
        List<Supplier<String>> labs = List.of(
            RuntimeLabs::lab01, RuntimeLabs::lab02, RuntimeLabs::lab03,
            RuntimeLabs::lab04, RuntimeLabs::lab05, RuntimeLabs::lab06,
            WorkspaceLabs::lab07, WorkspaceLabs::lab08, WorkspaceLabs::lab09,
            WorkspaceLabs::lab10, WorkspaceLabs::lab11, WorkspaceLabs::lab12,
            ToolLabs::lab13, ToolLabs::lab14, ToolLabs::lab15,
            ToolLabs::lab16, ToolLabs::lab17, ToolLabs::lab18,
            MessageLabs::lab19, MessageLabs::lab20, MessageLabs::lab21,
            MessageLabs::lab22, MessageLabs::lab23, MessageLabs::lab24,
            WorkflowLabs::lab25, WorkflowLabs::lab26, WorkflowLabs::lab27,
            WorkflowLabs::lab28, WorkflowLabs::lab29, WorkflowLabs::lab30,
            ClusterLabs::lab31, ClusterLabs::lab32, ClusterLabs::lab33,
            ClusterLabs::lab34, ClusterLabs::lab35, ClusterLabs::lab36);
        String choice = args.length == 0 ? "all" : args[0];
        if (args.length > 1 || !choice.matches("all|0[1-9]|[12][0-9]|3[0-6]")) {
            System.err.println("用法 java -cp target Labs [01–36|all]");
            System.exit(2);
        }
        for (int i = 0; i < labs.size(); i++) {
            String id = String.format(Locale.ROOT, "%02d", i + 1);
            if (choice.equals("all") || choice.equals(id)) {
                try {
                    System.out.println(id + " PASS  " + labs.get(i).get());
                } catch (RuntimeException | AssertionError failure) {
                    throw new AssertionError(id + " FAIL", failure);
                }
            }
        }
    }
}
