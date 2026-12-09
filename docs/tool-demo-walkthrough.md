# Five-minute tool demo walkthrough

**Framing.** This is a demo of the trajectory DSL tool. Graphectory is the external baseline:
we ask its analysis questions of our own corpus and compare coverage, rather than reproducing its
dataset, setup, or numbers. Do not introduce it as a “Graphectory clone” or a “Graphectory-inspired
demo”; the tool is the subject.

The demo shows the whole path in one pass:

1. external mapping of domain vocabulary,
2. behavioral transformation rules,
3. evidence-linked models,
4. declarative visualizations,
5. comparison against Graphectory.

The spoken script is about five minutes at a brisk pace. If you run long, skip the
`inefficiencies.viz` beat and keep the timeline and the Graphectory comparison.

## Before the clock

Rebuild the artifacts and start the workbench:

```bash
npm run graphectory
npm run demo
```

Then open <http://127.0.0.1:8765/>.

Check that these exist before you begin:

- Rules: `tool-phases.behavior`, `command-phases.behavior`, `phases.behavior`,
  `detectors.behavior`, `failures.behavior`
- Mappings: `phases.yaml`
- Visualizations: `phase-distribution.viz`, `phase-flow.viz`, `phase-timeline.viz`,
  `inefficiencies.viz`

The Explorer follows the order in `workbench/demo.txt`.
The first three rules are `tool-phases.behavior`, `command-phases.behavior`, and
`phases.behavior`. The next two, `classify.behavior` and `repair.behavior`, show
how an `EDIT → TEST` sequence becomes a `RepairAttempt`. Both have saved model previews.

Keep the Explorer open, close developer tools, and use a browser zoom that leaves the editor and
preview readable. The workbench opens on `tool-phases.behavior`; leave it there until the
walkthrough starts.

## 0:00–0:20 — Frame the tool

**Screen:** the default workbench with `tool-phases.behavior` open.

**Say:**

> This is a tool for turning coding-agent traces into evidence-linked behavioral models. It has two
> small DSLs: one for transformations, one for visualizations. The engine has no agent-specific or
> Graphectory-specific logic.
>
> We run it on 12 real trajectories: six tasks, one SWE-agent and one OpenHands run per task, 440
> actions. Graphectory is the reference point for the questions we ask, not the implementation.

Do not spend time touring the UI here.

## 0:20–0:50 — Put domain semantics in a mapping, not the engine

**Do:** In **Explorer → Mappings**, open `phases.yaml`.

**Point at:**

- `default: Unclassified`
- the tool-name entries and their `Localize` / `Patch` / `Verify` / `General` values
- the comments explaining why the context-sensitive rows are absent

**Say:**

> This is the only place the phase vocabulary lives. `open` is Localize, `edit` is Patch,
> `python` is Verify, `think` is General. If we disagree with the table, we edit YAML and rerun;
> we do not change the DSL engine.
>
> The one limit is deliberate: command-pattern phases need regex rules, not this lookup, because a
> lookup matches whole keys and cannot hold patterns.

## 0:50–1:45 — Show the transformation chain and its provenance

**Do:** Open **Rules → `tool-phases.behavior`**.

**Point at:** the `import phases from "phases.yaml"` line and:

```text
emit lookup phases[action.tool] { ... }
```

**Say:**

> The first rule maps the unified action vocabulary through that external table. It preserves the
> tool, command, target file, and exit code on the derived step.

**Do:** Click the model tab `tool-phases.xmi`. Select any trajectory in the **Trajectory** picker.

**Say:**

> The tabs are the model's lineage, not every model in the repository. After this stage, 169 actions
> are still `Unclassified`: mostly OpenHands shell calls whose tool name says nothing about intent.

**Do:** Open `command-phases.behavior`, then `phases.behavior`, then click `phases.xmi`.

**Say:**

> Stage two uses anchored command patterns to refine those cases: test commands become Verify,
> workspace writes become Patch, inspection commands become Localize. Stage three claims what
> is left for General.
>
> The final model has all 440 actions: 196 Localize, 90 Patch, 111 Verify, 43 General.
> The chain is explicit, and every stage remains inspectable.

## 1:45–2:20 — Click one step and show traceability

**Do:** Click a marker in the sequence diagram.

**Point at:** the evidence drawer: derived fields, rule name, and **Source steps**.

**Say:**

> This is the point of the model layer. A derived step is not just a label: it points to the input
> step that produced it, and that link can be followed back through the chain to the unified model.
>
> The next transformation or view consumes this model without reparsing raw traces.

Close the drawer with Escape.

## 2:20–3:10 — Show that views are declarations

**Do:** Open **Visualizations → `phase-distribution.viz`**. The preview compiles automatically.

**Say:**

> This view is a short declaration: stack the steps, x is the phase kind, y is count, series is
> the agent family. The compiler handles grouping and emits evidence references.
>
> The bars show the workload difference: OpenHands contributes 340 actions, SWE-agent 100. Hover a
> segment for its value; select it to inspect the contributing steps.

**Do:** Open **Visualizations → `phase-flow.viz`**.

**Point at:** the four phase nodes and the edge labels.

**Say:**

> The same model also supports a temporal transition graph: four phase nodes and 16 distinct edges
> over 428 adjacent transitions.
>
> The dominant behaviours are visible without custom code: 78 percent of moves out of Localize
> stay in Localize, and 62 percent of moves out of Patch go to Verify. That is the
> Localize → Patch → Verify hand-off the paper looks for.
>
> This is a reusable view type, not a one-off script.

## 3:10–3:55 — Drop to one run and overlay detected events

**Do:** Open **Visualizations → `phase-timeline.viz`**. In the **Trajectory** picker choose the
OpenHands run for `iterative__dvc-3729` (the run id begins `chatcmpl-d991`).

**Point at:** phase markers, command labels, outcome colours, and the overlay badges.

**Say:**

> Aggregates hide individual behaviour, so this view is one run. The marker is the phase, the label
> is the command, the colour identifies the phase, and the overlays are a
> second model joined by step identity.
>
> On this run you can see repeated views and a retry after a failed check. The detector model is
> separate from the phase model: you can change detectors without rebuilding the phase chain.
>
> Corpus-wide, the sequence detectors find 16 repeated views and 11 scroll actions. The failure
> events are OpenHands-only because SWE-agent does not record exit codes.

**Do:** Open **Visualizations → `inefficiencies.viz`**.

**Say:**

> This is the same detector model as a comparison view. It is still a declaration; the chart is not
> aware of what a “repeated view” means.

Do not open every chart. This one is enough to establish the pattern.

## 3:55–4:35 — Compare with Graphectory, without pretending to reproduce it

**Say:**

> Graphectory asks process questions: node count, temporal edges, loops, loop length, structural
> edges, phase strategies, and nine inefficiency patterns.
>
> With this tool we can derive node count and temporal edges in a compiled view, and compute loop
> count and average loop length from the model data; they are not all chart types yet. We cannot
> express structural edges or structural breadth, because the unified model has no
> directory/file/region hierarchy.
>
> We cover six of the nine anti-patterns directly or with a declared proxy: repeated view, scroll,
> unresolved retry, string-not-found, ambiguous target, and an invalid-range proxy for overly deep
> zoom. Zoom-out needs line-range comparison, and edit reversion and no-effect edit need access to
> edit arguments; none of the three is expressible today.
>
> We also do not reproduce their frequent-sub-trajectory mining; the DSL has no window or n-gram
> operator, so the transition graph is the one-step version of that analysis.
>
> Their findings are not treated as ground truth. For example, pooled unresolved runs here are
> shorter, but within SWE-agent the resolved runs are shorter. We report both and the confound.

Keep this section factual. The point is coverage and honesty about gaps, not a score.

## 4:35–5:00 — Close on the reusable part

**Say:**

> The demo is one domain: coding-agent phases, strategies, and inefficiencies. Nothing in the engine
> knows that domain.
>
> The mapping is external, the transformations are declarative, every derived step keeps its source
> evidence, and the views are declarations over the resulting model. Moving to another analysis means
> writing new mappings, rules, and views, not changing the tool.
>
> The full results and every known DSL gap are in `docs/graphectory-demo.md`.

Stop there. Leave `phases.xmi` or the timeline on screen for questions.

## Recovery notes

- If a model tab is missing, open the rule that produces it and check that the model exists under
  `workbench/models/`.
- If a view is empty, check **Scope**. `phase-by-model.viz` and `phase-by-outcome.viz` need
  **All trajectories** because their series values do not share every task.
- If the timeline has no overlays, select the OpenHands `iterative__dvc-3729` run; SWE-agent has no
  exit codes.
- If the workbench is stale, stop it, rerun `npm run graphectory`, then `npm run demo`.
- If the live run is at risk, use the precompiled JSON under `output/graphectory/` and the write-up
  in `docs/graphectory-demo.md` as the fallback.
