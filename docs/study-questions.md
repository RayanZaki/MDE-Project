# Questions the trajectory DSLs can answer

The behavioral DSL labels recorded actions and turns explicit sequences into events such as
`RepairAttempt`. The visualization DSL displays or aggregates those events and links back to
the recorded steps. The study examples use the bundled corpus of 12 trajectories on six shared
tasks.

## Run the examples

Open each rule under **Rules** in the workbench Explorer and select **Run transformation**
in the listed order. Run the first two for the repair analyses. Run the remaining rules for the
corresponding views. Each produces an XMI file with the same stem as the rule file.

1. [study-activities.behavior](../examples/behavior/study-activities.behavior) reads the unified corpus.
2. [study-repairs.behavior](../examples/behavior/study-repairs.behavior) reads `study-activities.xmi`.
3. [study-failed-tests.behavior](../examples/behavior/study-failed-tests.behavior) reads `study-activities.xmi`.
4. [study-retries.behavior](../examples/behavior/study-retries.behavior) reads `study-repairs.xmi`.
5. [study-repeat-edits.behavior](../examples/behavior/study-repeat-edits.behavior) reads `study-activities.xmi`.

For a full event timeline, run [study-context.behavior](../examples/behavior/study-context.behavior)
against the unified corpus and open [study-context-timeline.viz](../examples/visualization/study-context-timeline.viz).
It shows named tool actions, message roles, and observation exit-code categories in recorded order.
Click a step to inspect its source message, command, or response.

The `study-*.viz` declarations appear under **Visualizations** after refreshing the workbench.
If a preview reports a missing saved model, run the rule with the same filename stem to create it.
To see several matches and their context, open **study-repair-retries.viz** and choose the
**OpenHands** trajectory for `cherrypy__cherrypy-1578`.

## Direct questions and runnable DSL

- **Which activities occur, in what order, and how are they distributed?** Open the
  [activity timeline](../examples/visualization/study-activity-timeline.viz) or
  [agent distribution](../examples/visualization/study-activity-distribution.viz).
  The [tool map](../examples/behavior/action-labels.json) covers named reads, edits, searches,
  navigation, removals, and submissions. The activity rules recognize test commands from
  command text where the tool name is generic. An `Action` label marks a step that did not
  match a classification rule.
- **Which files were read, in what order, and which were read repeatedly?** Use the
  [file read timeline](../examples/visualization/study-file-order.viz) and
  [read counts by file](../examples/visualization/study-file-visits.viz). A count above one
  means repeated reads in the chosen scope. Choose a single trajectory to distinguish
  repetition within a run from the same file appearing across runs. These views use recorded
  paths on classified `READ` actions.
- **Which activity transitions recur?** Use the
  [activity graph](../examples/visualization/study-activity-flow.viz) for counts, self-loops,
  and reciprocal edges. The evidence links identify the two recorded actions behind each
  occurrence. An edge describes adjacency in the chosen scope.
- **How many repair attempts occurred, and how did their tests turn out?** Use the
  [per-trajectory histogram](../examples/visualization/study-repair-counts.viz) and
  [outcome bars](../examples/visualization/study-repair-outcomes.viz). An attempt is one
  classified `EDIT` immediately followed by a classified `TEST` in the action stream.
  Exit code zero means passed, a recorded nonzero exit means failed, and a missing exit code
  means unknown. Zero eligible matches contribute zero to the repair-count histogram.
- **What follows a failed test?** Open the
  [failed-test graph](../examples/visualization/study-after-failed-tests.viz) and inspect
  edges leaving `FAILED_TEST`. These edges show the next recorded action after a known failure,
  which can be an unclassified `Action`.
- **Do failed attempts lead to another attempt? Do retry patterns repeat?** Open the
  [retry overlays](../examples/visualization/study-repair-retries.viz). A retry pairs a failed
  attempt with the next recognized attempt. Intervening actions remain visible in the
  timeline. Overlapping pairs are possible, so use the repair histogram to count distinct
  attempts.
- **Does a run repeatedly edit the same recorded path?** Use the
  [repeated-edit bars](../examples/visualization/study-repeat-edits.viz). The rule compares
  successive actions in the edit-only projection and emits a match when both paths are known
  and equal. The chart counts pairs.
- **How do agent families or resolved and unresolved runs differ?** Use the
  [agent distribution](../examples/visualization/study-activity-distribution.viz) and the
  [distribution by recorded resolution](../examples/visualization/study-activities-by-resolution.viz).
  Use **Shared tasks** for the agent comparison. Use **All trajectories** for the bundled
  resolution example, where `true` and `false` come from the recorded task outcome. In a
  corpus with missing resolution values, the current series binding requires a defined value
  for each input trajectory. A separate analysis can group by `trajectory.agent.modelName`
  and use a `where trajectory.agent.family == "SWE_AGENT";` filter to inspect the recorded
  SWE-agent configurations. Treat observed differences as descriptive. The corpus does not
  isolate the effects of model, agent configuration, and task.

## Questions that need inspection or more data

- **Task understanding and fault localization.** A timeline can show what the agent read,
  edited, or tested first, and its source links can show the recorded context. Identifying
  a hypothesis, its revision, the relevant file, or a true reproduction requires a semantic
  judgment or a reference label. Establishing reproduction requires linking the failing test
  to the reported bug.
- **Exploration before editing and final validation.** In the activity timeline, count the
  steps before the first classified `EDIT` and inspect `TEST`, `EDIT`, and `SUBMIT`
  in order. The retry overlays identify immediate edit–test pairs. The current DSL has no
  first/last aggregation or universal validation check. Determining whether tests cover
  regressions or whether an edit was reverted requires additional evidence about their
  content and the repository state.
- **Efficiency and resources.** The [raw action counts](../examples/visualization/action-kinds.viz)
  and activity distribution measure observed action counts and shares. They are behavioral
  proxies for effort. Token and elapsed-time charts require numeric resource measurements
  in the input. Determining whether exploration or actions were redundant also needs a
  definition of relevance or an annotation.
- **Failure analysis.** Inspect test failures, their next actions, repeated edits, and
  subsequent attempt outcomes through the graph and overlays. A per-trajectory count
  histogram for a named kind can expose runs with zero matches. A causal trigger, the first
  unproductive choice, or premature termination needs an explicit operational definition
  and suitable trace evidence. An observed association with recorded task resolution can
  motivate follow-up analysis.

## Context labels

[Message labels](../examples/behavior/message-labels.json) come from the recorded role
(`SYSTEM`, `TASK`, or `AGENT`). [Observation labels](../examples/behavior/observation-labels.json)
distinguish zero, nonzero, and unrecorded exit codes. The context timeline keeps observation
exit codes distinct from test outcomes, which the activity classifier assigns only on commands
recognized as tests. Repair rules read the action-only model, where an observation between an
edit and a test does not change the action order.

## The core repair declaration

Save this as `study-repairs.behavior` after running `study-activities.behavior`.

```text
transform from behavioral "study-activities" {
    rule editThenTest {
        match EDIT as edit -> TEST as test;
        emit "RepairAttempt" {
            file := edit.file;
            outcome := test.outcome;
        }
    }
}
```

Use the repair outcome view to compare the observed test outcomes by agent family.

```text
visualize StudyRepairOutcomes from behavioral "study-repairs" {
    bar RepairAttempt;
    x := outcome;
    y := count();
    series := trajectory.agent.family;
}
```
