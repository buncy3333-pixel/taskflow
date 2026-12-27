import java.util.*;

public class SchedulerTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("PASS " + what);
    }

    static void expectIllegalArgument(String label, Runnable action) {
        try {
            action.run();
            check(false, label);
        } catch (IllegalArgumentException e) {
            check(true, label);
        }
    }

    public static void main(String[] args) {
        var a = Scheduler.parse("\n  A,a,3\nB,b,2,A\nC,c,4,A\nD,d,2,B;C\nE,e,3,C\n");
        var r = Scheduler.kahn(a);
        check(r.valid && r.duration == 10, "duration is 10");
        check(r.order.equals(List.of("A", "B", "C", "D", "E")), "execution order");
        check(r.criticalPath.equals(List.of("A", "C", "E")), "critical path");
        check(Arrays.equals(r.finish, Scheduler.naive(a, 5000).finish), "naive matches");

        var legacy = Scheduler.kahn(Scheduler.parse("A,3\nB,2,A\nC,4,A\nE,3,C"));
        check(legacy.valid && legacy.duration == 10, "legacy format supported");

        var dupDeps = Scheduler.kahn(List.of(
                new Scheduler.Task("A", "a", 2, List.of()),
                new Scheduler.Task("B", "b", 3, List.of("A", "A", " A "))
        ));
        check(dupDeps.valid && dupDeps.finish[1] == 5, "duplicate deps deduplicated");

        var c = Scheduler.parse("A,a,2,C\nB,b,3,A\nC,c,4,B\nD,d,1,C");
        var k = Scheduler.kahn(c);
        check(!k.valid && new HashSet<>(k.cycle).equals(Set.of("A", "B", "C")), "cycle found, D excluded");
        check(!Scheduler.naive(c, 5000).valid, "naive finds cycle");

        var self = Scheduler.kahn(Scheduler.parse("X,x,5,X"));
        check(!self.valid && self.cycle.equals(List.of("X")), "self-dependency");

        var zero = Scheduler.kahn(Scheduler.parse("A,a,0"));
        check(zero.valid && zero.criticalPath.equals(List.of("A")), "zero duration");

        expectIllegalArgument("unknown prerequisite rejected", () -> Scheduler.kahn(Scheduler.parse("A,a,1,Z")));
        expectIllegalArgument("negative duration rejected", () -> Scheduler.kahn(Scheduler.parse("A,a,-1")));
        expectIllegalArgument("duplicate ID rejected", () -> Scheduler.kahn(Scheduler.parse("A,a,1\nA,b,2")));
        expectIllegalArgument("empty input rejected", () -> Scheduler.parse("  \n  "));
    }
}