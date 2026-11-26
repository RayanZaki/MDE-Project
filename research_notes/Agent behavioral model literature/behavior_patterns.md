# Behavioral patterns and evidence

## What behavioral abstractions are supported by software-agent studies?

### Takeaway
Action categories, sequences and action–observation pairs offer complementary abstractions of a trajectory. They support substantially different questions; none implies access to hidden cognition.

### Cited Findings
- Bouzenia and Pradel, *Understanding Software Engineering Agents: A Study of Thought-Action-Result Trajectories* (2025), normalize logs from RepairAgent, AutoCodeRover and OpenHands; their study covers 120 trajectories and 2,822 interactions. They categorize actions as explore, locate, search, reproduce, generate fix, run tests, refactor and explain, and mine action sequences. Classifying difficult commands involved manual review. [Paper](https://arxiv.org/html/2506.18824)
- The same paper reports recurring, non-adaptive action sequences and untested fixes among observed failure patterns; the paper also studies thought–action relationships, but those analyses are not necessary for the user's action-only scope. [Paper](https://arxiv.org/html/2506.18824)
- Mehtiyev and Assunção, *Beyond Resolution Rates* (2026 preprint), encode action plus observed response as 13 symbols: browse, targeted read, search, clean edit, edit with syntax/import error, repatch on the same file, passing/failing/error validation, reproduction script, setup and other. Their deterministic regex classification is study-specific and can misclassify observations. [Paper §3.2 and §5](https://arxiv.org/html/2604.02547)
- Majgaonkar et al. (2025 preprint), *Understanding Code Agent Behaviour*, compare OpenHands, SWE-agent and Prometheus on SWE-bench, including fault localization at file, function and hunk levels, and describe differing strategies and outcomes. [Paper](https://arxiv.org/html/2511.00197)

### Inferences
- Preserve a distinct occurrence with action kind, target artifact, observation/status and raw evidence. Offer derived categories as configurable labels, rather than treating all inferred categories as observed facts.
- A small ordered sequence of phase labels is an alternative view alongside a graph, not necessarily a new metamodel. Exact reproduction, refactoring, or semantic intent usually cannot be inferred from action kinds alone; keep unmatched/unknown instead of asserting it.
- Repeatedly editing the same file is a useful *revisit* measure; call it failure or stagnation only if an explicit evidence-backed rule establishes the stated condition. A test command with unknown result must not become passed simply due to no recognizable error string.

### Gaps
- These studies do not validate the suggested mapping or precise episode rules on this project's tiny fixtures. Dataset formats and classification accuracy need a local audit.

## Which metrics and episodes are defensible for comparison?

### Takeaway
Context gathering, edit and validation behavior motivate small interpretable metrics; sequence and outcome evidence should accompany pattern labels. Comparing paired runs on the same task reduces one major confound but does not establish causality.

### Cited Findings
- Mehtiyev and Assunção analyze 9,374 trajectories from 19 agent configurations across 500 SWE-bench tasks. The paper reports that association between trajectory length and failure changes direction when analyzing within tasks rather than across tasks, and also reports associations of opening context gathering and validation effort with resolution rate. The authors state observational confounding and single-run limitations. [Paper §§3–5](https://arxiv.org/html/2604.02547)
- In the same paper, a concrete pair of trajectories shows a patch–failure loop with later successful validation versus a patch–runtime-error spiral without recovery. These examples motivate preserving failure and follow-up action evidence, rather than summarizing with loop counts alone. [Paper §4.2](https://arxiv.org/html/2604.02547)
- Bouzenia and Pradel use ordered action sequences and discuss fixes without subsequent tests, as well as repetitive non-adaptive cycles. [Paper](https://arxiv.org/html/2506.18824)

### Inferences
- MVP detectors could use explicitly defined, short contiguous action patterns (e.g. failed test → edit → passed test) with a list of all matched canonical occurrences and associated observations. A match is a rule-defined proxy for recovery, not proof of causal repair.
- For insufficient validation, specify the observation window, which actions count as tests, and unknown/missing outcomes. Absence of an observed test in a partial trace is not proof no test happened.
- Compare the number of actions before first edit and validation count/ratio on matched tasks; report the denominator and unknown cases. Do not infer agent superiority or causal effects from 5–10 paired tasks, especially with only one run each.

### Gaps
- No source reviewed provides a universally accepted definition or threshold for premature editing, recovery, or insufficient validation. Their definitions should be disclosed as project-specific rules and checked by hand.
