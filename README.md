# MDE Project: Coding Agent Trajectory DSL

This repository turns raw coding-agent traces into a unified trajectory model. The behavioral transformation DSL derives evidence-linked sequences from unified or behavioral models.

## Goal

The project compares trajectories from multiple coding agents on the same tasks and derives a compact, evidence-backed analysis model that can be reported as a table.

## Repository layout

- `docs/` — course materials and project notes
  - `docs/IFT 6253 - Aut 2026.html` — course page
  - `docs/MDE Project Plan Coding Agent Trajectory DSL.md` — project plan
  - `docs/scope-note.md` — short project scope and non-goals
- `eclipse/` — Eclipse workspace for the modeling toolchain
- `trajectory_sampling/` — dataset sampling, source data handling, and small fixtures
  - `trajectory_sampling/data/samples_tiny/` — kept in Git as the portable sample set
  - `trajectory_sampling/data/samples/` — ignored; contains full generated sample rows
  - `trajectory_sampling/data/cache/` — ignored; downloaded or derived cache data
  - `trajectory_sampling/sample_trajectories.py` — deterministic sampler for dataset rows
- `archive/` — older exploratory notes

## Sample folder decision

We keep only the tiny, reviewable sample set under `trajectory_sampling/data/samples_tiny/` in Git.

The following are intentionally ignored and regenerated locally:

- `trajectory_sampling/.venv/`
- `trajectory_sampling/data/cache/`
- `trajectory_sampling/data/samples/`
- Eclipse-generated folders such as `.metadata/`, `bin/`, `target/`, `src-gen/`, `xtend-gen/`
- macOS metadata such as `.DS_Store`

This keeps the repo portable and lightweight while preserving a valid, small fixture set for development and demos.

## Eclipse / Xtext setup

Use Eclipse Modeling Tools with Xtext, Xtend, and MWE2 support. Import `eclipse/` and
`eclipse/mde.trajectory.rq1/` as existing projects. The language sections below give the
MWE2 workflows and launch arguments. Eclipse and Xtext build output is generated locally.

## Raw → unified transformation

The unified model records ordered actions and their commands, arguments, observations and source links.
Behavioral action kinds and test outcomes are defined in downstream transformations. Regenerate
XMI files created by the earlier unified metamodel.
For SWE-agent, parsed command arguments and target paths come only from explicit command text;
the reported working directory and open file stay on observations and are not assigned as action targets.
The saved `trajectory.aird` diagrams still reflect the earlier metamodel and need to be refreshed in Eclipse.
An outcome's `resolved` value is nullable: missing means unknown. `resolvedSource` identifies its raw
`target` or `resolved` field separately from the exit-status source.
The older behavioral design and transformation definition describe the previous classification-based design.

`eclipse/src/mde/trajectory/` (Xtend) turns the raw traces into the unified model of `eclipse/model/trajectory.ecore`.
The rules it follows are in [docs/transformation-definition.md](docs/transformation-definition.md).

- Run `mde.trajectory.Main` in Eclipse as a Java application (working directory: the `eclipse/` project). It reads
  `trajectory_sampling/data/samples_tiny/`, prints a summary with the warnings, and writes
  `eclipse/output/corpus.xmi` (ignored by Git), which opens in Eclipse's model editor.
- Tests are in `eclipse/test/mde/trajectory/`; run them as JUnit tests.

## Behavioral transformation DSL

Run the Xtext workflow `src/mde/trajectory/behavior/GenerateBehavior.mwe2` in the
`eclipse/mde.trajectory.rq1/` project. It uses the same ANTLR generator setup as the RQ1 prototype.
Build the project, then run `mde.trajectory.Main` with the `eclipse/` working directory to generate a
fresh unified corpus. Run `mde.trajectory.behavior.BehaviorRunner` twice from the same directory:

```text
examples/behavior/classify.behavior output/corpus.xmi output/actions.xmi
examples/behavior/repair.behavior output/actions.xmi output/repairs.xmi
```

The [classification example](eclipse/examples/behavior/classify.behavior) explicitly selects actions,
imports JSON mappings, and uses observed shell exit codes for test outcomes. Its test-command
heuristics are for the demonstration, and missing exit codes yield `unknown`. The
[repair example](eclipse/examples/behavior/repair.behavior) replaces an edit followed immediately by
a test and carries the test outcome and edit target forward.

In a rule, `match Action as action;` matches an `Action` and gives it the local name `action`.
Use `where action.tool == "pytest";` to compare a field and `outcome := test.outcome;` inside
`emit` to assign an output field.

Rules match the original input of each transformation. They match consecutive selected steps unless
they explicitly list kinds in an `ignore` clause. Ignored steps stay in the output. Every match emits at the
first matched position, including overlaps. At the same position, replacements appear in rule
order. Unmatched selected steps carry forward. Without `select`, all steps are eligible to carry
forward.

Imports resolve relative to the specification. Each mapping has `entries` with an ordered `key`
array and one scalar `value`, plus an optional `default`. Lookups can combine fields from any bound
step or navigate single-valued references such as `action.observation.exitCode`. Values are
compared and stored as strings, with JSON `null` representing missing data. If a lookup supplies
no output kind, that rule emits no replacement for the match.

Keep the unified and intermediate XMI files with the final model so EMF can resolve its origins.
Linked observations read by a rule remain available as additional evidence. Run
`BehaviorRunnerTest` as a JUnit test from `eclipse/`.

### Interactive demo

Run `mde.trajectory.behavior.BehaviorDemo` as an Eclipse Java application from the
`mde.trajectory.rq1` project, with the repository's `eclipse/` folder as its working directory.
The demo defaults to `output/vis_dsl/corpus.xmi`. To use the standard corpus generated by
`mde.trajectory.Main`, pass `output/corpus.xmi` as its first program argument. An optional
second argument sets the port, which defaults to `8765`.

Open [the local workbench](http://127.0.0.1:8765/) while the application is running.
Select a file tab, then choose its **Input trajectory** and **Input model** on the right. Choose
the unified trajectory or the output of another open file. The picker updates the DSL source
declaration. **Run transformation** runs the chain for the selected trajectory. Use **View input**
and **View output** to inspect the models. Click a step and follow **Source steps** to the original
evidence.

**New file** asks you to choose an input model before creating a `.behavior` transformation.
**Save file** downloads the current source, which you can reopen through **Open file**.
**Save run** downloads the selected trajectory and the exact source files from the last
successful run as JSON. Open that JSON to restore the files and rerun with the same input.
The trajectory must be present in the currently loaded corpus.

Press **Shift+Tab** on a blank line to open the editor popup with editable rule snippets. The
editor highlights DSL syntax and suggests step types in `select`, `match`, and `ignore`, and
fields after a dot. Use the arrow keys and Enter or Tab to accept a suggestion. With the popup
closed, Tab indents the cursor or selected lines. Press Escape then Tab to move focus out.
Behavioral type and field suggestions use the available input model for the selected trajectory.
The editor keeps drafts in the current browser tab. It runs with the two repository example JSON
mappings.

## Interactive trajectory viewer

The viewer exports a saved unified corpus as a self-contained HTML file. Choose a trajectory to show its ordered
messages, actions, and observations, or select “Actions only” to hide other steps. Select a step to inspect its
details and source; hover over an action for a reasoning preview. It runs offline and makes no assumptions about
unrecorded reasoning.
An action and its linked observation share an action number; their unified step indices remain distinct. Selecting
either highlights its visible partner. In actions-only mode, observation nodes are hidden.

First run `mde.trajectory.Main` to create the corpus. Then run `mde.trajectory.ViewerExport` as an Eclipse Java
application with working directory `eclipse/` and these program arguments:

```text
output/corpus.xmi output/trajectory-viewer.html
```

Open the output HTML in a browser and choose a trajectory from the menu. The HTML embeds all corpus trajectory text,
including commands and observations, so share it only with people who may
read that trace. Generated files under `eclipse/output/` are ignored by Git. Refresh the Eclipse project if the
output folder is not immediately visible.

## Standalone agent replays

Run `python3 eclipse/viewer/export-agent-replays.py` from the repository root. Open
`eclipse/output/swe-agent-replay.html` for the terminal-style inspector or
`eclipse/output/openhands-replay.html` for the conversation replay.
Both pages are self-contained and work offline. They read the original fixture JSON without a
unified XMI export. Use `--fixtures` to point at another directory containing the same two raw formats.

The SWE-agent replay pages through source records and includes the patch, evaluation log, and source
JSON. The OpenHands replay opens each completed conversation in full. Expand a tool call or result to inspect it in the conversation. Changes and Source
JSON expose the recorded patch and original fixture. These are read-only replays of the published traces.

## RQ1 Xtext prototype

The example [`examples/paper-rq1.rq1`](eclipse/examples/paper-rq1.rq1) selects a task and metrics from
Bouzenia and Pradel's [trajectory-level RQ1](https://arxiv.org/html/2506.18824#S2.SS3). The grammar is
[`Rq1.xtext`](eclipse/mde.trajectory.rq1/src/mde/trajectory/rq1/Rq1.xtext). The evaluator parses the
specification with Xtext and creates an instance of [`rq1-result.ecore`](eclipse/model/rq1-result.ecore)
plus a Markdown comparison. Result objects reference the source trajectory, supporting action steps or
the resolution source; keep the unified XMI alongside the result so those cross-resource links resolve.

To run in Eclipse Modeling Tools:

1. In the RQ1 project, run `src/mde/trajectory/rq1/GenerateRq1.mwe2` as an MWE2 workflow. It generates
   the parser and language infrastructure under `src-gen/` (ignored by Git). Xtext's ANTLR generator
   must be installed or available for the workflow to run.
2. In the main project, run `mde.trajectory.Main` with working directory `eclipse/` to produce
   `output/corpus.xmi`.
3. In the RQ1 project, run `mde.trajectory.rq1.Rq1Runner` as a Java application, with working directory
   `eclipse/` and program arguments:

   ```text
   examples/paper-rq1.rq1 output/corpus.xmi output/rq1.xmi output/rq1.md
   ```

4. Run `mde.trajectory.rq1.Rq1RunnerTest` as a JUnit test to check parsing, transformation and XMI evidence.

The grammar lets users name metrics, count actions or observations, filter by a literal field value,
count repetitions by selected fields, and read the recorded resolution. Repetition counts adjacent pairs
of the selected element type, skipping intervening other step types; pairs with any missing comparison
field never match. Its evidence contains the distinct steps supporting the counted pairs. For example,
`count(repetitions(actions, [tool, rawCommand]))` compares both fields. See
[`repetitions.rq1`](eclipse/examples/repetitions.rq1).

An action count is a **proxy**, not the paper's number of thought–action–result iterations: one model
response may have multiple tool calls, and some actions lack a recorded result. The unified model has no
token-usage fields, so token metrics cannot yet be specified or estimated. This small example analyzes
one task rather than reproducing the paper's distributional study.

## Working set of tasks

The project is intentionally scoped to a solo MVP:

1. Raw-trace metamodels for the two agent formats
2. Unified trajectory metamodel + provenance links
3. A small transformation from raw traces to unified models
4. Behavioral metamodel and rule-driven model-building DSL
5. Comparison DSL with a small set of metrics and detectors over either model level
6. Comparison report generated from two tasks

This keeps the implementation realistic and avoids sprawling to a full benchmark comparison.

## Scope note

See [docs/scope-note.md](docs/scope-note.md) for the project scope, non-goals, and the exact working set of tasks.

## Roadmap

- Phase 0: prepare toolchain and workspace
- Phase 1: reverse-engineer the raw trace formats
- Phase 2: unified model and trace-to-model transformation
- Phase 3: behavioral model and model-building DSL + evaluator
- Phase 4: comparison DSL + evaluator
- Phase 5: comparison report output
- Phase 6: evaluation and delivery

The [behavioral model design](docs/behavior-model-design.md) records the earlier proposal. The
[behavioral transformation DSL](#behavioral-transformation-dsl) section describes the current syntax and evaluator.
