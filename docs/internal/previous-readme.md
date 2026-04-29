# MDE Project: Coding Agent Trajectory DSL

This repository turns raw coding-agent traces into a unified trajectory model. The behavioral transformation DSL derives evidence-linked sequences from unified or behavioral models.

## Goal

The project compares trajectories from multiple coding agents on the same tasks and derives a compact, evidence-backed analysis model that can be reported as a table.

## Repository layout

- `docs/` — course materials and project notes
  - `docs/IFT 6253 - Aut 2026.html` — course page
  - `docs/MDE Project Plan Coding Agent Trajectory DSL.md` — project plan
  - `docs/scope-note.md` — short project scope and non-goals
  - `docs/graphectory-demo.md` — Graphectory reproduction demo, results, and DSL gaps
  - `docs/tool-demo-walkthrough.md` — five-minute walkthrough of the workbench and DSLs
- `eclipse/` — Eclipse workspace for the modeling toolchain
- `examples/behavior/` — runnable behavioral transformations and YAML mappings
- `examples/visualization/` — small `.viz` declarations for charts, timelines, and transition graphs
- `eclipse/model/visualization.schema.json` — versioned JSON contract for compiled views
- `viewer/` — workbench server, launchers, and generated offline HTML exports
  - `viewer/templates/` — editable HTML for the workbench, trajectory viewer, and replays
  - `viewer/run-graphectory.mjs` — runs the Graphectory phase, detector, and chart pipeline
- `output/` — generated corpora and models (ignored by Git)
- `workbench/` — the demo corpus, `demo.txt` Explorer profile, saved rules, mappings, and behavioral models
- `trajectory_sampling/` — dataset sampling, source data handling, and small fixtures
  - `trajectory_sampling/data/samples_tiny/` — kept in Git as the portable sample set
  - `trajectory_sampling/data/samples/` — ignored; contains full generated sample rows
  - `trajectory_sampling/data/cache/` — ignored; downloaded or derived cache data
  - `trajectory_sampling/sample_trajectories.py` — deterministic sampler for dataset rows
- `archive/` — older exploratory notes

## Sample folder decision

The demo uses `trajectory_sampling/data/samples_tiny/`. The [evaluation dataset](evaluation/dataset/README.md) contains the 20 selected study trajectories.

The following are intentionally ignored and regenerated locally:

- `trajectory_sampling/.venv/`
- `trajectory_sampling/data/cache/`
- `trajectory_sampling/data/samples/`
- Eclipse-generated folders such as `.metadata/`, `bin/`, `target/`, `src-gen/`, `xtend-gen/`
- macOS metadata such as `.DS_Store`

This keeps the repo portable and lightweight while preserving a valid, small fixture set for development and demos.

## Eclipse / Xtext setup

Use Eclipse Modeling Tools with Xtext, Xtend, and MWE2 support. Run `npm run demo -- --prepare`
from the repository root to install the pinned YAML parser before building in Eclipse. Import `eclipse/` and
`eclipse/mde.trajectory.behavior/` as existing projects. The sections below give the
MWE2 workflow and launch arguments. Eclipse and Xtext build output is generated locally.

## Raw → unified transformation

The unified model records ordered actions and their commands, arguments, observations and source links.
Behavioral action kinds and test outcomes are defined in downstream transformations. Regenerate
XMI files created by the earlier unified metamodel.
For SWE-agent, parsed command arguments and target paths come only from explicit command text;
the reported working directory and open file stay on observations and are not assigned as action targets.
The saved `trajectory.aird` diagrams still reflect the earlier metamodel and need to be refreshed in Eclipse.
Regenerate unified XMI files that contain `<evaluation>` elements. SWE-agent evaluation logs remain in the raw data.
An outcome's `resolved` value is nullable: missing means unknown. `resolvedSource` identifies its raw
`target` or `resolved` field separately from the exit-status source.
The older behavioral design and transformation definition describe the previous classification-based design.

`eclipse/src/mde/trajectory/` (Xtend) turns the raw traces into the unified model of `eclipse/model/trajectory.ecore`.
The rules it follows are in [docs/transformation-definition.md](docs/transformation-definition.md).

- Run `mde.trajectory.Main` in Eclipse as a Java application (working directory: the `eclipse/` project). It reads
  `trajectory_sampling/data/samples_tiny/`, prints a summary with the warnings, and writes
  `workbench/corpus.xmi`, which opens in Eclipse's model editor.
- Tests are in `eclipse/test/mde/trajectory/`; run them as JUnit tests.

## Behavioral transformation DSL

Run the Xtext workflow `src/mde/trajectory/behavior/GenerateBehavior.mwe2` in the
`eclipse/mde.trajectory.behavior/` project. It generates the parser and language infrastructure under `src-gen/`.
Build the project, then run `mde.trajectory.Main` with the `eclipse/` working directory to generate a
fresh unified corpus. Run `mde.trajectory.behavior.BehaviorRunner` twice from the same directory:

```text
../examples/behavior/classify.behavior ../workbench/corpus.xmi ../output/actions.xmi
../examples/behavior/repair.behavior ../output/actions.xmi ../output/repairs.xmi
```

The [classification example](examples/behavior/classify.behavior) explicitly selects actions,
imports YAML mappings, and uses observed shell exit codes for test outcomes. Its test-command
heuristics are for the demonstration, and missing exit codes yield `unknown`. The
[repair example](examples/behavior/repair.behavior) replaces an edit followed immediately by
a test and carries the test outcome and edit target forward.

In a rule, `match Action as action;` matches an `Action` and gives it the local name `action`.
Use `where action.tool == "pytest";` to compare a field and `outcome := test.outcome;` inside
`emit` to assign an output field.

Rules match the original input of each transformation. They match consecutive selected steps unless
they explicitly list kinds in an `ignore` clause. When a rule emits a replacement, it omits any
ignored steps between the matched steps. Each replacement appears at the first matched position,
including when matches overlap. At the same position, replacements appear in rule order. Selected
steps outside all replacement spans carry forward. Without `select`, all steps are eligible to
carry forward.

Imports resolve relative to the specification. A YAML mapping has a required `entries` map and
an optional `default`. Each entry maps a scalar key or an ordered list of key fields to a scalar value.

```yaml
entries:
  ? [execute_bash, 0]
  : passed
  ? [execute_bash, null]
  : unknown
default: failed
```

For example, `lookup exits[action.tool, action.observation.exitCode]` uses the fields in that order.
Unquoted `null` matches missing data. Quoted `"null"` matches the text. Scalars are compared as
strings, so `0` and `"0"` are duplicate keys. Use the same number of fields in every key as the lookup.
The default applies to unmatched keys. A lookup that supplies no output kind emits no replacement.

Keep the unified and intermediate XMI files with the final model so EMF can resolve its origins.
Each rewritten step stores its pattern bindings in order as `matched` references. The `origins`
references still include any linked observations read during rule evaluation. Run `BehaviorRunnerTest`
as a JUnit test from `eclipse/`.

### Interactive demo

After running `GenerateBehavior.mwe2` and generating `workbench/corpus.xmi` with
`mde.trajectory.Main`, start the workbench from the repository root:

```bash
npm run demo
```

The launcher uses Node.js 18 or later, Java 17, and the Eclipse Modeling Tools plugins. It downloads
the pinned YAML parser on first use if needed. It compiles the
Java sources and starts the local server without an npm install. It uses
`/Applications/Eclipse.app/Contents/Eclipse/plugins` by default. Set `ECLIPSE_PLUGINS` if your
Eclipse installation is elsewhere. To use a different corpus or port, pass a path relative to
the repository root and an optional port, for example `npm run demo -- workbench/corpus.xmi 8766`.

Open [the local workbench](http://127.0.0.1:8765/) while the application is running.
Use **Explorer** to toggle the sidebar and select source files. Open saved XMI models from
the preview tabs. Drag the corpus entry or a model tab into the editor to set the rule's input.
Start a rule file with `transform from unified {` or `transform from behavioral "tool-phases" {`.
The behavioral source reads `tool-phases.xmi`. The `.xmi` suffix is optional. The workbench uses
the rule filename for its output and looks up declared step kinds and fields by the saved model's
filename stem.
**Run transformation** saves the current rule and applies it to every trajectory in the declared input.
Click `corpus.xmi` in the Explorer to see the whole corpus grouped by task, with each run's agent,
model, action count, and outcome; select a run to open its unified steps.
Choose a trajectory, then switch between **Unified** and the models that produced the one being
previewed. The version tabs stay anchored to the open file, so selecting another tab does not
shrink the set: you can move backwards and forwards through that file's lineage. Every saved model
remains reachable by opening its producing rule. The footer shows the step and rewrite counts.
The Explorer is filtered by `workbench/demo.txt`, which lists only the demo artifacts. Remove that
file to return to the unfiltered listing, including the bundled examples. The files moved out of the
demo workbench are in `archive/workbench-non-demo/`.
Use **Dark mode** in the header to switch the whole workbench to a dark theme; the choice is saved
in the browser. The workbench starts in light mode on a first visit.
The model viewer creates one lane per step kind present in the
selected trajectory and places markers at their original step positions. Click a marker to open
its fields and source evidence in the left drawer. Close it with **Close**, Escape, or a click
outside the drawer. The badge beside the agent name above each model diagram shows the run's
recorded benchmark outcome.
Colored test markers show individual test outcomes. **Compare agents** stacks two runs of the
same task with shared lanes, a common step scale, and synchronized horizontal scrolling. **Full screen** expands the preview to the browser window. Use **Exit full
screen** or Escape to return to the split view.
For command-line transformations, the input XMI comes from the program argument.

Use the **File** menu to create or open a rule, mapping, or visualization. **Save file** stores
the current source and **Reset file** restores its last saved or opened version. Saved files appear
in the Explorer when you reopen the workbench.

Use the **×** beside a source file in the Explorer to delete a saved file or discard an unsaved
one. With a model tab selected, use **File → Delete model**. With a visualization preview open,
use **File → Delete VIR export** to remove its saved export. Deleting a saved copy of a bundled
example reveals the original. Recreate or replace a deleted model before running rules that use it.

Successful transformations write individual XMI files under `workbench/models/` and show
the saved path. For example, run `tool-phases.behavior` to create `tool-phases.xmi`, then run
`command-phases.behavior` with `from behavioral "tool-phases"`. Rerunning a rule replaces its output after
the transformation succeeds. Existing XMI with a legacy transformation name still loads in the
workbench and CLI. If you replace an input model, rerun the transformations that depend on it
so their evidence links match the new input.

Press **Shift+Tab** on a blank line for rule snippets, or where a rule expects a value for field
paths such as `action.observation.exitCode`. The editor also suggests step types in `select`,
`match`, and `ignore`, and fields after a dot. Use the arrow keys and Enter or Tab to accept a
suggestion. With the popup closed, Tab indents the cursor or selected lines. Press Escape then Tab
to move focus out.
Behavioral suggestions use the saved input model and fields declared by its producing rule file.
Unsaved edits stay in the browser tab when you switch files.

Use **New mapping** to create a YAML lookup table, or **Open file** to load an existing
mapping. The YAML editor highlights the mapping and uses the space normally occupied by the
preview. Choose **Save file** to put the mapping in `workbench/files/`. In a
transformation, add `import labels from "my-labels.yaml";` after the source declaration,
then use `lookup labels[step.tool]` where `step` is a bound action. Press **Shift+Tab** after
`from ` on the import line to see mapping filenames. The **Mappings** section includes
the bundled `action-labels.yaml` and `test-outcomes.yaml` when the demo profile is removed. A
saved copy with the same name takes precedence.

## Visualization compiler

The visualization compiler emits the versioned visualization intermediate representation (VIR)
for `bar`, `stacked`, `histogram`, `line`, `scatter`, `sequence`, and `transitions`.
The same Xtext project registers `.behavior` and `.viz` files. Run `GenerateBehavior.mwe2`
after changing the grammar.

In the workbench, open a `.viz` example under **Visualizations** or pick **New visualization**.
**Preview visualization** runs the compiler. Use **Scope** to compare agents on shared tasks,
include all trajectories, or view just the selected trajectory. Choosing a run in the **Trajectory**
picker switches the preview to that run. Switch a histogram between counts
and relative frequency, or switch grouped bars between totals, means, medians, and shares.
Hover or focus a bar for its values. Select it to inspect contributing steps. **Save file** stores
the declaration under `workbench/visualizations/`, and **Save VIR JSON** stores the current
compiled view there with evidence references.

Open `agent-actions-stacked.viz` to see one bar per action kind. Each bar adds the counts from
the agent series, with the total above it. Toggle agents in the legend or select a segment
to inspect its contributing evidence. Stacked bars use counts so the segments add to a total.

Open `file-actions-line.viz` to see cumulative actions with a recorded target path by step index.
Open `exit-codes-scatter.viz` to inspect recorded exit codes by step index. All recorded exit
codes in the bundled corpus come from OpenHands. Both plots support the scope picker, agent
legend, and step evidence. A line can bind a numeric y field
directly, count selected steps with `count()`, or add values with `cumulative(field)`. Running
totals reset at each trajectory. A scatter point requires both numeric axis values.
The bundled models expose step indices and exit codes. Token counts and elapsed-time series
require source data with numeric fields for those measurements.

Open `action-timeline.viz` for an ordered sequence. **Compare agents** adds one trajectory
picker per agent family and stacks the selected timelines. Each lane scrolls horizontally in
sync, and the export includes every displayed lane. Choose runs for the same task to compare
them directly. Alignment follows the position within each displayed sequence.

Open `repair-timeline.viz` and
choose the OpenHands trajectory for `cherrypy__cherrypy-1578` to see passed and failed repair
overlays. Select a marker or match to inspect it, then use **Open model evidence** to jump to its XMI
step. An overlay uses a saved behavioral model derived from the timeline input. If a saved model
predates match membership, rerun its producing transformation. For the archived example, run
`BehaviorRunner` from `eclipse/`:

```text
../archive/workbench-non-demo/files/repair.behavior ../archive/workbench-non-demo/models/classify.xmi ../archive/workbench-non-demo/models/repair.xmi
```

Open `action-flow.viz` for a directed graph of behavioral step kinds. Choose all trajectories,
shared tasks, or the selected run with **Scope**. Node sizes reflect visits and arrow thickness
reflects transition counts. Select an arrow or use the **Transitions** list to see its count and
percentage of observed outgoing transitions. Click the selection again, click empty graph space,
or press Escape to clear it. Each occurrence links to its source and destination steps. A `where` filter can remove a step from the graph and breaks adjacency at that position.

From `eclipse/`, compile an example against the unified corpus or a saved behavioral model:

```text
../examples/visualization/action-kinds.viz ../workbench/corpus.xmi ../output/action-kinds.vir.json
../examples/visualization/agent-actions.viz ../archive/workbench-non-demo/models/classify.xmi ../output/agent-actions.vir.json
../examples/visualization/agent-actions-stacked.viz ../archive/workbench-non-demo/models/classify.xmi ../output/agent-actions-stacked.vir.json
../examples/visualization/file-actions-line.viz ../workbench/corpus.xmi ../output/file-actions-line.vir.json
../examples/visualization/exit-codes-scatter.viz ../workbench/corpus.xmi ../output/exit-codes-scatter.vir.json
../examples/visualization/repairs-per-trajectory.viz ../archive/workbench-non-demo/models/repair.xmi ../output/repairs.vir.json width=0.5
../examples/visualization/repair-timeline.viz ../archive/workbench-non-demo/models/classify.xmi ../output/repair-timeline.vir.json trajectory=chatcmpl-b508c26f5f8b0c340801d6a17d938e39
../examples/visualization/action-flow.viz ../archive/workbench-non-demo/models/classify.xmi ../output/action-flow.vir.json scope=shared
```

Optional `key=value` arguments follow the output path: `scope` (`all`, `shared`, `trajectory`),
`trajectory` (a run ID for the single-trajectory scope), `aggregation` (`count`, `frequency`,
`mean`, `median`, `share`), `bins` and `width`. The compiler loads models read-only, validates
selectors, units and aggregations, and emits model-relative evidence with SHA-256 input
fingerprints. Sequences use the selected run, or the first run when `trajectory=` is omitted.
For the CLI, the overlay model can sit beside the input or in its `models/` subdirectory.

A saved VIR can be checked against its inputs with `VisualizationSerializer.isCurrent(path)`;
a changed source model makes the artifact stale. The JSON shape is defined by
[eclipse/model/visualization.schema.json](eclipse/model/visualization.schema.json). Run
`VisualizationCompilerTest`, `SequenceCompilerTest`, and `TransitionCompilerTest` with JUnit
from `eclipse/`. See the [visualization plan](docs/visualization-plan/README.md) for the
remaining chart and integration work.

## Transformation evaluation

See the [evaluation guide](evaluation/README.md) for the four case studies, paired dataset and annotation workflow. The [held-out report](evaluation/held-out/README.md) compares all variants on 14 runs.

Run the DVC pilot with `node evaluation/evaluate-transforms.mjs` using the demo prerequisites and Python 3.10+.
The [protocol and findings](evaluation/pilot.md) cover expressiveness,
agreement with reference annotations, and a retry counterexample.

## Graphectory reproduction demo

`docs/graphectory-demo.md` applies the behavioral DSL and the visualization compiler to the
process-centric analyses of Liu et al., *Process-Centric Analysis of Agentic Software Systems*
(OOPSLA 2026). It maps actions to the Localize, Patch, Verify, and General phases through
`workbench/files/phases.yaml`, adds sequence and observation-text inefficiency detectors, and
compiles phase, effort, flow, timeline, and detector views. It also records where the paper's
analyses exceed the current DSLs, most importantly context-sensitive phase mapping, structural
edges, and per-trajectory graph metrics.

Run the whole pipeline with:

```bash
npm run graphectory
```

This writes the behavioral models to `workbench/models/` and the compiled views to
`output/graphectory/`; preview them with `npm run demo`. The demo does not change the DSL engine.
For a five-minute live script, see `docs/tool-demo-walkthrough.md`.

## Interactive trajectory viewer

The viewer exports a saved unified corpus as a self-contained HTML file. Choose a trajectory to show its ordered
messages, actions, and observations, or select “Actions only” to hide other steps. Select a step to inspect its
details and source; hover over an action for a reasoning preview. It runs offline and makes no assumptions about
unrecorded reasoning.
An action and its linked observation share an action number; their unified step indices remain distinct. Selecting
either highlights its visible partner. In actions-only mode, observation nodes are hidden.

First run `mde.trajectory.Main` to create the corpus. Then run `mde.trajectory.ViewerExport` as an Eclipse Java
application with working directory `eclipse/` and this program argument:

```text
../workbench/corpus.xmi
```

Open `viewer/trajectory-viewer.html` in a browser and choose a trajectory from the menu. A second program
argument can override the export path. The HTML embeds all corpus trajectory text,
including commands and observations, so share it only with people who may
read that trace. Git ignores the generated HTML file.

## Standalone agent replays

Run `python3 viewer/export-agent-replays.py` from the repository root. Open
`viewer/swe-agent-replay.html` for the terminal-style inspector or
`viewer/openhands-replay.html` for the conversation replay. Git ignores both exports.
Both pages are self-contained and work offline. They read the original fixture JSON without a
unified XMI export. Use `--fixtures` to point at another directory containing the same two raw formats.

The SWE-agent replay pages through source records and includes the patch, evaluation log, and source
JSON. The OpenHands replay opens each completed conversation in full. Expand a tool call or result to inspect it in the conversation. Changes and Source
JSON expose the recorded patch and original fixture. These are read-only replays of the published traces.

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

## Future work

### Behavioral DSL pattern matching

- **Repeat a step kind.** A proposed `match EDIT+ as edits -> TEST as test;` would match one
  or more consecutive edits followed by a test. Each edit and the test would appear in the
  replacement's ordered match evidence. Define how rules can read fields from the repeated
  `edits` binding.
- **Ignore any intervening step kind.** A proposed `ignore *;` would allow
  `match EDIT as edit -> TEST as test;` to skip to the next test. If the rule emits a
  replacement, the skipped steps would be omitted from the output.
- **Control overlapping matches.** The current evaluator checks each starting position.
  With either extension, several edits could match the same test and emit several
  replacements. Define how a rule can emit one repair attempt for the whole sequence.
