# AGENTS.md

Guidance for Codex when working in this repository.

## Project purpose

Solo MDE project: compare coding-agent trajectories using two DSLs built in Xtext.

Pipeline:

1. collect raw traces from coding agents,
2. map them into one unified trajectory model,
3. apply user-written model-building DSL rules to derive a behavioral model for each trajectory,
4. use a separate comparison DSL on two behavioral models or two unified models,
5. output a compact comparison table with evidence links.

## Read first

When starting fresh, read in order:

1. `README.md`
2. `docs/MDE Project Plan Coding Agent Trajectory DSL.md`
3. `docs/scope-note.md`
4. `trajectory_sampling/sample_trajectories.py`

## Repository structure

- [`evaluation/`](evaluation/README.md) — paired study dataset, annotation protocol and DVC pilot scripts.
- `docs/` — course materials, project plan, scope notes
  - `docs/MDE Project Plan Coding Agent Trajectory DSL.md` — main plan
  - `docs/scope-note.md` — bounded scope, metrics/detectors in scope, non-goals
  - `docs/research-questions.md` — main empirical questions and their overlap with prior work
  - `docs/behavior-model-design.md` — initial behavioral metamodel and model-building DSL semantics
  - `docs/visualization-plan/` — staged plan for the declarative visualization extension
  - `docs/graphectory-demo.md` — Graphectory reproduction, its results, and the DSL gaps it exposes
  - `docs/tool-demo-walkthrough.md` — five-minute walkthrough of the workbench and DSLs
- `eclipse/` — EMF metamodels and raw-to-unified transformation
  - `mde.trajectory.behavior/` — Xtext behavioral DSL, visualization compiler, runners, and tests
  - `model/behavior.ecore` — behavioral sequence metamodel
  - `model/visualization.schema.json` — versioned JSON contract for compiled views
- `examples/behavior/` — runnable transformations and their YAML mappings
- `examples/visualization/` — small `.viz` declarations for charts, timelines, and transition graphs
- `viewer/` — workbench server, launchers, and generated offline HTML exports (exports are ignored by Git)
  - `viewer/templates/` — HTML sources for the workbench, trajectory viewer, and replays
- `output/` — generated corpora and models (ignored by Git)
- `workbench/` — the demo corpus, saved rules in `files/`, behavioral XMI in `models/`, saved visualization files in `visualizations/`, and `demo.txt` (the Explorer allowlist)
- `trajectory_sampling/` — Python sampler and data for the trajectory corpus
  - `sample_trajectories.py` — downloads/parses two Hugging Face datasets: `nebius/SWE-agent-trajectories` (SWE-agent) and `nebius/SWE-rebench-openhands-trajectories` (OpenHands)
  - `requirements.txt` — `huggingface_hub`, `pyarrow`, `pandas`
  - `data/samples_tiny/` — portable sample set (`manifest.csv`, `openhands/`, `swe_agent/`), kept in Git
- `archive/` — older exploratory notes and the non-demo workbench artifacts in `archive/workbench-non-demo/`

## Commands

Behavioral transformation DSL: run `npm run demo -- --prepare` from the repository root to
install the YAML parser for Eclipse. Run `GenerateBehavior.mwe2` in the
`mde.trajectory.behavior` project, then follow the two
`BehaviorRunner` invocations in the README. Run `BehaviorRunnerTest` as JUnit from `eclipse/`.
For the interactive demo, run `npm run demo` from the repository root and open
`http://127.0.0.1:8765/`. The prerequisites and optional arguments are in the README.
The Explorer is limited by `workbench/demo.txt`; remove it to list every saved and example file.

Run `node evaluation/run-studies.mjs` for the [four development studies](evaluation/studies/README.md).
Run `python3 evaluation/score-studies.py` after the development studies to [score the baselines and CS1–CS4 variants](evaluation/development-results.md).
Run `node evaluation/run-studies.mjs --held-out` then `python3 evaluation/score-studies.py --held-out` for the [frozen evaluation](evaluation/held-out/README.md).
Run `python3 evaluation/test_read_ranges.py` for isolated CS3 range checks.
Run `node evaluation/evaluate-transforms.mjs` for the paired transformation evaluation
and the repair-loop example. See [the protocol and results](evaluation/pilot.md).

Graphectory demo: run `npm run graphectory` from the repository root to rebuild the five
behavioral models in `workbench/models/` and compile the views into `output/graphectory/`.
The pipeline and its artifacts are described in `docs/graphectory-demo.md`.

Visualization compiler: from `eclipse/`, run `VisualizationRunner` with a `.viz`
declaration, an input XMI, an output `.vir.json`, and optional `scope=`, `trajectory=`,
`aggregation=`, `bins=` or `width=` arguments. Run `VisualizationCompilerTest` as JUnit.
The chart examples and the VIR schema are in the README.

Sampler (Python 3.10+, run from `trajectory_sampling/`):

```bash
python3.12 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
python sample_trajectories.py --n 60 --seed 42 --out data/samples
python sample_trajectories.py --inspect-only   # schema/stats/overlap report only
python sample_trajectories.py --help
```

The sampler downloads multi-GB parquet files (~1.1 GB and ~2.1 GB) into `data/cache/`. Do not run it without need; prefer `data/samples_tiny/` for development. Rows are saved exactly as stored (no cleaning or reshaping); selection is deterministic (seed 42).

Run `mde.trajectory.Main`, `mde.trajectory.ViewerExport`, and JUnit tests in Eclipse Modeling Tools; the viewer's program arguments are in `README.md`.

Standalone agent replays: run `python3 viewer/export-agent-replays.py` from the repository root to generate the SWE-agent and OpenHands HTML pages under `viewer/`.

## Scope guardrails

Do not expand this into a full benchmark suite or a broad generalized framework. The MVP is intentionally bounded:

- 2 agent formats
- 5–10 shared tasks
- a few metrics and detectors (see `docs/scope-note.md`)
- one compact comparison artifact

Non-goals: human-agent interaction analysis, broad benchmark comparisons, large graphical views or Sirius, large-scale synthetic data generation, intervention generation or agent policy optimization, hidden chain-of-thought analysis.

## Working sequence

Tasks, in order — do not jump to the DSL before the raw formats and unified model are understood:

1. reverse-engineer raw trace formats,
2. define a unified trajectory metamodel,
3. implement trace-to-model transformations,
4. build a behavioral model per trajectory using the model-building DSL,
5. design a separate Xtext DSL for comparing unified or behavioral models,
6. generate a comparison report table.

Typical workflow:

1. Start from a shared task that appears in both agent datasets.
2. Compare the raw traces and note structural differences.
3. Create or refine the raw-trace metamodels.
4. Define the unified model and mapping rules.
5. Implement a small transformation.
6. Validate on a tiny working set before expanding.
7. Build the DSL and evaluator only after the unified model is stable.

## Conventions

- The core modeling stack (Eclipse Modeling Tools, Xtext/Xtend, EMF transformations) matters more than broad dataset work.
- Link every behavioral output element to the input elements that produced it. Preserve traceability through chained transformations back to unified elements and raw events.
- Behavioral transformations consume unified or behavioral models. Raw traces are read by the upstream unified pipeline.
- Prefer a small working set that demonstrates the conversion pipeline; keep it simple enough for a solo effort.

### Data policy

- Never commit virtual environments, downloaded caches, or generated data. Keep only small, reviewable fixtures in Git.
- Kept in Git: `trajectory_sampling/data/samples_tiny/`
- Ignored (regenerable): `trajectory_sampling/.venv/`, `trajectory_sampling/data/cache/`, `trajectory_sampling/data/samples/`, `.metadata/`, `bin/`, `target/`, `src-gen/`, `xtend-gen/`, `.DS_Store`, plus `*.parquet` and `*.csv` globally. `samples_tiny/` is re-included by `.gitignore` negation rules, so `samples_tiny/manifest.csv` is tracked.

## Current status

The structural unified model records actions and observations, along with the submitted patch and run outcome.
Benchmark evaluation logs stay in the raw data. Behavioral transformations support
YAML lookups, overlapping sequence replacements, ordered match membership, and XMI provenance.
The workbench previews grouped and stacked bars, histograms, line and scatter plots, timelines with
repair overlays, and directed transition graphs. It exports evidence-linked VIR JSON with source fingerprints.
The Graphectory reproduction demo covers phase mapping, transition, effort, timeline, and
inefficiency views; its remaining gaps are listed in `docs/graphectory-demo.md`.
Four studies were developed on six runs and evaluated on 14 held-out runs. Reference labels await human review.
Corpus comparison for the saved research questions is pending.

## Maintaining this file

Keep AGENTS.md accurate and short. Update it in the same change whenever you:

- add, move, or remove a top-level directory or key file,
- change the sampler's CLI, dependencies, or data policy,
- finish a milestone (update "Current status") or change scope in `docs/scope-note.md`,
- add build/test/run commands for the Eclipse, Xtext, or transformation projects (add them under "Commands").

Do not duplicate content from `README.md` or `docs/`; link to them instead. Remove entries that no longer match the repo.
