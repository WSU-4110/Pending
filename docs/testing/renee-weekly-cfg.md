# `PendingTaskPresentation.weekly()` control-flow graph

The method returns `[done, total]` for the device-local week from Monday through Sunday, inclusive. An active task with status `3` is completed and uses its resolution date. Other active tasks are open and use their due date. Null and soft-deleted tasks are skipped, and missing or invalid dates fall outside the range. [Implementation on `main`](https://github.com/WSU-4110/Pending/blob/a2329a4dc6448c2a4181befd36d623303ea2d87a/android/app/src/main/java/com/pending/ui/PendingTaskPresentation.java#L91-L110)

## Graph and counts

```mermaid
flowchart TD
    N1(["1. Entry"])
    N2{"2. Null or empty task list?"}
    N3["3. Return [0, 0]"]
    N4["4. Find Monday and Sunday and set done and total to 0"]
    N5{"5. Another task?"}
    N6{"6. Active task?"}
    N7{"7. Completed task?"}
    N8["8. Use completionDate(task)"]
    N9["9. Use due(task)"]
    N10{"10. Date within the inclusive week?"}
    N11{"11. Increment total, then check resolved"}
    N12["12. Increment done"]
    N13["13. Return [done, total]"]
    N14(["14. Exit"])

    N1 --> N2
    N2 -->|Yes| N3
    N2 -->|No| N4
    N3 --> N14
    N4 --> N5
    N5 -->|Yes, take next task| N6
    N5 -->|No| N13
    N6 -->|Yes| N7
    N6 -->|No, skip| N5
    N7 -->|Yes| N8
    N7 -->|No| N9
    N8 --> N10
    N9 --> N10
    N10 -->|Yes| N11
    N10 -->|No, skip| N5
    N11 -->|Resolved| N12
    N11 -->|Open| N5
    N12 --> N5
    N13 --> N14
```

The graph has **14 nodes and 19 directed edges**. Both returns lead to node 14. Nodes 2 and 10 each group a compound condition into one decision. Node 11 groups `total++` with the subsequent test of `resolved`. Every in-range task increments `total`, and an in-range completed task also increments `done` at node 12.

## Test paths

The JUnit tests set the device time zone to UTC and use Thursday, November 19, 2026, so the inclusive range is November 16–22. An iteration is one visit to node 6, including a task that gets skipped. [`ReneePendingTaskPresentationTest.java` on `main`](https://github.com/WSU-4110/Pending/blob/a2329a4dc6448c2a4181befd36d623303ea2d87a/android/app/src/test/java/com/pending/ui/ReneePendingTaskPresentationTest.java#L270-L335)

| Trace | Iterations | Existing test cases | Input and expected result |
| --- | ---: | --- | --- |
| A | 0 | `weeklyReturnsZeroCountsForNullList`, `weeklyReturnsZeroCountsForEmptyList` | A null or empty list returns `[0, 0]` before loop setup. |
| B | 1 | `weeklyIgnoresEarlierResolutionsEvenWhenDueThisWeek`, `weeklyIgnoresCompletionsWithMissingResolutionDateEvenWhenDueThisWeek` | One completed task due this week has either a November 15 resolution or a missing resolution timestamp. Both cases return `[0, 0]`. |
| C | 2 | `weeklyIncludesMondayAtTheStartOfTheWeek`, `weeklyIncludesSundayAtTheEndOfTheWeek` | A completed task and an open task use the same week boundary, Monday or Sunday. Both cases return `[1, 2]`. |
| D | 2 | `weeklyExcludesTheStartOfNextWeek` | A completed task and an open task both use November 23, so the method returns `[0, 0]`. |
| E | 5 | `weeklyCountsActiveTasksByResolutionOrDueDate` | One in-range completion, one in-range open task, one older open task, one soft-deleted task, and one null item return `[1, 2]`. |

Each number below refers to a node in the graph. Wrapped lines continue the same trace.

```text
A  1 → 2 → 3 → 14
B  1 → 2 → 4 → 5 → 6 → 7 → 8 → 10 → 5 → 13 → 14
C  1 → 2 → 4 → 5 → 6 → 7 → 8 → 10 → 11 → 12 → 5
     → 6 → 7 → 9 → 10 → 11 → 5 → 13 → 14
D  1 → 2 → 4 → 5 → 6 → 7 → 8 → 10 → 5 → 6 → 7 → 9 → 10 → 5 → 13 → 14
E  1 → 2 → 4 → 5 → 6 → 7 → 8 → 10 → 11 → 12 → 5
     → 6 → 7 → 9 → 10 → 11 → 5 → 6 → 7 → 9 → 10 → 5
     → 6 → 5 → 6 → 5 → 13 → 14
```

## Manual node and edge coverage

Walking the traces in order gives the following first visits. Repeated visits count once.

| Trace | Newly covered nodes | Newly covered edges |
| --- | --- | --- |
| A | 1, 2, 3, 14 | 1→2, 2→3, 3→14 |
| B | 4, 5, 6, 7, 8, 10, 13 | 2→4, 4→5, 5→6, 6→7, 7→8, 8→10, 10→5, 5→13, 13→14 |
| C | 9, 11, 12 | 7→9, 9→10, 10→11, 11→12, 11→5, 12→5 |
| D | None | None |
| E | None | 6→5 |

Together the traces cover **14/14 nodes (100%)** and **19/19 edges (100%)** in the simplified graph. The zero-, one-, and two-iteration cases cover 18 edges. The mixed-list case supplies the inactive-task edge `6 → 5`. These are manual coverage totals for the diagram.
