# Process mining representations for agent behavior

## What alternative representations and abstractions can inspire the metamodel?

### Takeaway
Process-mining literature separates event observations from higher-level activity instances and from process models. A rule-derived occurrence/episode layer, a directly-follows summary, or an object-centric view each support a different question and should not be treated as interchangeable.

### Cited Findings
- Mannhardt, de Leoni, Reijers, van der Aalst and Toussaint, *From Low-Level Events to Activities: A Pattern-based Approach* (2016), use domain-knowledge behavioral activity patterns and alignment to translate low-level events into instances of meaningful higher-level activities. The method is designed to handle noise without requiring a complete process model. [Author-hosted paper](https://www.math.unipd.it/~deleoni/documenti/BPM2016.pdf)
- Tax et al., *Unsupervised Event Abstraction using Pattern Abstraction and Local Process Models* (2017), propose discovering local process models to abstract event logs; their results are preliminary and cover real-life process logs, not coding agents. [Paper](https://arxiv.org/abs/1704.03520)
- Leemans, Poppe and Wynn, *Directly Follows-Based Process Mining: Exploration & a Case Study* (2019), formalize a directly-follows model as activity nodes and directed edges with start/end; its language comprises walks from start to end. This formal model cannot represent concurrent executions. [Paper](https://www.leemans.ch/publications/papers/icpm2019leemans.pdf)
- Berti and van der Aalst, *OC-PM: Analyzing Object-Centric Event Logs and Process Models* (2022), describe discovery and analysis over events related to multiple classes of objects; this differs from assigning an event to exactly one case. [Paper](https://link.springer.com/article/10.1007/s10009-022-00668-w)
- Van der Aalst, *Object-Centric Process Mining: An Introduction*, defines an event/object relation as many-to-many, with typed objects. Its formal event-data model requires timestamps. [Paper](https://www.vdaalst.com/publications/p1398.pdf)

### Inferences
- A small, rule-defined episode with ordered canonical-action references is a close fit for the user's existing draft: pattern `TEST[FAILED] -> EDIT -> TEST[PASSED]` can be a higher-level recovery instance. Unlike Mannhardt et al., an MVP may simply use contiguous pattern matching; do not claim alignment is implemented.
- An activity-kind directly-follows view, e.g. READ → EDIT → TEST with occurrence counts, provides a simpler comparison view than action-plus-argument nodes. It omits file-specific navigation; it can be generated from the same evidence-bearing occurrences.
- Merging repeated actions into nodes creates graph paths that may recombine edges in ways not observed in the source sequence: retain each occurrence and transition index so precise episodes are checked against the sequence rather than arbitrary graph walks. A graph cycle indicates revisiting a node, but by itself does not establish a repeated failure loop.
- A lightweight object-centric idea is to associate one action occurrence with multiple typed artifacts such as files and tests; use path ancestry for separate structural relations where justified. Full object-centric process mining is beyond the MVP and the paper's timestamp requirement is not satisfied by these traces.

### Gaps
- No referenced study validates these abstractions on this particular small SWE-agent/OpenHands corpus, so any suitability and complexity rankings here are design judgments.

## How should uncertainty, conformance, and scope affect the design?

### Takeaway
Uncertainty is part of process data, and process conformance means comparing an execution to a process model, not automatically comparing two individual executions.

### Cited Findings
- Pegoraro, Uysal and van der Aalst, *Conformance Checking over Uncertain Event Data* (2020 preprint; later journal publication), explicitly models uncertainty in time, activity and case; it computes upper and lower conformance bounds where alternatives or ranges are available. It also distinguishes process instance data from process models summarizing behavior. [Paper](https://arxiv.org/abs/2009.14452)
- The same study says conformance checking relates an event log to a reference process model, either to assess a discovered model's fit or to find deviations from a normative model. [Paper](https://arxiv.org/abs/2009.14452)
- Leemans et al. show that directly-follows semantics cannot express overlapping activity execution, and graph simplification by edge filtering can lead to unsound directly-follows models. [Paper](https://www.leemans.ch/publications/papers/icpm2019leemans.pdf)
- Van der Aalst's *Foundations of Process Discovery* introduces DFG discovery and then Petri nets, process trees, and BPMN as formalisms supporting concurrency. [Book chapter](https://link.springer.com/chapter/10.1007/978-3-031-08848-3_2)

### Inferences
- Preserve unknown as distinct from failure and preserve observed versus inferred values and evidence; do not invent probabilities merely because a rule assigns a phase. Ordering by recorded index is possible without timestamps but cannot establish elapsed time or prove concurrency.
- A Petri net adds explicit execution semantics for choices and concurrency and can describe allowed behavior across runs; that is a different goal from representing the observed actions of one run. A single sequential trajectory is insufficient evidence to assert concurrency or a normative workflow. For this MVP retain it as an optional future comparison target, not a required behavioral graph.
- A DSL over fixed operation types can define rule-driven event abstraction and annotation; the Ecore metamodel bounds what user rules can produce. Support missing values and explicit source links, and validate semantics on hand-checked fixtures.

### Gaps
- No claim that the two available formats establish complete event observation or causal relations. Graph temporal adjacency is recorded sequence, not proof of causation.
