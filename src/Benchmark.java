import java.io.IOException;
import java.lang.management.*;
import java.nio.file.*;
import java.util.*;

public class Benchmark {
    static final int RUNS = 5;
    static final long LIMIT_MS = 60_000;

    static List<Scheduler.Task> generate(int v, int e, boolean cyclic) {
        Random rnd = new Random(42);
        List<Set<String>> deps = new ArrayList<>(v);
        for (int i = 0; i < v; i++) deps.add(new LinkedHashSet<>());
        int edges = 0;
        for (int i = 1; i < v / 10; i++, edges++) deps.get(i).add("T" + (i - 1));
        while (edges < e) {
            int to = 1 + rnd.nextInt(Math.max(1, v * 9 / 10));
            if (deps.get(to).add("T" + rnd.nextInt(to))) edges++;
        }
        if (cyclic && v > 10) deps.get(0).add("T" + (v / 10 - 1));
        List<Scheduler.Task> tasks = new ArrayList<>(v);
        for (int i = 0; i < v; i++) {
            tasks.add(new Scheduler.Task("T" + i, "task", 1 + rnd.nextInt(20), new ArrayList<>(deps.get(i))));
        }
        Collections.shuffle(tasks, rnd);
        return tasks;
    }

    static void resetPeak() {
        System.gc();
        ManagementFactory.getMemoryPoolMXBeans().forEach(MemoryPoolMXBean::resetPeakUsage);
    }

    static double peakMb() {
        return ManagementFactory.getMemoryPoolMXBeans().stream()
                .filter(p -> p.getType() == MemoryType.HEAP)
                .mapToLong(p -> p.getPeakUsage().getUsed()).sum() / 1_048_576.0;
    }

    public static void main(String[] args) throws IOException {
        boolean quick = Arrays.asList(args).contains("--quick");
        int[][] sizes = quick
                ? new int[][]{{100, 300}, {500, 1500}, {1000, 3000}}
                : new int[][]{{1000, 3000}, {5000, 15000}, {10000, 50000}, {50000, 200000}, {100000, 500000}};

        StringBuilder csv = new StringBuilder("tasks,edges,method,avg_ms,task_checks,edges_examined,peak_mb,duration,same_result\n");
        double[][] ms = new double[2][sizes.length];

        for (int s = 0; s < sizes.length; s++) {
            var tasks = generate(sizes[s][0], sizes[s][1], false);
            var expected = Scheduler.kahn(tasks);

            for (int m = 0; m < 2; m++) {
                long totalNs = 0;
                double peak = 0;
                Scheduler.Result r = null;
                int completedRuns = 0;

                for (int i = 0; i < RUNS; i++) {
                    resetPeak();
                    long t = System.nanoTime();
                    r = (m == 0) ? Scheduler.naive(tasks, LIMIT_MS) : Scheduler.kahn(tasks);
                    long elapsed = System.nanoTime() - t;
                    if (r == null) break;
                    totalNs += elapsed;
                    completedRuns++;
                    peak = Math.max(peak, peakMb());
                }

                String method = (m == 0) ? "naive" : "kahn";
                String row;
                if (r == null || completedRuns == 0) {
                    ms[m][s] = -1;
                    row = sizes[s][0] + "," + sizes[s][1] + "," + method + ",TIMEOUT,,,,,";
                } else {
                    ms[m][s] = (totalNs / 1e6) / completedRuns;
                    boolean same = expected.valid && r.valid && Arrays.equals(r.finish, expected.finish);
                    row = String.format(Locale.ROOT, "%d,%d,%s,%.2f,%d,%d,%.1f,%d,%b",
                            sizes[s][0], sizes[s][1], method, ms[m][s],
                            r.taskChecks, r.edgesExamined, peak, r.duration, same);
                }
                System.out.println(row);
                csv.append(row).append('\n');
            }

            var cyc = generate(sizes[s][0], sizes[s][1], true);
            var kahnCyc = Scheduler.kahn(cyc);
            var naiveCyc = Scheduler.naive(cyc, LIMIT_MS);
            System.out.println("cycle detected: kahn=" + !kahnCyc.valid
                    + " naive=" + (naiveCyc == null ? "TIMEOUT" : String.valueOf(!naiveCyc.valid)));

            if (s == sizes.length - 1) {
                System.out.println("Critical path: " + String.join(" > ", expected.criticalPath));
            }
        }

        Files.writeString(Path.of("results.csv"), csv);
        Files.writeString(Path.of("chart.svg"), chart(sizes, ms));
    }

    static String chart(int[][] sizes, double[][] ms) {
        int width = 760, height = 420;
        StringBuilder s = new StringBuilder();
        s.append("<svg xmlns='http://www.w3.org/2000/svg' width='").append(width)
                .append("' height='").append(height)
                .append("' font-family='system-ui,sans-serif' font-size='12'>")
                .append("<rect width='").append(width).append("' height='").append(height).append("' fill='#ffffff'/>")
                .append("<text x='24' y='28' font-weight='700' fill='#0f172a'>Average Time (log10 ms): Crimson = Naive, Blue = Kahn + DP</text>")
                .append("<line x1='60' y1='350' x2='720' y2='350' stroke='#94a3b8'/>")
                .append("<line x1='60' y1='60' x2='60' y2='350' stroke='#94a3b8'/>");

        int step = (sizes.length > 1) ? 620 / (sizes.length - 1) : 0;
        for (int x = 0; x < sizes.length; x++) {
            int px = 70 + x * step;
            s.append("<text x='").append(px - 28).append("' y='375' fill='#334155'>")
                    .append(sizes[x][0]).append("/").append(sizes[x][1]).append("</text>");
        }

        String[] colors = {"#dc2626", "#2563eb"};
        for (int m = 0; m < 2; m++) {
            StringBuilder line = new StringBuilder();
            StringBuilder dots = new StringBuilder();
            for (int x = 0; x < sizes.length; x++) {
                if (ms[m][x] < 0) continue;
                int px = 70 + x * step;
                double logVal = Math.log10(Math.max(ms[m][x], 0.01));
                int py = (int) Math.max(70, Math.min(340, 310 - logVal * 55));
                if (line.length() > 0) line.append(' ');
                line.append(px).append(',').append(py);
                dots.append(String.format(Locale.ROOT,
                        "<circle cx='%d' cy='%d' r='5' fill='%s'/><text x='%d' y='%d' fill='%s'>%.2f ms</text>",
                        px, py, colors[m], px + 7, py - 6, colors[m], ms[m][x]));
            }
            if (line.length() > 0) {
                s.append("<polyline fill='none' stroke='").append(colors[m])
                        .append("' stroke-width='2.5' points='").append(line).append("'/>");
            }
            s.append(dots);
        }
        return s.append("</svg>").toString();
    }
}