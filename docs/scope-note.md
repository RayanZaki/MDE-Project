# Scope note

## Research question

How can we turn heterogeneous coding-agent trajectories into a common representational model and then analyze them with a lightweight DSL that supports comparison across agents on the same tasks?

## Working set of tasks

The current working set is intentionally small and concrete:

1. Use two agent families with different trace formats (for example OpenHands and SWE-agent).
2. Select a small shared task set of 5 to 10 tasks from the same benchmark.
3. Parse the raw traces into a model for each format.
4. Convert both to a common canonical trajectory model with provenance links.
5. Define a few key metrics and detector patterns.
6. Implement a minimal Xtext analysis DSL and run it on both agent runs.
7. Produce a comparison table with evidence links to the underlying raw events.

## Metrics in scope

- validation ratio
- time to first edit
- context before edit
- repetition rate
- recovery rate

## Detectors in scope

- premature editing
- repeated failure loop
- insufficient validation

## Non-goals

- human-agent interaction modeling
- full benchmark-scale comparison
- large graphical dashboards or Sirius views
- hidden chain-of-thought analysis
- intervention generation
- broad model training or large dataset synthesis

## Product of the project

A reproducible analysis pipeline from raw traces to a compact comparison report, with every result traceable to the underlying events.

## Cut order if the project falls behind

1. Additional detectors beyond the initial three
2. Metrics beyond the initial core set
3. Aggregate comparison across a large task pool
4. Any inference or confidence annotations that are not required for the core analysis

## Decision on sample data

The repository keeps only the small developer fixture set in `trajectory_sampling/data/samples_tiny/`.
The large downloaded sample set and cache data are intentionally not committed, because they are regenerated locally and are not required for the portable project baseline.
