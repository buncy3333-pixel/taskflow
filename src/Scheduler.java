import java.util.*;

/** Core algorithm. Tasks are numbered 0..n-1 internally. */
public class Scheduler {
    public record Task(String id, String name, long duration, List<String> deps) {}

    public static class Result {
        public boolean valid;
        public List<String> order = new ArrayList<>(), criticalPath = new ArrayList<>(), cycle = new ArrayList<>();
        public long[] start, finish;
        public long duration, taskChecks, edgesExamined;
    }

    /** Turns each prerequisite ID into an array index, deduplicates edges, and validates inputs. */
    static int[][] index(List<Task> tasks) {
        if (tasks == null || tasks.isEmpty()) {
            throw new IllegalArgumentException("Add at least one task.");
        }
        Map<String, Integer> pos = new HashMap<>();
        for (Task t : tasks) {
            if (t.id() == null || t.id().isBlank()) {
                throw new IllegalArgumentException("Task ID cannot be blank.");
            }
            if (t.duration() < 0) {
                throw new IllegalArgumentException("Negative duration: " + t.id());
            }
            if (pos.put(t.id(), pos.size()) != null) {
                throw new IllegalArgumentException("Duplicate ID: " + t.id());
            }
        }
        int[][] pre = new int[tasks.size()][];
        for (int i = 0; i < pre.length; i++) {
            List<String> d = tasks.get(i).deps();
            LinkedHashSet<Integer> unique = new LinkedHashSet<>();
            if (d != null) {
                for (String depId : d) {
                    if (depId == null || depId.isBlank()) continue;
                    Integer j = pos.get(depId.trim());
                    if (j == null) {
                        throw new IllegalArgumentException("Unknown prerequisite: " + depId);
                    }
                    unique.add(j);
                }
            }
            pre[i] = unique.stream().mapToInt(Integer::intValue).toArray();
        }
        return pre;
    }

    /** Optimized: Kahn's topological sort + longest-path DP, O(V + E). */
    public static Result kahn(List<Task> tasks) {
        int[][] pre = index(tasks);
        int n = pre.length;
        List<List<Integer>> next = new ArrayList<>(n);
        for (int i = 0; i < n; i++) next.add(new ArrayList<>());
        int[] indegree = new int[n], best = new int[n];
        for (int v = 0; v < n; v++) {
            best[v] = -1;
            indegree[v] = pre[v].length;
            for (int u : pre[v]) next.get(u).add(v);
        }

        Result r = new Result();
        r.start = new long[n];
        r.finish = new long[n];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int v = 0; v < n; v++) {
            if (indegree[v] == 0) queue.add(v);
        }

        int done = 0, last = -1;
        while (!queue.isEmpty()) {
            int u = queue.poll();
            done++;
            r.taskChecks++;
            r.order.add(tasks.get(u).id());
            r.finish[u] = r.start[u] + tasks.get(u).duration();
            if (last < 0 || r.finish[u] > r.finish[last]) last = u;
            for (int v : next.get(u)) {
                r.edgesExamined++;
                if (best[v] < 0 || r.finish[u] > r.start[v]) {
                    r.start[v] = r.finish[u];
                    best[v] = u;
                }
                if (--indegree[v] == 0) queue.add(v);
            }
        }

        r.valid = done == n;
        if (!r.valid) {
            int startV = 0;
            while (startV < n && indegree[startV] == 0) startV++;
            if (startV < n) {
                int v = startV;
                List<Integer> path = new ArrayList<>();
                Map<Integer, Integer> seen = new HashMap<>();
                while (!seen.containsKey(v)) {
                    seen.put(v, path.size());
                    path.add(v);
                    int nextV = -1;
                    for (int u : pre[v]) {
                        if (indegree[u] > 0) {
                            nextV = u;
                            break;
                        }
                    }
                    if (nextV < 0) break;
                    v = nextV;
                }
                Integer cycleStart = seen.get(v);
                if (cycleStart != null) {
                    for (int i = cycleStart; i < path.size(); i++) {
                        r.cycle.add(tasks.get(path.get(i)).id());
                    }
                }
            }
            r.order.clear();
            return r;
        }

        if (last >= 0) r.duration = r.finish[last];
        for (int v = last; v >= 0; v = best[v]) r.criticalPath.add(tasks.get(v).id());
        Collections.reverse(r.criticalPath);
        return r;
    }

    /** Naive: rescan all tasks until nothing changes. Returns null if it exceeds the time limit. */
    public static Result naive(List<Task> tasks, long limitMs) {
        int[][] pre = index(tasks);
        int n = pre.length, done = 0;
        Result r = new Result();
        r.start = new long[n];
        r.finish = new long[n];
        boolean[] finished = new boolean[n];
        long deadline = System.nanoTime() + Math.max(0L, limitMs) * 1_000_000L;
        boolean progress = true;
        while (done < n && progress) {
            if (System.nanoTime() > deadline) return null;
            progress = false;
            for (int v = 0; v < n; v++) {
                if (finished[v]) continue;
                r.taskChecks++;
                boolean ready = true;
                long start = 0;
                for (int u : pre[v]) {
                    r.edgesExamined++;
                    if (!finished[u]) {
                        ready = false;
                        break;
                    }
                    start = Math.max(start, r.finish[u]);
                }
                if (!ready) continue;
                finished[v] = true;
                progress = true;
                done++;
                r.order.add(tasks.get(v).id());
                r.start[v] = start;
                r.finish[v] = start + tasks.get(v).duration();
                r.duration = Math.max(r.duration, r.finish[v]);
            }
        }
        r.valid = done == n;
        return r;
    }

    /** Supports both id,name,duration,dep1;dep2 and legacy id,duration,deps. */
    public static List<Task> parse(String text) {
        if (text == null) throw new IllegalArgumentException("Add at least one task.");
        List<Task> out = new ArrayList<>();
        for (String line : text.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String[] p = trimmed.split(",", -1);
            if (p.length < 2 || p.length > 4 || p[0].isBlank()) {
                throw new IllegalArgumentException("Use id,name,duration,dep1;dep2 — got: " + line);
            }
            String id = p[0].trim();
            String name;
            long duration;
            List<String> deps = new ArrayList<>();

            if (p.length == 2) {
                name = id;
                duration = parseDuration(p[1], line);
            } else if (isLong(p[1].trim())) {
                // Legacy format: id,duration,dep1 dep2
                name = id;
                duration = parseDuration(p[1], line);
                if (p.length == 3) addDeps(deps, p[2]);
            } else {
                // Upgraded format: id,name,duration,dep1;dep2
                if (p.length < 3) {
                    throw new IllegalArgumentException("Use id,name,duration,dep1;dep2 — got: " + line);
                }
                name = p[1].trim().isEmpty() ? id : p[1].trim();
                duration = parseDuration(p[2], line);
                if (p.length == 4) addDeps(deps, p[3]);
            }
            out.add(new Task(id, name, duration, deps));
        }
        if (out.isEmpty()) throw new IllegalArgumentException("Add at least one task.");
        return out;
    }

    private static void addDeps(List<String> deps, String raw) {
        for (String token : raw.split("[;\\s]+")) {
            if (!token.isBlank()) deps.add(token.trim());
        }
    }

    private static boolean isLong(String s) {
        try {
            Long.parseLong(s);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static long parseDuration(String raw, String line) {
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Duration must be a whole number: " + line);
        }
    }
}