# Implementation milestones and verification

[Plan overview](README.md)

## Planned repository layout

```text
eclipse/mde.trajectory.behavior/
  src/mde/trajectory/behavior/Behavior.xtext       visualization declarations and shared grammar
  src/mde/trajectory/behavior/visualization/       compiler, semantic checks and VIR bindings
  test/mde/trajectory/behavior/visualization/      semantic fixtures and compiler assertions
eclipse/model/visualization.schema.json           versioned serialized VIR contract
examples/visualization/                          small readable .viz specifications and fixtures
viewer/
  BehaviorDemo.java                              visualization compiler endpoint
  templates/behavior-demo.html                   existing editor, Explorer and viewer integration
  visualization/                                 renderer and interaction code
workbench/visualizations/                         saved .viz files and explicit exports
```

Exact implementation paths are proposed. Reuse existing runner and viewer code where it provides the required behavior. Include tiny synthetic fixtures in Git, consistent with the repository’s data policy. Keep larger generated results local. Update the existing Eclipse and npm instructions when field names, file types and launch steps are settled.

## Milestones

### M0 · Freeze the first statistical contract

- Confirm syntax, sample units, scope defaults, normalization, missing values and reusable model access.
- Record the current transformation entry points and compatibility tests. Agree on the first reference inputs and expected values before wiring a visual renderer.
- Agree on whether the final mixed example should support multiple declarations in one file. The default staging plan starts with separate `.viz` files.

### M1 · Deliver the interactive chart slice

- Extend Xtext for `bar` and `histogram`. Build the read-only compiler, diagnostics, chart VIR and JSON Schema. Implement a testable compiler entry point independent of the workbench.
- Connect the existing editor and Explorer to a visualization preview. Render single, grouped and numeric binned charts with accessible tooltips, evidence selection and the controls in the [chart plan](02-workbench-and-charts.md).
- Verify compiler values and denominators independently, then verify interactions with a browser using the project’s small fixture set. Export versioned VIR JSON and provide a practical chart export for the first views.

### M2 · Ordered timelines and repair overlays (implemented)

- Compile and render a simple ordered sequence with clickable step evidence.
- Add explicit match membership capture and regenerate the overlay fixture. Compile nested groups, overlaps and nonconsecutive membership into the same sequence VIR.
- Verify the existing XMI readers and transformations with older fixtures and check the documented regeneration path for overlays.

### M3 · Directed transition graphs (implemented)

- Add the graph compiler, deterministic node and edge IDs, edge occurrences, counts and outgoing probabilities.
- Render the reference graph with a local directed layout. Evaluate layout libraries from the brief if the small fixture exposes a routing problem. Preserve count labels, reciprocal directions and self-loops.

### M4 · Extend and deliver

- Stacked bars are implemented. Add the line/scatter encodings specified in the brief as supported numeric fields become available. Document availability limits for token and duration examples.
- If M0 confirms the combined example, support a mixed document with an explicit way to execute its transformation and preview each named visualization. Require visualization inputs to resolve to existing artifacts before preview.
- Finalize JSON Schema and exports, syntax and semantics examples, keyboard checks, fixture verification, and limitations. Keep the results compact enough for the current solo implementation scope.

## Acceptance checks

1. **Reference trajectory.** On `SEARCH → READ → EDIT → TEST(failed) → EDIT → TEST(passed) → SUBMIT`, the sequence contains seven ordered nodes. The overlay shows two groups, each with its own EDIT and TEST. The graph shows five node kinds and five distinct directed edges. `EDIT → TEST` has count two. `SEARCH → READ`, `READ → EDIT`, `TEST → EDIT` and `TEST → SUBMIT` each have count one. The outcome bar shows one failed and one passed repair.
2. **Agent comparison and histogram.** Use three shared tasks with per-trajectory repair counts `[0, 1, 5]` for SWE-agent and `[1, 2, 3]` for OpenHands. With shared bins `[0,2)`, `[2,4)` and `[4,6]`, expect counts `[2,0,1]` and `[1,2,0]`. Both totals are six and both means are two, while the medians are one and two. Relative frequencies divide each bin count by three. Switch to one trajectory and verify that a per-trajectory histogram contributes exactly one observation. Verify the recorded run and task counts.
3. **Boundaries and missing data.** Check missing numeric values, empty selection, zero denominators, a constant-valued histogram, shared bin edges, and values exactly on boundaries. Check unmatched tasks under shared-task scope. The renderer displays the compiler’s counts and exclusions.
4. **Sequence and graph integrity.** Check self-loops, reciprocal edges, overlapping matches, nested groups, nonconsecutive membership and ignored context. Ensure no transition crosses a trajectory boundary. Filtering out an intervening node leaves its neighbors unconnected in the graph.
5. **Evidence and repeatability.** Every plotted value, sequence node, edge and group can reach its supporting XMI objects and their raw events. A changed source model makes an older export stale. Compile twice and compare stable IDs and JSON. Validate schema round trips and render a saved VIR independently of the DSL compiler.
6. **Editor behavior.** Switch agent scope, aggregation and trajectory without rewriting source XMI. Verify keyboard focus and tooltip parity with pointer interaction, selection and evidence navigation, no mismatched results after rapid filter changes, and the existing single-file editor and drag-to-source behavior.
7. **Diagnostics and compatibility.** Report invalid declarations, selectors, properties, aggregates, source models and group/edge references at the closest relevant source span. Existing `.behavior` examples still run and output compatible XMI. Previewing a visualization creates no behavioral transformation output.
