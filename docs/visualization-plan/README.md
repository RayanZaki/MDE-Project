# Declarative visualization extension

**Status** · The workbench previews `bar` and `histogram` declarations and saves versioned,
evidence-linked VIR JSON. The sequence, overlay and transition views are still proposed.

## Goal

Researchers write a short `visualize` declaration and see the result in the existing Trajectory Workbench. A visualization can read the unified corpus or a saved behavioral model and trace its marks back to model elements and raw events.

The first deliverable is an interactive numeric histogram with agent comparison, selectable aggregation and a single-trajectory view. Grouped count bars ship in the same milestone because the supplied comparisons use categorical axes such as SEARCH, READ, EDIT and TEST. The remaining reference views are an ordered timeline, repair overlays on that timeline, and a directed transition graph.

## Read in order

1. [Language, compiler and intermediate model](01-language-and-vir.md)
2. [Workbench, interactive charts and visual references](02-workbench-and-charts.md)
3. [Implementation milestones and verification](03-milestones-and-verification.md)

## Proposed architecture

```text
Raw traces → unified XMI → existing transformation DSL → behavioral XMI
                  │                                          │
                  └───────── visualization inputs ───────────┘
                                      ↓
                           Xtext visualization declaration
                                      ↓
                       Java validation and compilation
                                      ↓
                         Versioned visualization JSON
                                      ↓
                             Workbench renderer
```

- Extend the existing Xtext language and launcher. Keep the established read-only input paths and separate transformation and visualization entry points. [Current grammar](../../eclipse/mde.trajectory.behavior/src/mde/trajectory/behavior/Behavior.xtext)
- Reuse the EMF model loaders, step-kind handling and property navigation where their semantics fit. Extract shared read logic as needed. Statistical calculations belong in the visualization compiler. [Current runner](../../eclipse/mde.trajectory.behavior/src/mde/trajectory/behavior/BehaviorRunner.java)
- The workbench already has an Explorer, one open rule editor, a trajectory picker, a model viewer and evidence navigation. Add the chart view alongside these. [Workbench](../../viewer/templates/behavior-demo.html)
- Unified trajectories identify the task, agent family and model configuration. Behavioral models link through their predecessors to those trajectories. Carry that context into every comparison. Keep the two existing data metamodels and introduce a separate visualization contract. [Unified metamodel](../../eclipse/model/trajectory.ecore) · [Behavioral metamodel](../../eclipse/model/behavior.ecore)

## Decisions before coding

- **Comparison cohort.** Proposed default for two selected agents is shared tasks. Offer an explicit all-eligible option and display task and trajectory counts. Use agent family for the supplied two-color comparison and allow configuration grouping where a family has more than one model.
- **Saved views.** Proposed first release uses `.viz` specifications and `.vir.json` exports as individual files. The final integration milestone can support the proposal’s combined example as a mixed document while keeping transform execution and visualization compilation explicit.
- **Overlay membership.** Proposed change captures ordered matched steps separately from evidence read during evaluation. Review this metamodel addition before the overlay milestone.
- **Rendering.** Start with a dark chart surface inside the editor and use SVG plus HTML controls. Evaluate a Canvas rendering layer only if measured responsiveness on the bounded fixture set calls for it.

This plan extends the workbench within the existing two-agent scope. The [comparison DSL and compact report](../scope-note.md) remain separate project deliverables. The first examples use observed action counts, outcomes, and order. Token and duration plots need source data with those fields.
