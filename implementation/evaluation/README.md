# Reproduce the report's evaluation

Complete steps 1 and 2 in the [implementation guide](../README.md).
Run these commands from the implementation directory.

```sh
node evaluation/run-studies.mjs --held-out
python3 evaluation/score-studies.py --held-out
```

The scripts verify the [frozen inputs](held-out-lock.json) and write the generated models, views and scores to `output/evaluation/evaluation/`. Compare those outputs with the [saved results](held-out/README.md). For the development split, run both commands without `--held-out`.

| Case study | Specifications in `studies/` | Saved comparison |
|---|---|---|
| CS1 · Repair phases | `phases.behavior`, `phases-f2.behavior`, `phases-f3.behavior` | [Phase comparison](held-out/phase-comparison.json) |
| CS2 · Repair loops | `repairs-sequence.behavior`, `repairs-failure.behavior`, `repairs.behavior` | [Repair comparison](held-out/repair-comparison.json) |
| CS3 · Repeated inspection | `reads.behavior`, `overlaps.behavior` | [Read comparison](held-out/read-comparison.json) |
| CS4 · Check recovery | `retries.behavior`, `tracebacks.behavior`, `completions.behavior` | [Retry comparison](held-out/retry-comparison.json) |

The [manifest](dataset/manifest.json) identifies all twenty trajectories and their split. The raw logs and unified models are in `dataset/development/` and `dataset/evaluation/`. The [annotation protocol](protocol.md) defines the behaviors and scoring criteria. Reference labels are in `annotations/development-v2/` and `annotations/evaluation/`. The held-out labels are single-pass AI annotations awaiting human adjudication.
