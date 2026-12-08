# Reproducing Graphectory with the trajectory DSLs

This demo applies the behavioral DSL and the visualization compiler to the
process-centric analysis of *Process-Centric Analysis of Agentic Software
Systems* (Liu et al., OOPSLA 2026), the paper behind Graphectory. It is a
reproduction of the **analyses**, not of the paper's dataset, setup or numbers:
every artifact below runs on the 12 trajectories in `workbench/corpus.xmi`.

Nothing Graphectory-specific was added to the DSL engine. The phase table lives
in a YAML mapping, the classifications are ordinary transformation rules, and
the views are ordinary `.viz` declarations. Section 7 lists what the current
DSLs cannot express and why.

## Run it

```bash
npm run graphectory   # five transformations and eleven views, about a minute
npm run demo          # then open http://127.0.0.1:8765/
```

`npm run graphectory` writes the behavioral models to `workbench/models/` and the
compiled views to `output/graphectory/` (ignored by Git, because a VIR records
absolute paths and source fingerprints). In the workbench, pick `phases.xmi`,
`detectors.xmi` or `failures.xmi` under **Models**, then a declaration under
**Visualizations**. The timeline wants a run selected in the **Trajectory**
picker; selecting several runs renders one timeline per run.

## Corpus at a glance

| | SWE-agent | OpenHands |
|---|---|---|
| Runs | 6 | 6 |
| Models | `swe-agent-llama-8b` (2), `swe-agent-llama-70b` (4) | `Qwen3-Coder-480B-A35B-Instruct` (6) |
| Actions | 100 | 340 |
| Resolved | 3 of 6 | 5 of 6 |
| Exit codes | none recorded | parsed from the `execute_bash` footer |

Six tasks, one run per agent per task, 440 actions in total, 27 distinct tools.

## Artifacts

| File | Kind | What it expresses |
|---|---|---|
| `workbench/files/phases.yaml` | mapping | tool → phase (Localize / Patch / Verify / General), plus the `Unclassified` default |
| `workbench/files/tool-phases.behavior` | transformation | unified actions → phase from the tool name |
| `workbench/files/command-phases.behavior` | transformation | refines `Unclassified` actions from the command text |
| `workbench/files/phases.behavior` | transformation | claims what is left for the General phase |
| `workbench/files/detectors.behavior` | transformation | sequence-based inefficiencies and failure events |
| `workbench/files/failures.behavior` | transformation | observation-text inefficiencies |
| `workbench/visualizations/phase-distribution.viz` | stacked bars | phase counts per agent scaffold |
| `workbench/visualizations/phase-by-model.viz` | stacked bars | phase counts per driving model |
| `workbench/visualizations/phase-by-outcome.viz` | stacked bars | phase counts per repair status |
| `workbench/visualizations/phase-effort.viz` | bars, `mean()` | steps per phase per trajectory |
| `workbench/visualizations/phase-share.viz` | bars, `share()` | phase mix inside a scaffold |
| `workbench/visualizations/phase-flow.viz` | transitions | temporal phase graph with edge probabilities |
| `workbench/visualizations/tool-flow.viz` | transitions | temporal graph over distinct actions |
| `workbench/visualizations/phase-timeline.viz` | sequence + 5 overlays | one run, labelled by command, coloured by exit code |
| `workbench/visualizations/inefficiencies.viz` | stacked bars | detector counts per agent scaffold |
| `workbench/visualizations/failure-backtracks.viz` | stacked bars | edit versus read after a failed check |
| `workbench/visualizations/failures.viz` | stacked bars | text-detector counts per agent scaffold |

## 1. Representation

| Graphectory element | Demo | Notes |
|---|---|---|
| Nodes = distinct actions | `transitions * by tool` | 27 nodes; node identity is a single step field, so this is the tool, not tool + arguments |
| Repeated actions reuse a node | yes | the graph keys nodes by that field, so loops form |
| Temporal edges, order preserved | yes | `TransitionCompiler` counts adjacent pairs per trajectory |
| Node labels = phases | yes | `kind` of each `BehaviorStep` |
| Action outcomes | yes, partial | `outcome` field = exit code; OpenHands only |
| Structural edges (directory → file → region) | **no** | the model has no hierarchy and the DSL has no path operations |
| Composite shell commands decomposed | **no** | one `execute_bash` call stays one action, even when it chains `cd … && grep … \| head` |

## 2. Action → phase mapping

`phases.yaml` holds the mapping. Its keys are the tool names that this corpus
actually contains, so the file adapts the authors' consensus table to the trace
vocabulary instead of copying it; the comments record the reasoning per tool.
The table is the only external part: the command → phase refinements cannot use
it. A lookup matches a whole key exactly, and a rule's `matches` takes a literal
regular expression, not a value read from a mapping. Those refinements therefore
stay declarative rules in `command-phases.behavior`; no Graphectory logic is
added to the DSL engine.

The paper's important requirement is **context-sensitive** classification:
editing or running commands on a *test* file counts as Localize before the
first patch and as Verify after it, while commands that change application files
count as Patch.
That needs a phase that depends on what happened earlier in the same trajectory.
A transformation rule sees one step and its pattern window, so it cannot ask
"has a patch already happened?" — see section 7. This demo therefore uses only
the fixed rows of the paper's table and reports the contextual rows as a gap.

The classification is a three-stage chain because rules cannot express negation:
`tool-phases` classifies what the tool name decides, `command-phases` promotes
the rest out of the `Unclassified` default using anchored command patterns, and
`phases` claims the remainder for General. The intermediate model makes the peel
visible: 169 actions are unclassified after stage 1, 10 after stage 2.

Result over 440 actions: **Localize 196 (44.5 %), Patch 90 (20.5 %), Verify 111 (25.2 %),
General 43 (9.8 %)**.

## 3. Process-centric metrics

| Metric | Available | How |
|---|---|---|
| Node Count (NC) | per graph; exact NC downstream | `transitions * by …` has 4 phase nodes and 27 tool nodes. Action identity is `(tool, command)`: 325 distinct actions corpus-wide, 348 summed per trajectory, 6–52 per run. The single-field graph cannot key that pair. |
| Temporal Edge Count (TEC) | per graph; exact TEC downstream | 16 distinct phase edges, 87 distinct tool edges, 416 distinct action edges, over 428 adjacent transitions (one per consecutive action pair). |
| Loop Count (LC) | downstream | 92 revisits to an action that already occurred in the same run (73 in resolved runs, 19 in unresolved ones). Phase-level revisits would be 393, but phases repeat trivially, so the action-level number is the faithful one. |
| Average Loop Length (ALL) | downstream | mean distance back to the previous occurrence of the same action: **8.1 actions** (median 3); SWE-agent 2.9, OpenHands 9.0. |
| Structural Edge Count (SEC) | **no** | needs structural edges |
| Structural Breadth (SB) | **no** | needs structural edges |
| Comparison by agent / LLM / repair status | yes | `series := trajectory.agent.family`, `trajectory.agent.modelName`, `trajectory.outcome.resolved` |
| Comparison by problem difficulty | **no** | the unified corpus has no difficulty metadata |

The charts that group by a per-trajectory fact (`phase-by-model`,
`phase-by-outcome`) must be compiled with `scope=all`: the default `shared` scope
keeps only tasks that every series value completed, and no task has three
different models. The runner passes it; in the workbench, set **Scope** to
*all trajectories*.

NC, TEC, LC and ALL are reported here from direct inspection of the corpus and
the phase model; they are not DSL artifacts. The DSL itself has no positional or
per-trajectory aggregation, so none of them is a chart. TEC as a *transitions*
view counts distinct edges, while the raw adjacent-pair total is 428.

## 4. Strategy analysis

`phase-flow.viz` over all 12 runs. Edge probability is relative to the outgoing
edges of the source node.

| From \ To | Localize | Patch | Verify | General | outgoing |
|---|---|---|---|---|---|
| **Localize** | **152 (.78)** | 25 (.13) | 8 (.04) | 11 (.06) | 196 |
| **Patch** | 5 (.06) | 18 (.20) | **56 (.62)** | 11 (.12) | 90 |
| **Verify** | 21 (.19) | 39 (.35) | 39 (.35) | 12 (.11) | 111 |
| **General** | 14 (.45) | 5 (.16) | 7 (.23) | 5 (.16) | 31 |

- **Phase transition frequency.** Localize dominates: 78 % of the moves that
  leave a Localize step stay in Localize, because both agents read many files in a row.
- **Compliance with Localize → Patch → Verify.** Once a step is Patch, 62 % of the moves
  go to Verify — the expected hand-off is the single most likely transition
  out of Patch.
- **Shortcut Localize → Verify.** 4 %: agents less often jump from reading straight to a check.
- **Backtracks.** `Verify → Patch` 35 %, `Verify → Localize` 19 %, `Patch → Localize` 6 %.
  The largest backtrack (`Verify → Patch`) is the ordinary test-fix cycle;
  `Patch → Localize` is comparatively rare.
- **Backtracks after failure.** 8 failed checks are followed directly by an edit
  and 3 by a return to Localize, all in OpenHands, which is the only agent
  whose exit codes are recorded. `unresolvedRetry` finds one case of the same
  failing command re-run with nothing patched in between.
- **Steps per phase** (the paper's time per phase, in actions because these
  traces have no timestamps): SWE-agent Localize 8.5, Patch 4.7, Verify 2.0, General 1.5;
  OpenHands Localize 24.2, Patch 10.3, Verify 16.5, General 5.7.
- **Initial phase.** Including General, runs start with Localize 4, General 4, Patch 3,
  Verify 1. General covers OpenHands runs that open with `think`; the first non-General
  phase is Localize in 8 runs, Patch in 3 and Verify in 1.
- **Terminal phase.** Every run ends with `submit` or `finish`, so the terminal
  node is General by construction. The last non-General phase is Patch in 8 runs,
  Verify in 3 and Localize in 1. Section 7 explains why this cannot be a chart.
- **Frequent shared strategies.** Not reproduced: the DSL has no window or
  n-gram operator, so sequential pattern mining would need one rule per phase
  triple (27 rules) with greedy segmentation. The transition matrix above is the
  1-step version of the same analysis.

## 5. Inefficiency detectors

| Paper pattern | Demo | Hits |
|---|---|---|
| RepeatedView | `repeatedView`: two adjacent views of the same file (a file-level proxy for the paper's structural region) | 16 (14 OpenHands, 2 SWE-agent) |
| Scroll | `scroll`: `scroll_up`, `scroll_down`, `goto` (a command-level proxy for scrolling; line ranges are unavailable) | 11 (all SWE-agent) |
| UnresolvedRetry | `unresolvedRetry`: the same failing Verify command re-run with nothing patched in between. The paper's repeated-failed-*edit* form does not occur in this corpus. | 1 |
| StrNotFound | `stringNotFound`: the editor reports the text did not appear | 0 |
| AmbiguousTarget | `ambiguousTarget`: the editor reports multiple occurrences | 0 |
| OverlyDeepZoom | proxy `invalidRange`: a read asks for a range past the end of the file | 3 |
| ZoomOut | **not expressible** | — |
| EditReversion | **not expressible** | — |
| NoEffectEdit | **not expressible** | — |

`FailedValidation` (20), `BacktrackAfterFailure` (8) and `RetreatAfterFailure` (3)
are additional events the strategy analysis needs; all three are OpenHands-only
because they read exit codes. `ToolError` (35) is a catch-all over observation
text and overlaps the other text detectors: the three `invalidRange` hits are
also `ToolError` hits.

Both "not found" and "multiple occurrences" simply do not occur in this corpus:
the string-replacement failures the paper observed are absent here, so the two
detectors are declared and return zero rather than being dropped.

## 6. Findings: paper claim vs this corpus

Twelve trajectories cannot support statistics, and the two scaffolds are
confounded with length, so these are descriptions, not tests.

| Paper finding | Observed here |
|---|---|
| Successful trajectories are shorter and more focused | **Mixed.** Pooled, unresolved runs are *shorter* (28.2 vs 40.9 actions), because five of six OpenHands runs are long *and* resolved. Within SWE-agent the claim holds: 10.7 resolved vs 22.7 unresolved. |
| Unresolved trajectories contain more loops and redundant actions | **Weak.** Self-loop share is 50 % for both groups; unresolved runs have higher transition entropy (2.78 vs 2.63 bits on average). RepeatedView is 1 for unresolved vs 15 for resolved — the opposite of the claim, again confounded by the long OpenHands runs. |
| OpenHands explores more extensively | **Supported.** 56.7 vs 16.7 actions per run, 24.2 vs 8.5 Localize steps, 14 vs 2 repeated views. |
| More difficult issues need more complex trajectories | **Not testable.** No difficulty metadata in the corpus. |
| Stronger LLMs localize and validate more | **Half.** `llama-70b` spends more steps in Localize than `llama-8b` (9.75 vs 6.0 steps per run, 53 % vs 46 % of actions) and the same in Verify (2.0 steps per run), but a smaller share of its actions are Patch steps (27 % vs 31 %). |
| Successful trajectories terminate in Verify | **Not supported.** Both agents end with `submit`/`finish`; the last meaningful phase is Patch in 5 of 8 resolved runs and Verify in 3. |
| Unresolved trajectories show more repetitive or disordered transitions | **Weak.** Unresolved runs have higher transition entropy (2.78 vs 2.63 bits) and almost no repeated views (1 vs 15), but more Scroll hits (7 vs 4). |
| Inefficiencies also occur in successful trajectories | **Supported and strong.** 15 of 16 repeated views, all 3 post-failure retreats and 7 of 8 post-failure edit-backtracks are in resolved runs; the resolved OpenHands `dvc` run alone has 7 repeated views, 7 failed checks and 1 unresolved retry. |
| More complexity does not imply worse performance | **Supported.** The longest run (70 actions, cherrypy, OpenHands) is resolved; the shortest unresolved run is 19 actions. |

## 7. What the DSL cannot express

Each item is a limit of the current grammar or evaluator, not of the data.

1. **Trajectory-global state → no context-sensitive phases.** A rule matches a
   step window; nothing can ask "has a patch already happened" or "how many
   actions have I seen". The test-file part of the paper's rule can be
   approximated with `matches` on the command or target path, but the before/after
   condition cannot. This is the paper's central mapping requirement and the
   largest gap in this reproduction.
2. **`FieldPath` cannot traverse to-many references.** `action.arguments` is a
   list of `Argument{name,value}`, so `old_str`/`new_str` and `view_range` are
   unreachable. That blocks NoEffectEdit, real Scroll/ZoomOut detection on
   overlapping line ranges, and proper OverlyDeepZoom.
3. **No string operations.** No concatenation, prefix test or path split, so no
   composite node keys (tool + arguments), no directory hierarchy, and therefore
   no structural edges, SEC or SB.
4. **No negation and no rule priority.** All rules that match a step emit a step,
   so every action must be claimed by exactly one rule; the three-stage phase
   chain exists only because of this. Likewise the `RepeatedView` rule counts
   every adjacent pair, so a run of *k* identical views produces *k−1* detectors.
5. **Emitted steps do not inherit origin fields.** A rule with `rule` set must
   re-assign every field its views read; that is why `tool`, `command`, `file`
   and `outcome` are repeated in each rule.
6. **No positional metrics.** Initial and terminal phase, per-trajectory loop
   counts and average loop length are not chartable; the compiled timeline VIR
   does contain the ordered nodes, so a consumer can compute them downstream.
7. **`transitions` takes no `series`.** The phase graph cannot be split by agent,
   model or repair status; only the aggregate graph is available.
8. **Node identity is one field.** `by tool` loses the arguments Graphectory
   keeps; `by command` keeps them but produces unreadable labels for multi-line
   `edit` payloads and `cd … && …` chains.
9. **No command decomposition.** A compound shell command is one node.
10. **No timestamps** in either source, so "time per phase" is "steps per phase".
11. **No difficulty metadata**, so the difficulty comparison cannot run.
12. **Mappings cannot drive patterns.** A YAML lookup is an exact-key table, and
    `matches` only accepts a literal regex, so command-pattern phases cannot live
    in the external mapping. They are ordinary rules in `command-phases.behavior`.

## 8. Caveats

- Phase labels are heuristic: `python <script>.py` is Verify here, `python -c`
  is General, and `dvc add`/`dvc run` count as Patch because they write stage
  files. A different table in `phases.yaml` changes the numbers without touching
  the DSL.
- The SWE-agent corpus reports no exit codes, so every failure-based metric is
  OpenHands-only by construction, not by behaviour.
- The tool name `open.gitignore` is a parsing artefact of the upstream raw →
  unified step; it is mapped explicitly in `phases.yaml` so that the artefact is
  visible rather than silently misclassified.
- `workbench/models/*.xmi` are generated. Regenerate them with
  `npm run graphectory` after changing any rule or the corpus.
