# Behavioral model and model-building DSL: first design

> Historical draft: this design refers to `ActionKind` and `TestRun` in the unified model. Those
> elements were removed on the structural-model branch. The behavioral DSL and its classification
> semantics must be redesigned; this document does not specify the current unified metamodel.

Status: design and draft metamodel only. The syntax below is proposed; no parser or evaluator exists yet.
This document makes MVP choices so the first implementation can be checked on the shared fixtures.

## Purpose

A user supplies rules once. The evaluator applies them separately to each unified `Trajectory`, producing
one `BehaviorModel` per trajectory. A separate comparison DSL will compare either two behavioral models or two
unified models; it is not specified or implemented here. Neither DSL parses raw logs.

## Proposed rule file

```text
rules CodingWorkflow {
  phase exploration matches READ, SEARCH, NAVIGATE
  phase implementation matches EDIT, CREATE
  phase verification matches TEST

  episode recovery matches TEST[FAILED] -> EDIT -> TEST[PASSED]
}
```

Names are unique within their category. Each phase has at least one unified `ActionKind`; the same kind may not
occur in two phase rules. Each episode has at least two action predicates, optionally restricted by test status.
A status restriction is valid only on `TEST` and uses a `TestStatus` literal. Unknown kinds, statuses, duplicate
phase kinds and duplicate rule names are validation errors; invalid rules do not produce a model. These are design
choices for the MVP, not claims about implemented validation.

## Execution semantics

1. Take only `Action` steps from one trajectory, ordered by `Step.index`. Messages and observations do not interrupt
   the action sequence. The input trajectory and its test runs must be valid and loaded.
2. Assign each action to its one matching phase rule, if any. Consecutive assigned actions of the same rule form one
   maximal `Phase`. Any action that matches no phase rule is recorded in `unmatchedActions` and breaks a phase.
3. Generate a `Transition` for two consecutive phases **only if** no unmatched action lies between them. Thus
   transitions do not imply adjacency across unclassified behavior. A transition's evidence is the last action of
   its source phase and the first action of its target phase.
4. Match each episode against contiguous actions in the full action sequence, including unmatched actions. Produce
   one episode per match, including overlapping matches. An action predicate without a status checks only the kind.
   `TEST[status]` checks the `TestRun` associated with that action. No associated test run, or status `UNKNOWN`, does
   not match `PASSED` or `FAILED`. A `TEST[UNKNOWN]` predicate matches an explicitly unknown status or a missing
   associated test run; neither is treated as success or failure. If multiple test runs reference one action, reject
   the trajectory as invalid rather than choosing arbitrarily.
5. Phase and episode lists are ordered by the first action index, with rule declaration order breaking episode ties;
   transition order follows the phase list. A trajectory with no actions yields an empty behavioral model.

All phases, transitions and episodes are **inferred** by rule application. Their action references provide evidence:
follow `Action.source` to the raw file and item. A status predicate is supported by the associated `TestRun` and its
`Action.observation`, including `statusProvenance`; it is not necessarily an observed result. Rule names and the rule
set name identify the definitions applied. Persist the rule file alongside generated output; names alone do not
identify a particular version of a rule file.

## Worked example

For actions `READ, SEARCH, EDIT, TEST[FAILED], EDIT, TEST[PASSED]`, the sample rules yield five phases:
`exploration(READ, SEARCH)`, `implementation(EDIT)`, `verification(TEST)`, `implementation(EDIT)`,
`verification(TEST)`. They have four transitions and one recovery episode supported by the last three actions.
For `READ, RUN, EDIT`, the unmatched `RUN` is retained and there is no exploration-to-implementation transition.
These examples are specifications, not results claimed from the real fixtures.

## Draft behavioral metamodel

`eclipse/model/behavior.ecore` defines `BehaviorModel`, `Phase`, `Transition` and `Episode`. Cross-references target
the existing unified trajectory and actions, so evidence is not copied or lost. The evaluator must enforce the
semantics above, including action ownership, ordering, same-model transitions, nonempty evidence, and rule validity;
the draft metamodel alone does not enforce them. Serialize the behavioral model with a resolvable URI to the unified
model; test a save-and-reload round trip in Eclipse before depending on those references.

## First implementation and validation

1. Review the metamodel in Eclipse; build the Xtext grammar and rule validation for the proposed subset.
2. Implement the evaluator in Xtend and serialize a separate behavioral model for each unified trajectory.
3. Test the worked examples, unknown status, overlapping episodes, unmatched actions, invalid rules, empty input,
   duplicate test runs, and evidence resolution after XMI reload.
4. Run the same rule file on both `ShawHahnLab__igseq-57` fixtures and hand-check phase boundaries and evidence.
   The SWE-agent reproduction command is currently classified `RUN`, not `TEST`; do not invent a test match for it.
5. Only then design the comparison DSL over the unified and behavioral metamodels.
