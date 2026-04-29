# Language, compiler and intermediate model

[Plan overview](README.md)

## Proposed syntax

Use the existing source conventions. `from unified` binds to the current corpus. `from behavioral "classify"` resolves the saved `classify.xmi`. The optional `.xmi` suffix continues to work.

```text
visualize AgentActions from behavioral "classify" {
    bar *;
    x := kind;
    y := count();
    series := trajectory.agent.family;
}

visualize RepairsPerTrajectory from behavioral "repair" {
    histogram RepairAttempt;
    x := count();
    unit trajectory;
    series := trajectory.agent.family;
}

visualize RepairTimeline from behavioral "classify" {
    sequence *;
    overlay RepairAttempt from behavioral "repair" {
        color by outcome;
    }
}

visualize ActionFlow from behavioral "classify" {
    transitions * by kind;
}
```

Unified selectors name EClasses such as `Action`. Behavioral selectors name emitted kinds such as `TEST`. The wildcard selects all steps in that model. Expose `kind` consistently as the EClass name or emitted kind. Resolve `trajectory.agent.family`, `trajectory.agent.modelName`, `trajectory.task.instanceId` and `trajectory.runId` through the owning unified trajectory, including when the displayed step comes from a chained behavioral model.

Keep `sequence`, `overlay`, `transitions`, `bar` and `histogram` in the core vocabulary. Add optional `where`, `label by`, `color by`, `series` and aggregation settings as each view needs them. Reuse property-path, condition and lookup semantics from the transformation DSL. Visualization expressions need a row context and a typed aggregate context so validators can distinguish a single step value from a count or average. Any syntax example that adds an optional clause should identify its default.

## Compilation and validation

1. Parse declarations with Xtext and retain source ranges for diagnostics. Register the visualization file type using the existing language infrastructure. Audit callers that currently assume the parsed root is a `Transformation`. Preserve current rule files, command-line arguments and transformation behavior.
2. Resolve saved input models and optional overlay inputs using the existing workbench path conventions. Load XMI with EMF and validate the source kind. Use read-only model access for visualization requests and explicit execution for transformation requests.
3. Validate selectors, field types, encodings, eligibility and aggregation units. Recognize a declared behavioral kind with zero instances as an empty selection when its source declaration is available. Report unknown kinds and invalid numeric fields with the relevant DSL range.
4. Project ordered steps and their source references into the selected data scope. Materialize aggregates and visual encodings, assign stable IDs, and attach evidence for every view. The compiler returns the same values for the same input and settings.
5. Validate and serialize the result. The renderer consumes the resolved visualization model and sends user selections back to the workbench. Retrieve a fresh compiled result when a control changes the underlying statistics.

## Visualization intermediate representation

Use a versioned JSON model with a JSON Schema and a Java serializer.

- `VisualizationDocument` holds the schema version, declaration ID, title, source identities, and one or more views.
- `SequenceView` holds ordered nodes, adjacent edges and optional groups.
- `GraphView` holds directed nodes and edges, counts and optional outgoing probabilities.
- `ChartView` holds resolved rows or bins, encodings, axes, legend, sample unit, scope and aggregation metadata.
- `SourceReference` holds a model-relative URI, an EMF fragment, and the owning trajectory ID.
- `LayoutSpec` gives the renderer layout hints such as a horizontal sequence or directed graph. The renderer computes positions.

Use typed fields for required values and extend view types as features arrive. A chart row identifies the category or bin, series, displayed statistic, denominator and supporting trajectories or steps. A transition edge carries an ordered pair of evidence references for each counted occurrence. Validate unique IDs, valid edge endpoints, group references, cycle-free group containment, and compatible encodings. Make IDs deterministic from the view, trajectory, category or source fragment. Keep stable ordering for ties.

## Evidence and membership

The runner records matched steps and objects reached while evaluating a rule in `BehaviorStep.origins`. For example, a test can cite the observation that supplied the exit code. It also stores the pattern bindings of each emitted step as ordered `BehaviorStep.matched` references. A carried step keeps its direct origin. Older XMI remains readable, and overlay compilation requests regeneration when a required emitted step lacks the membership references.

Resolve group members by following those membership links toward the selected base model. The span from first to last member is a layout aid. Context between nonconsecutive members remains visible and can be distinguished from members. Use separate lanes for overlaps and explicit child group IDs for nesting. Keep source evidence distinct from visual membership at every level.

Store source model identities and fingerprints with saved visualization output. Existing XMI can be overwritten by a later transformation, so check fingerprints before using saved evidence and request recompilation when the referenced model changed. Keep the EMF chain through intermediate models to the unified steps and raw trace records. Export relative source references from the visualization artifact’s location.

## Implemented compiler slice

The first slice is in `eclipse/mde.trajectory.behavior`. `Behavior.xtext` accepts `visualize`
declarations, `VisualizationCompiler` validates selectors, units, aggregations and bins, and
`VisualizationRunner` resolves and loads the read-only input. `VisualizationSerializer` writes
the versioned document with deterministic row IDs, model-relative evidence, source fingerprints
and a staleness check. `VisualizationCompilerTest` covers grouped bars, mean, median and share,
per-trajectory and per-step histograms, shared bins, zero and missing values, and serialization.
The schema is `eclipse/model/visualization.schema.json`; examples are in
`examples/visualization/`.

This slice supports `bar` and `histogram`. The default scope is `shared` when a series is bound
and `all` otherwise. Bars default to `count`; an explicit `mean`, `median` or `share` overrides
it. A histogram uses `count` per trajectory or a numeric field per step, with shared bins from
the pooled values.

`stacked` reuses the categorical bar rows. It requires a series binding and uses additive
counts, with `count()` as the default y binding when omitted. The renderer adds the visible
counts within each category and keeps the axis scale stable when a series is hidden.

`line` and `scatter` use numeric x and y values for each selected step. Both accept the
optional `unit step;` and use the same trajectory series and scope rules as the other charts.
Lines follow recorded order within each trajectory. A line's y binding also accepts `count()`
and `cumulative(field)`, both reset per trajectory. A missing axis value omits that point
from the running total and breaks a line at that position. The point VIR stores the two
coordinates, the selected step's order, and its evidence reference.

`SequenceCompiler` uses the chosen trajectory's model order. Node positions retain their
original indices, and edges connect successive visible nodes. Labels default to the step kind,
and colors use the step's `outcome` field when available. `label by` and `color by` override
these fields. Each `overlay` clause selects one kind from a saved behavioral model derived
from the timeline input. Multiple clauses expose matches from different transformation stages.
A group is visible when all of its members are visible. The exported VIR carries exact
ordered member IDs, child group IDs, and model-relative evidence. It fingerprints the input,
overlay artifacts, and intermediate models needed to resolve those links.

`TransitionCompiler` creates nodes from the required scalar `by` field. It first applies the
step selector within each trajectory. A step rejected by `where` or missing the node field
breaks adjacency in that selected stream. The default scope is `all`. The `shared` scope keeps
tasks represented by all agent families in the input, with at least two families required.
The `trajectory` scope uses the selected run. The graph VIR stores visit counts, ordered
step pairs, and edge counts divided by the total observed outgoing count at each source node.
