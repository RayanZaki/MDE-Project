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

- `docs/` — course materials, project plan, scope notes
  - `docs/MDE Project Plan Coding Agent Trajectory DSL.md` — main plan
  - `docs/scope-note.md` — bounded scope, metrics/detectors in scope, non-goals
  - `docs/behavior-model-design.md` — initial behavioral metamodel and model-building DSL semantics
- `eclipse/` — EMF metamodels, raw-to-unified transformation, and offline trajectory viewer (`viewer/`)
  - `mde.trajectory.rq1/` — Xtext RQ1 prototype; `examples/paper-rq1.rq1` is its example specification
  - `model/rq1-result.ecore` — evidence-linked RQ1 result metamodel
  - `output/` — generated unified corpus and viewer (ignored by Git)
- `trajectory_sampling/` — Python sampler and data for the trajectory corpus
  - `sample_trajectories.py` — downloads/parses two Hugging Face datasets: `nebius/SWE-agent-trajectories` (SWE-agent) and `nebius/SWE-rebench-openhands-trajectories` (OpenHands)
  - `requirements.txt` — `huggingface_hub`, `pyarrow`, `pandas`
  - `data/samples_tiny/` — portable sample set (`manifest.csv`, `openhands/`, `swe_agent/`), kept in Git
- `archive/` — older exploratory notes

## Commands

RQ1 prototype: generate `eclipse/mde.trajectory.rq1/src/mde/trajectory/rq1/GenerateRq1.mwe2`
as an MWE2 workflow in Eclipse; run `mde.trajectory.rq1.Rq1Runner` with the working directory
`eclipse/` and arguments `examples/paper-rq1.rq1 output/corpus.xmi output/rq1.xmi output/rq1.md`.
Generate `output/corpus.xmi` with `mde.trajectory.Main` first. Run `Rq1RunnerTest` as JUnit.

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

Standalone agent replays: run `python3 eclipse/viewer/export-agent-replays.py` from the repository root to generate the SWE-agent and OpenHands HTML pages under `eclipse/output/`.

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
- Keep provenance links from every derived result back to raw events.
- Neither DSL parses raw logs: construction rules consume unified trajectories; comparison rules consume unified or behavioral models.
- Prefer a small working set that demonstrates the conversion pipeline; keep it simple enough for a solo effort.

### Data policy

- Never commit virtual environments, downloaded caches, or generated data. Keep only small, reviewable fixtures in Git.
- Kept in Git: `trajectory_sampling/data/samples_tiny/`
- Ignored (regenerable): `trajectory_sampling/.venv/`, `trajectory_sampling/data/cache/`, `trajectory_sampling/data/samples/`, `.metadata/`, `bin/`, `target/`, `src-gen/`, `xtend-gen/`, `.DS_Store`, plus `*.parquet` and `*.csv` globally. `samples_tiny/` is re-included by `.gitignore` negation rules, so `samples_tiny/manifest.csv` is tracked.

## Current status

On the structural unified-model branch, action kinds, derived test runs, inferred error flags and
normalized termination categories are no longer produced. Behavioral rule design is pending; the
existing behavioral design and transformation definition include historical material that must be
revised before implementing a DSL.

The unified metamodel and raw-to-unified transformations are implemented. A narrow RQ1 Xtext analysis
prototype exists; the general behavioral model-building and comparison DSLs remain to be implemented.

## Maintaining this file

Keep AGENTS.md accurate and short. Update it in the same change whenever you:

- add, move, or remove a top-level directory or key file,
- change the sampler's CLI, dependencies, or data policy,
- finish a milestone (update "Current status") or change scope in `docs/scope-note.md`,
- add build/test/run commands for the Eclipse, Xtext, or transformation projects (add them under "Commands").

Do not duplicate content from `README.md` or `docs/`; link to them instead. Remove entries that no longer match the repo.
