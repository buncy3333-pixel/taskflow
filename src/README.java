# TaskFlow

## Problem
Plan a software release: order tasks by their prerequisites, find the earliest start and finish times, the critical path and the shortest project duration, and report circular dependencies.

## Run (JDK 17+)
    javac -encoding UTF-8 -d out src/*.java
    java -cp out SchedulerTest
    java -cp out Server        # http://localhost:8080
    java -cp out Benchmark     # writes results.csv and chart.svg

## API
`POST /api/schedule` with a text body, one task per line: `id,name,days,dep1;dep2`.
Returns JSON. Names cannot contain commas.

## Algorithm
Kahn's topological sort processes a task once all its prerequisites are done. During it, DP computes
`ES(v) = max EF(u)` over prerequisites and `EF(v) = ES(v) + duration(v)`.
The critical path follows, from the last task to finish, the prerequisite that set each start time.
If fewer than V tasks are processed there is a cycle.

| | Naive rescanning | Kahn + DP |
|---|---|---|
| Time | O(V × (V + E)) | O(V + E) |
| Space | O(V + E) | O(V + E) |

## Trade-offs
- Kahn needs extra memory for successor lists and indegrees.
- Unlimited parallel workers are assumed; no resources, retries or holidays.
- If several critical paths tie, only one is shown.
- Plain Java HTTP server: no dependencies, but fewer features than a framework.

## Benchmark results
Paste results.csv here, add chart.svg, and state your machine and Java version.
Naive runs over 60 s are recorded as TIMEOUT.

## Screenshot
Add a screenshot of the running app.
