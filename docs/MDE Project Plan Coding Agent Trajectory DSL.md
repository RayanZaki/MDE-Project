# MDE Project Plan: Coding Agent Trajectory DSL

Oct 21, 2026 · @Rayan

## Summary and architecture

The project turns raw logs from two coding agents into a canonical trajectory model, derives a behavioral model, and runs one analysis DSL over it to produce a comparison table.

&#91;embedded content: pipeline · 5 stages, 1 DSL\]

The analysis DSL is the centerpiece. It declares metrics (for example validation ratio), detectors (for example a repeated failure loop) and comparisons, and it never refers to a log format, only to the canonical model. Every result keeps links back to the raw events that support it. Human-agent interaction is out of scope, and the comparison output is a table.

## Scope

All four course tasks stay, but the DSL is now an analysis language and the proposal's pipeline (T2M, then M2M, then M2T) carries them.

| Course task | Where it lands |
| --- | --- |
| 1. Reverse engineer the traces into a model | Phase 1 (raw-trace metamodel) and Phase 2 (canonical metamodel) |
| 2. Design a DSL for trajectory analysis | Phase 4 (Xtext grammar plus evaluator) |
| 3. Transform the trace model to the DSL models | Phase 2 (T2M) and Phase 3 (M2M) |
| 4. Visual comparison of the models of 2 agents | Phase 5 (generated comparison table) |

**Solo MVP size**

- 2 agents with different trace formats, 5 to 10 shared tasks, successful and failed runs.
- About 5 metrics (validation ratio, context before edit, time to first edit, repetition rate, recovery rate).
- 3 detectors: premature editing, repeated failure loop, insufficient validation.
- Evidence links from every result back to raw events.
- A hand-checked sample of about 2 traces for the transformation accuracy.

**Out of scope**

- Human-agent interaction steps.
- Graphical views (Sirius). The comparison is a table.
- Aggregate comparison over many tasks, intervention generation, hidden chain-of-thought.
- A large dataset of 50 to 100 tasks.

**Cut order when behind (first to go at the top)**

1. Detectors beyond 2.
2. Metrics beyond 3.
3. Aggregate view across tasks (keep one task, two agents).
4. Inferred-phase confidence values (keep observed or inferred as a flag only).

## Phases

Seven phases, done in order. Each ends with something you can show, and the metamodels are frozen before the DSL work starts so the grammar does not keep moving.

| Phase | Goal | Done when |
| --- | --- | --- |
| 0. Setup and corpus | Working Eclipse toolchain, 2 agents run on the same tasks, raw traces saved | Hello-world Xtext and ETL or ATL run, traces in the repo |
| 1. Raw-trace metamodel | Reverse engineer each log format into an Ecore model | Both raw traces load as models |
| 2. Canonical model and T2M | Canonical trajectory metamodel plus a transformation from each raw-trace model, with provenance and observed or inferred flags | Both agents' traces become canonical models, every step links to a raw event |
| 3. Behavioral model (M2M) | Derive phases, repeated loops, backtracking and recovery episodes | Behavioral model generated for every canonical model; **metamodels frozen** |
| 4. Analysis DSL and evaluator | Xtext grammar for metrics, detectors and compare, plus an evaluator that returns values and evidence | The example analysis from the proposal runs on both agents |
| 5. Comparison report (M2T) | Generate a table comparing 2 agents on the same task, with links to evidence | Table generated from the DSL file with one command; **feature freeze** |
| 6. Evaluation and delivery | Check transformation accuracy on the hand-annotated sample, write the report and slides | Report, slides and demo rehearsed |

## Checklists

### Phase 0: setup and corpus

- [x] Trace collection exists: `trajectory_sampling` already holds OpenHands and SWE-agent trajectories on the same tasks, with resolved and failed runs.
- [x] Fix `.gitignore`: `.venv/`, `data/cache/`, `.DS_Store`, and the Eclipse entries (`.metadata/`, `bin/`, `target/`, `src-gen/`, `xtend-gen/`). Untrack anything already committed with `git rm -r --cached`.
- [x] Commit `data/samples_tiny`. Commit `data/samples` only if it is small, otherwise ignore it and document how to regenerate it.
- [x] Add a top-level `eclipse/` folder as the Eclipse workspace, and move the course page and the plan into `docs/`.
- [x] Write a README: how to create the Python environment, run the sampling script, and open the Eclipse workspace.
- [x] Install Eclipse Modeling Tools plus Xtext, OCL, ATL or Epsilon, and Acceleo or EGL. Note the versions.
- [x] Run a hello-world Xtext project in the runtime Eclipse, and one tiny transformation.
- [x] Choose the working set: a few tasks where both agents ran, ideally with one task where both resolved and one where they differ in outcome.
- [x] Write a one-page scope note: research question, metrics, detectors, non-goals.

### Phase 1: raw-trace metamodel

- [x] Open one OpenHands trajectory and one SWE-agent trajectory for the same task. For each, list message types, nesting, ids, timestamps, and how a tool call links to its result.
- [x] Record where each format keeps the patch or file edits, test output, and the final status.
- [x] Write one Ecore metamodel per format, close to the log structure. Try a JSON discoverer to bootstrap it, otherwise draw it by hand.
- [x] Load every trace in the working set as a model and fix whatever does not fit.
- [x] Write the report section on how the metamodels were derived.

### Phase 2: canonical model and T2M

- [x] Define the canonical metamodel: Trajectory, Task, Agent, Step subtypes (reasoning, context retrieval, search, edit, test, environment, termination), Artifact, TestRun, and a `sourceEvent` link on every step.
- [x] Add an observed or inferred or missing flag on derived attributes such as step kind and test result.
- [x] Write the mapping table from raw tool calls to canonical steps (for example a file read becomes a context retrieval, a test command becomes a test step).
- [ ] Implement T2M for both formats. Use ETL or Java if ATL struggles with the logic.
- [ ] Report warnings for events that cannot be classified.

### Phase 3: behavioral model (M2M)

- [ ] Define the behavioral metamodel: phases (exploration, implementation, verification, recovery), transitions, loops, recovery episodes.
- [ ] Write the canonical-to-behavioral transformation.
- [ ] Check the output on one trajectory by hand.
- [ ] Freeze both metamodels.

### Phase 4: analysis DSL and evaluator

- [ ] Write the DSL's own Ecore metamodel: Metric, Detector, Pattern, Compare, Severity.
- [ ] Write the Xtext grammar, with scoping so names refer to canonical step types.
- [ ] Add validation rules (unknown step type, empty pattern, metric without scope).
- [ ] Implement the evaluator: metric formulas first, then sequence patterns such as edit, failed test, edit, failed test.
- [ ] Make every result carry its evidence (the steps and raw events behind it).
- [ ] Write the example analysis file and run it on both agents.

### Phase 5: comparison report (M2T)

- [ ] Write the template that turns analysis results for two agents into a comparison table (Markdown or HTML).
- [ ] Include detector hits and links from each cell to its evidence.
- [ ] Run the whole pipeline from raw traces to table with one command, on a clean checkout.
- [ ] Feature freeze. Only bug fixes after this.

### Phase 6: evaluation and delivery

- [ ] Hand-annotate about 2 traces and compare step kinds, test results and edits with the generated model.
- [ ] Record coverage numbers: events parsed, events classified, steps with a source link.
- [ ] Note how much work it took to add a metric, to show extensibility.
- [ ] Finish the report (introduction, one section per phase, results, limitations, future work).
- [ ] Prepare slides and a demo, rehearse once, record a backup video.
- [ ] Clean the repo: README with setup steps, no stray generated files.

## Risks, fallbacks and the report

The biggest solo risk is the evaluator, because it is real code and not modeling. Build it for metrics first and add pattern matching only once the metrics run.

| Risk | Fallback |
| --- | --- |
| Two log formats are too messy to normalize well | Support fewer event kinds, and report the unclassified events as a limitation |
| Sequence patterns are slow to implement | Keep metrics and 2 simple detectors, drop general pattern syntax |
| Phase inference is unreliable | Use simple rules (reads before the first edit are exploration) and flag every phase as inferred |
| Agents behave too similarly to compare | Add a failed run, or a harder task, before comparing |
| ATL cannot express the classification logic | Use ETL or a Java transformation for T2M |
| Workspace lost or corrupted | Push to Git at the end of each work session |

**Report, written as you go**

- Phase 1: how the raw-trace metamodels were derived.
- Phase 2: canonical metamodel, mapping table, provenance and observed or inferred flags.
- Phase 3: behavioral model and phase rules.
- Phase 4: DSL design, grammar excerpts, evaluator.
- Phase 5: the comparison table and what it shows.
- Phase 6: evaluation, limitations, future work.
