# Agent trajectory graphs and alternatives

## What representations have researchers proposed for coding agent behavior?

### Takeaway
There is no single obligatory behavioral representation: studies use ordered action/result tuples, compact action sequences, action graphs, and human-labelled semantic relations. They preserve different properties and imply different annotation costs.

### Cited Findings
- Liu et al., *Process-Centric Analysis of Agentic Software Systems* (OOPSLA 2026), define Graphectory as a cyclic directed graph of distinct action nodes, with temporal transitions and structural/subsumption links; each node has identity, phase, level and per-visit step, observation and outcome information. Their Langutory projects the representation to a phase alphabet and uses a phase transition sequence for strategy analysis. Their reported application uses 4,000 SWE-agent/OpenHands runs. [Paper](https://arxiv.org/html/2512.02393).
- Bouzenia and Pradel, *Understanding Software Engineering Agents* (ASE 2025), normalize three agents into a sequence of thought/action/result iterations, categorize actions and mine 4-grams; they also hand-label semantic relationships. They study 120 trajectories and 2,822 interactions. The relevant connection is not a hidden chain of thought: the paper studies recorded textual thoughts, which the user's scope nevertheless excludes. [Paper](https://arxiv.org/html/2506.18824).
- The same paper's relations include action-to-action follow-up, as well as labels for result-to-next-action and thought-based relations established through qualitative open coding. These semantic judgments should not be represented as reliably automatic from simple action categories. [Paper, sections II-E and II-F](https://arxiv.org/html/2506.18824).
- Sajadi et al., *TraceView* (2026 preprint), normalizes thought/action/result data, supports relation annotation and graph inspection with evidence panels; its evaluation is a preliminary five-researcher survey. This shows benefits of keeping labels connected to trace evidence, but its interactive annotation and thought analysis exceed the present MVP. [Paper](https://arxiv.org/html/2606.22110).
- Majgaonkar et al., *Understanding Code Agent Behaviour* (2025 preprint), compares successful and failing trajectories of OpenHands, SWE-agent and Prometheus and studies length and localization against reference patches. Patch-based localization requires benchmark/reference information and is not automatically inferable from trajectory paths. [Paper](https://arxiv.org/html/2511.00197).

### Inferences
- A combined model with an ordered list of occurrence references and optional derived phase/episode annotations can support both sequence comparisons and action-graph projections. These are distinct, complementary abstractions; graph node merging must preserve every occurrence and sequence order.
- Node key changes (e.g., exact command vs action kind + normalized path) produce different graph topologies and repeat counts. Define the equivalence policy explicitly and bind it to the model-building rule version. Preserve unknown values and avoid equating missing arguments.
- When presenting Langutory-inspired phase sequences, derive and document projection from ordered occurrences, retaining repeated visits: iterating unique nodes alone cannot reproduce repeated visits. The paper's displayed formal definition uses a product over nodes while the behavioral use is an execution sequence, so implementation should make order explicit.

### Gaps
- Ability to build full structural navigation or exact Graphectory action keys from this project's actual canonical Action fields needs a repository/data audit; no assumption that every action has path/argument granularity should be made.

## How should temporal order, structural relationships and provenance differ?

### Takeaway
Temporal adjacency, containment between artifact paths, and producer-consumer provenance are different relations and require different evidence. A compact action graph need not claim causal or data dependency merely because two actions are adjacent or use the same path.

### Cited Findings
- Wu et al., *AgentTrails: Towards Trust and Reuse for Agentic Tasks* (VLDB DASHSys 2026 workshop), proposes a bipartite provenance graph of computational activities and artifact entities; tool-call activities connect to output entities and later uses. The prototype also aligns multiple traces using joined activity nodes, preserving trace support and multiplicity. [Paper](https://arxiv.org/html/2607.18816).
- AgentTrails explicitly notes that chronological order does not show dependencies; it builds an evidence-based skeleton from exact artifact keys reused in later arguments, treats weaker semantic matches as candidates and distinguishes an LLM-refinement stage. Its initial annotation covers only 10 traces with 234 gold edges, with fuller evaluation ongoing. It is a prototype for generic tool-using agents, not a validated automatic dependency solution for this project's two coding datasets. [Paper, section 3](https://arxiv.org/html/2607.18816).
- Graphectory uses temporal edges for execution transitions and structural edges for subsuming navigation such as directory/file/block; those structural edges are not defined as dataflow or causation. [Paper](https://arxiv.org/html/2512.02393).

### Inferences
- MVP should preserve `next` temporal edges and separately `contains` path-based structural edges, including provenance and rule identity. A possible later relation `usesArtifact`/`producesArtifact` should only assert what is warranted by recorded evidence and should be optional, as same-path access does not prove a data dependency.
- Node-level file hierarchy must respect normalized path segments and explicit unknown/multiple targets; include filesystem ancestry even without an action on a parent only if the metamodel separately represents artifact entities. If strict action-node semantics are desired, do not fabricate a directory action.

### Gaps
- The AgentTrails prototype's generic evidence reconstruction needs validation against actual SWE-agent and OpenHands fixtures before suggesting any automated provenance-dependency extension.
