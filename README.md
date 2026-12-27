# TaskFlow

A dependency-aware project scheduling engine powered by Kahn's Topological Sort and Critical-Path Dynamic Programming for software release planning and CI/CD dependency scheduling.

## Algorithm & Complexity
- Naive: Repeated scanning — O(V * (V + E))
- Optimized: Kahn's Topological Sort + Critical-Path DP — O(V + E)
- Cycle detection: Reports circular dependencies when fewer than V tasks are scheduled.

## Benchmark Results (5-run averages, same_result = true)
- 1,000 tasks / 3,000 edges: Naive 3.86 ms vs Kahn+DP 2.71 ms
- 5,000 tasks / 15,000 edges: Naive 15.70 ms vs Kahn+DP 4.97 ms
- 10,000 tasks / 50,000 edges: Naive 39.91 ms vs Kahn+DP 13.45 ms
- 50,000 tasks / 200,000 edges: Naive 1,464.35 ms vs Kahn+DP 115.43 ms
- 100,000 tasks / 500,000 edges: Naive 6,542.11 ms vs Kahn+DP 315.43 ms (20.7x faster)

Chart: `./chart.svg` | Raw data: `./results.csv`

## Setup & Usage
```bash
git clone https://github.com/buncy3333-pixel/taskflow.git
cd taskflow
```
Run the code in `src/` and open `web/` for the UI.

Team 17 — SNIST Y24 Phase 2 (Being Zero)
