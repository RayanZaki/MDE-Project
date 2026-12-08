# Workbench, interactive charts and visual references

[Plan overview](README.md)

## Editor integration

```text
Explorer                Editor                      Viewer
──────────────────      ──────────────────────      ─────────────────────────────
Rules                   Current .behavior or .viz   Input | Output | Visualization
Corpus                  Declaration text            Scope · Agents · Aggregation
Outputs                 Save file / Preview         Chart, timeline or graph
Visualizations                                      Selected value and evidence
```

Keep one open editor file. The Explorer lists saved visualization definitions. Clicking a definition opens it and its visualization view. Clicking an XMI model still opens the normal model viewer. Dragging the corpus or a saved model into a visualization declaration sets its source the same way it sets a rule source. **Preview visualization** compiles the current text and reports errors in the editor. **Run transformation** continues to write a behavioral model. Save visualization settings and explicit exports with the visualization files. Apply filters through the read-only visualization compiler.

Keep the current workbench chrome. Use a charcoal plotting surface (`#191919`), quiet gridlines, and the reference blue (`#24589E`) and green (`#438744`) for SWE-agent and OpenHands. Use agent labels and focus outlines alongside color. Keep outcome colors separate from agent colors and show PASS, FAIL or the model’s actual outcome label as text. Use the same series colors across chart types. A dark SVG plotting surface fits the references and gives marks keyboard focus and accessibility labels. Consider a Canvas layer for dense backgrounds if measurements justify it. Keep focus targets, controls and tooltips in the DOM.

## First release charts

### Grouped and single-series bars

- For action comparison, group categories on the horizontal axis and place agent series side by side on the same scale. Round the top corners slightly and place the agent legend below the plot.
- For repair outcomes, use a single series when no grouping is requested. Hover or focus reveals an outcome tooltip with the exact value, unit and denominator. The reference shows PASS, FAIL and ERROR. Current repair examples use values such as `passed`, `failed` and `unknown`. Read categories from the data, with display aliases available as explicit configuration.
- Support total matching steps, mean and median of per-trajectory counts, and percentage of selected steps. In per-trajectory calculations, include eligible trajectories with zero matching steps. A comparison displays both eligible trajectory count and eligible task count per series.
- A percentage of selected steps divides the category count by the sum of displayed category counts for the same series after filters. A denominator of zero gives an unavailable result with an explanation. Show the aggregation name and unit in the chart.

### Numeric histograms

- Support two explicit sample units. **Per trajectory** creates one numeric value per eligible trajectory, such as its count of `RepairAttempt` steps. **Per step** uses a numeric property on each selected step, such as a recorded `Observation.exitCode`. The histogram validator requires a numeric binning field.
- Offer **count** and **relative frequency** for histogram heights. Count reports how many observations fall in a bin. Relative frequency divides that bin’s count by all valid observations in the same series. Display the denominator and number of excluded missing values. For per-trajectory numeric inputs, support count initially and plan sum, mean and median of eligible step values when that numeric field is meaningful.
- Compute equal-width bins from the pooled valid values for the active comparison. Both agents use identical boundaries. Allow an explicit bin count or width. Use left-closed, right-open bins, with the final bin including its upper endpoint. The proposed default for `n` valid observations is `min(12, ceil(log2(n)) + 1)` bins. Use one bin of width 1 centered on the value for a constant sample, and show an empty state when there are no valid values. A scope change may recompute bins. Toggling a legend series only hides or shows bars.
- Zero is a valid count when a trajectory contains no matching steps. Missing numeric observations are excluded and reported separately. A single-trajectory histogram can show many per-step values. A per-trajectory count histogram for one trajectory has one observation. Communicate that distinction and offer category bars for the selected trajectory’s action mix.

### Controls and evidence

- **Scope.** Let the user choose the active corpus, shared tasks across selected agents, one task, or one selected trajectory. The existing trajectory picker supplies the trajectory in single mode. Show the actual cohort before interpreting aggregate patterns. Shared-task filtering retains all eligible runs per shared task. Label per-trajectory averages as such since tasks with more runs receive more weight.
- **Compare.** Allow selecting one or both families and optionally group by agent configuration. Keep the selected series and compatible scope when changing aggregation. A dropped series or empty cohort gets a clear empty state.
- **Inspect.** Hover or keyboard focus shows details. Clicking or pressing Enter selects a bin or bar and lists its supporting trajectories and matching steps. Keep zero-count eligibility traceable to trajectory references. Selecting a trajectory in that list can open its existing model view. Provide an accessible data table with the same values and aggregation details.
- **Recompute.** Scope, aggregation and bin settings trigger a compiler request. Formatting, hover and legend toggles stay local. Ignore stale responses when controls change quickly. Kit-level interactions such as linked brushing across many plots and semantic zoom can follow the initial release.

## Timeline and overlay views

- **Timeline.** Use a horizontal rail and distinct markers, with alternating labels and test outcomes attached to their nodes. Display chronological order as recorded sequence position. Keep the rail scrollable inside the viewer and expose all offscreen steps through keyboard navigation.
- **Agent comparison.** Choose a trajectory independently for each visible agent family. The workbench stacks the horizontal timelines and synchronizes their scroll positions. Columns follow display order within each sequence. Each lane keeps its own evidence and repair overlays.
- **Repair overlays.** Draw lightly tinted rounded bounds behind the exact members, with a repair label and an explicit outcome. For gaps use distinct member emphasis so context within a span stays readable. Stack overlapping groups in separate lanes and show nested membership through indentation or lanes. A group selects its tagged members and opens its evidence.

## Transition graphs

- **Transition graph.** Use colored nodes and directed, labeled edges. Scale node size by observed frequency and edge thickness by count, with bounded visible ranges. Distinguish reciprocal edges and render self-loops. The default counts adjacency within each trajectory’s selected sequence before the `where` predicate is applied. Removing a node by predicate does not bridge its neighbors. Aggregate edges across trajectories only after building edges inside each trajectory. An outgoing probability divides an observed edge count by the sum of outgoing counts for that source node. The graph describes observed transitions in the chosen cohort.
The workbench uses a local circular layout with curved reciprocal edges and self-loops. The
**Transitions** list gives each directed edge's count and outgoing percentage, and selects the
same evidence as the plot. Dense graphs can have overlapping arrows and labels.

## Stacked bars

Stacked bars show a count for each series within one bar per category. The label above each stack
shows the visible total. Each segment opens its own evidence.

## Line and scatter plots

Lines connect points within one trajectory and break where an axis value is missing.
Scatter plots draw points independently. Use the scope picker and legend to isolate trajectories
or compare agents. The table exposes individual evidence links when points overlap.
Token and elapsed-time plots require explicit numeric data from the input.
