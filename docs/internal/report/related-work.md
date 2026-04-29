# Related work for Trajectory Workbench

This reading list focuses on how researchers choose behavioral abstractions, derive them from logs and inspect the evidence behind them. It is a targeted literature search across modeling, software engineering, mining and visualization venues through 19 December 2026. It draws on publication records, abstracts and available papers.

For a concise Section 9, start with Bouzenia and Pradel on log unification, Liu et al. and Jyu et al. on Graphectory, and Kawamoto et al. on timelines. Then connect Bousse et al., Leroy et al. and Ajabri et al. to the trace metamodel and transformation language. Badertdinov and Golubev provide a recent comparison for the rule-based classification in Section 8.

The report can use the repeated-read example to make the comparison concrete. Which details can an analyst keep when assigning a label? Can a rule consume the resulting model? Can the analyst return from a grouped step to the original line ranges? The workbench supports tracing the ranges back to the input. Its present DSL cannot compare the bounds directly.

## Coding-agent trajectories and visualization

### [Process-Centric Analysis of Agentic Software Systems](https://doi.org/10.1145/3798271)

OOPSLA 2026 · `liu2026graphectory`

Graphectory represents temporal and semantic relations in SWE-agent and OpenHands runs. Compare its analysis of phases and backtracking with the patterns a researcher can specify in the workbench.

### [Graphectory Viewer: A Tool for Process-Centric Analysis of Agentic Software Trajectories](https://doi.org/10.1145/3832783.3834593)

ASE 2026 · `jyu2026viewer`

Graph inspection, search, filtering and phase transitions closely overlap with Section 7. Show how revising the underlying behavioral rules changes the events available for display.

### [Understanding Software Engineering Agents: A Study of Thought-Action-Result Trajectories](https://doi.org/10.1109/ASE63991.2025.00234)

ASE 2025 · `bouzenia2025understanding`

The authors normalize logs from three agents for a common analysis. Compare the interaction unit with Step, Action and Observation in Section 4 and explain which links the workbench preserves.

### [Agent ATO: Visualizing Agent Interaction Timelines from Logs](https://doi.org/10.1109/VISSOFT71254.2026.00030)

VISSOFT 2026, NIER · `kawamoto2026ato`

Agent ATO classifies commands and tools and presents filtered timelines. Compare how a user inspects surrounding context with the FailedLoop overlay in Section 7.

### [Beyond Final Code: A Process-Oriented Error Analysis of Software Development Agents in Real-World GitHub Scenarios](https://doi.org/10.1145/3744916.3773140)

ICSE 2026 · `chen2026beyond`

This empirical study examines errors during issue resolution and testing. It motivates retaining outcomes and the steps around a failed command.

## Trace modeling, transformation and abstraction

### [Advanced and efficient execution trace management for executable domain-specific modeling languages](https://doi.org/10.1007/s10270-017-0598-5)

SoSyM 2019 · `bousse2019traces`

The authors derive trace metamodels from executable modeling languages. Here the starting point is an existing log, and the researcher chooses which information to carry through subsequent mappings.

### [Trace Comprehension Operators for Executable DSLs](https://doi.org/10.1007/978-3-319-92997-2_19)

ECMFA 2018 · `leroy2018operators`

Filtering, comparison and graph extraction provide a precedent for deriving several views of a trace. Compare this with emitting new labeled steps and tracing a grouped sequence to its members.

### [Navigating the trace of executable domain specific languages through a trace domain query language](https://doi.org/10.5381/jot.2025.24.2.a8)

JOT / ECMFA 2025 · `ajabri2025tracedql`

TraceDQL lets domain experts query traces from different executable languages. Compare extracting information with producing a behavioral model that another transformation can consume.

### [Visualization, transformation, and analysis of execution traces with the Eclipse TRACE4CPS trace tool](https://doi.org/10.1007/s10009-024-00736-3)

STTT 2024 · `hendriks2024trace`

Eclipse TRACE4CPS combines trace transformation and visualization, especially for performance studies. Use this as a precedent for the overall architecture.

### [Inferring Hierarchical Motifs from Execution Traces](https://doi.org/10.1145/3180155.3180216)

ICSE 2018 · `alimadadi2018motifs`

SABALAN infers recurring execution patterns across traces. Section 6 provides a comparison with explicitly authored sequence rules.

## Additional context from MODELS, MSR and FSE

### [Execution Trace Analysis for a Precise Understanding of Latency Violations](https://doi.org/10.1109/MODELS50736.2021.00021)

MODELS 2021 · `zoor2021latency`

A model transformation builds a dependency graph to help explain latency violations. Relevant to model-guided interpretation, with a different application domain.

### [Enriched Event Streams: A General Dataset for Empirical Studies on In-IDE Activities of Software Developers](https://doi.org/10.1145/3196398.3196462)

MSR 2018, Mining Challenge · `proksch2018events`

The authors capture development events together with context. Use this for the historical connection to human developer activity and the value of retaining source details.

### [Reducing Cost of LLM Agents with Trajectory Reduction](https://doi.org/10.1145/3797084)

FSE 2026 · `xiao2026reduction`

AgentDiet reduces the context supplied to an agent during execution. Cite only if discussing how the purpose of a reduction affects which information can safely be discarded.

## Recent arXiv preprints

### [Interpreting Coding Agents Through Their Behavioral Trajectories](https://arxiv.org/abs/2611.17440)

arXiv, November 2026 · `badertdinov2026interpreting`

A rule-based parser assigns common action labels across heterogeneous agents. Compare the annotation audit with Section 8 and discuss how researchers could revise the labels and fields.

### [Agent trajectories as programs: fingerprinting and programming coding-agent behavior](https://arxiv.org/abs/2606.16988)

arXiv, June 2026 · `oderinwale2026programs`

Induces a vocabulary of agent behavior from trajectories. This provides an alternative approach to the introduction’s question of how to choose behavioral categories.

### [Failure as a Process: An Anatomy of CLI Coding Agent Trajectories](https://arxiv.org/abs/2607.09510)

arXiv, revised December 2026 · `zhao2026failure`

Distinguishes the introduction, abandonment of correction and manifestation of an error. This illustrates why a local edit–test–edit pattern alone gives limited evidence about recovery.
