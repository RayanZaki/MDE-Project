# MDE Project: Coding Agent Trajectory DSL

This repository turns raw coding-agent traces into a canonical trajectory model. The planned model-building DSL will define rules for deriving behavioral models; a separate comparison DSL will compare two behavioral or two canonical models.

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

The modeling work happens inside the workspace under `eclipse/`.

Recommended toolchain:

- Eclipse Modeling Tools
- Xtext / Xtend
- MWE2 workflow support
- EMF tooling
- optional: ATL or Epsilon for transformations

Hello-world workflow to run locally in Eclipse:

1. Create an Xtext project from the wizard.
2. Define a minimal grammar such as a tiny DSL with a few entities and fields.
3. Generate the language infrastructure.
4. Create a small Java or Xtend transformation project.
5. Run a minimal hello-world transformation from model to text or model to model.

The repo includes the Eclipse workspace folder but not the generated build output.

## Raw → canonical transformation

`eclipse/src/mde/trajectory/` (Xtend) turns the raw traces into the canonical model of `eclipse/model/trajectory.ecore`.
The rules it follows are in [docs/transformation-definition.md](docs/transformation-definition.md).

- Run `mde.trajectory.Main` in Eclipse as a Java application (working directory: the `eclipse/` project). It reads
  `trajectory_sampling/data/samples_tiny/`, prints a summary with the warnings, and writes
  `eclipse/output/corpus.xmi` (ignored by Git), which opens in Eclipse's model editor.
- Tests are in `eclipse/test/mde/trajectory/`; run them as JUnit tests.

## Interactive trajectory viewer

The viewer exports a saved canonical corpus as a self-contained HTML file. Choose a trajectory to show its ordered
messages, actions, and observations, or select “Actions only” to hide other steps. Select a step to inspect its
details and source; hover over an action for a reasoning preview. It runs offline and makes no assumptions about
unrecorded reasoning.
An action and its linked observation share an action number; their canonical step indices remain distinct. Selecting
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

## Working set of tasks

The project is intentionally scoped to a solo MVP:

1. Raw-trace metamodels for the two agent formats
2. Canonical trajectory metamodel + provenance links
3. A small transformation from raw traces to canonical models
4. Behavioral metamodel and rule-driven model-building DSL
5. Comparison DSL with a small set of metrics and detectors over either model level
6. Comparison report generated from two tasks

This keeps the implementation realistic and avoids sprawling to a full benchmark comparison.

## Scope note

See [docs/scope-note.md](docs/scope-note.md) for the project scope, non-goals, and the exact working set of tasks.

## Roadmap

- Phase 0: prepare toolchain and workspace
- Phase 1: reverse-engineer the raw trace formats
- Phase 2: canonical model and trace-to-model transformation
- Phase 3: behavioral model and model-building DSL + evaluator
- Phase 4: comparison DSL + evaluator
- Phase 5: comparison report output
- Phase 6: evaluation and delivery

The [behavioral model design](docs/behavior-model-design.md) defines the first proposed rule subset. Its syntax and evaluator are not implemented yet.
