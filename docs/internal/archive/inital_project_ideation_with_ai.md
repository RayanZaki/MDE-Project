#IFT6235 



Below is a revised practical MVP proposal that reflects your decision to remove the first DSL. I also corrected the terminology: the main transformation is trace-to-model (T2M), while transformations between trajectory models are model-to-model (M2M). The second DSL is treated as the central contribution.

Practical MVP Proposal
1. Project title
A Model-Driven DSL for Coding-Agent Trajectory Analysis and Comparison
Alternative title:
From Coding-Agent Execution Traces to Analyzable Behavioral Models
2. Motivation
Coding-agent benchmarks commonly reduce an execution to a binary outcome: whether the final patch passes the tests. This hides important information about how the agent reached that result, including unnecessary exploration, premature editing, repeated failures, inadequate validation, and recovery from mistakes. Recent work has therefore moved toward process-level analysis, trajectory diagnosis, and failure localization. For example, TRAJEVAL decomposes coding-agent trajectories into search, read, and edit stages, while CodeTracer reconstructs state transitions and attempts to localize the earliest failure-critical step.[arxiv][arxiv]
However, these approaches generally provide analysis frameworks or benchmark-specific representations rather than a reusable model-driven abstraction layer. Coding agents also produce heterogeneous traces: tool calls, file reads, shell commands, patches, test results, observations, and termination messages. Their formats differ across agent frameworks, making systematic comparison difficult.
This project proposes a domain-specific language for representing and analyzing coding-agent trajectories at a semantic level. The DSL will abstract away framework-specific logging details while preserving the information needed to interpret, quantify, compare, and diagnose agent behavior.
The project will focus on one principal DSL. A separate trajectory-description DSL will not be developed in the MVP because trajectory serialization is not the primary research contribution. Instead, the project will define a metamodel and an analysis DSL that operates on trajectory models generated from raw execution traces.
3. Central idea
The proposed system follows this pipeline:
\text{Raw execution trace}
\xrightarrow{\mathrm{T2M}}
\text{Canonical trajectory model}
\xrightarrow{\mathrm{M2M}}
\text{Behavioral / analysis model}
\xrightarrow{\mathrm{M2T}}
\text{Metrics, reports, visualizations, or interventions}
The terms are used as follows:
* T2M: trace-to-model transformation from a raw coding-agent execution into a canonical trajectory model.
* M2M: model-to-model transformations that derive behavioral or analysis models from the canonical model.
* M2T: model-to-text transformation that generates reports, metrics, queries, or intervention prompts.
The MVP will concentrate on the first three stages. Intervention generation can be included as an optional extension, but it should not be required for the initial evaluation.
4. Research objective
The objective is to design and implement an MDE-based framework that can:
1. Transform heterogeneous coding-agent traces into a common trajectory model.
2. Abstract low-level tool interactions into semantically meaningful actions and phases.
3. Quantitatively analyze trajectory structure and behavior.
4. Compare trajectories produced by different agents or models on the same task.
5. Preserve traceability from analysis results back to the original execution events.
6. Demonstrate that the model-based representation supports analyses that are difficult to perform reliably on raw logs alone.
A concise research question is:
To what extent can a model-driven intermediate representation support framework-independent analysis and comparison of coding-agent trajectories?
Possible subquestions are:
* Does semantic normalization improve cross-agent comparison?
* Which trajectory abstraction level best supports quantitative analysis?
* Can the model identify process patterns such as premature editing, repetition, insufficient validation, and recovery?
* Does traceability improve the interpretability of derived metrics and diagnoses?
* What information is lost during trace-to-model transformation?
5. Scope of the MVP
The MVP will support:
* Two heterogeneous coding-agent trace formats.
* A canonical trajectory metamodel.
* A trace-to-model transformation for each supported format.
* A second DSL for declaring trajectory analyses.
* A small library of quantitative metrics.
* A limited set of behavioral pattern detectors.
* Pairwise and aggregate trajectory comparison.
* Provenance links between abstract model elements and raw trace events.
* Generated analysis reports.
The MVP will not attempt to:
* Build a general-purpose agent execution language.
* Represent every possible coding-agent framework.
* Fully reconstruct hidden chain-of-thought.
* Establish definitive causal relationships from observational logs alone.
* Generate a complete runtime control policy.
* Replace task-level correctness benchmarks such as SWE-bench.
This scope keeps the project implementable while leaving room for later extensions.
6. The central DSL
The main DSL will be an analysis DSL, not a second language for manually describing trajectories.
The DSL will allow users to declare:
* Metrics.
* Event patterns.
* Phase constraints.
* Comparisons.
* Filters.
* Failure indicators.
* Evidence requirements.
For example:
analysis CodingAgentTrajectoryAnalysis {

    metric validation_ratio {
        value =
            count(TestStep) / max(1, count(EditStep))
        scope = trajectory
    }

    metric context_before_edit {
        value =
            ratio(EditStep precededBy ContextRetrieval)
        scope = trajectory
    }

    detect repeated_failure_loop {
        pattern =
            EditStep -> TestStep[result = failed]
            -> EditStep -> TestStep[result = failed]
        severity = high
    }

    detect premature_termination {
        condition =
            TerminationStep
            and not exists(TestStep[result = passed])
        severity = medium
    }

    compare trajectories by {
        success_rate
        validation_ratio
        repetition_rate
        time_to_first_edit
        recovery_rate
    }
}
The DSL should not require users to know the original log format. It operates over the canonical trajectory metamodel.
Why the analysis DSL is the priority
A trajectory serialization language would mainly provide another notation for representing events. The analysis DSL provides the stronger research contribution because it defines reusable semantic operators over agent behavior. It can support different input formats while maintaining a stable interface for researchers.
The same analysis could therefore be applied to:
* An OpenHands trajectory.
* An SWE-agent trajectory.
* A custom research prototype.
* A future agent framework.
This is the main value of the MDE approach: the analysis is defined over the model rather than coupled to a particular trace schema.
7. Canonical trajectory metamodel
The canonical metamodel will provide the semantic foundation for the DSL.
A simplified conceptual structure is:
Trajectory
 ├── Task
 ├── Agent
 ├── Step[*]
 ├── Artifact[*]
 ├── TestRun[*]
 ├── Phase[*]
 ├── Annotation[*]
 └── Termination

Step
 ├── ReasoningStep
 ├── ContextRetrieval
 ├── SearchStep
 ├── EditStep
 ├── TestStep
 ├── EnvironmentStep
 └── TerminationStep
Core attributes and relations include:
Step
    index: Integer
    timestamp: DateTime
    status: StepStatus
    sourceEvent: RawEvent

ToolStep
    toolName: String
    arguments: Json
    result: String

ContextRetrieval
    target: Artifact
    granularity: RetrievalGranularity

EditStep
    target: Artifact
    diff: Diff
    semanticEffect: SemanticEffect

TestStep
    command: String
    result: TestResult
    errorClass: ErrorClass
The metamodel should also represent relationships that are not purely sequential:
Step --modifies--> Artifact
Step --observes--> Artifact
Step --verifies--> EditStep
Step --follows--> Step
Step --supports--> Hypothesis
Step --invalidates--> Hypothesis
Step --causes--> Step
Step --recoversFrom--> Failure
The causes relation should initially be treated as an inferred relation with a confidence value, not as unquestionable ground truth.
8. Multi-level abstraction
The model should support at least two levels of abstraction.
Operational level
This represents concrete actions:
ReadFile
SearchRepository
RunShellCommand
ApplyPatch
RunTest
ObserveError
Terminate
Behavioral level
This groups operational actions into semantic phases:
Exploration
ContextUnderstanding
Implementation
Verification
Recovery
Finalization
For example:
ReadFile
SearchRepository
ReadTest
    -> Exploration

ApplyPatch
    -> Implementation

RunTest
    -> Verification
This distinction is essential. Two agents may use different tools but follow the same behavioral pattern. For example, cat, an IDE read operation, and a repository API call can all map to the behavioral action ContextRetrieval.
At the same time, the raw operation must remain available through provenance links.
9. Trace-to-model transformation
The first transformation maps raw execution traces into the canonical model:
T_{\text{raw}} \rightarrow M_{\text{trajectory}}
Example mappings:
Raw tool call:
read_file(path = "src/parser.py")

Canonical model:
ContextRetrieval(
    target = "src/parser.py",
    granularity = file
)
Raw tool call:
bash(command = "pytest tests/test_parser.py")

Canonical model:
TestStep(
    command = "pytest tests/test_parser.py",
    result = passed
)
Raw tool call:
apply_patch(diff = D)

Canonical model:
EditStep(
    diff = D,
    target = affected files
)
Every generated element should retain provenance:
CanonicalStep.sourceEvent = RawEvent#17
This enables an analyst to inspect the original evidence behind a metric or pattern.
Transformation requirements
The T2M transformation should:
* Normalize equivalent actions across frameworks.
* Preserve timestamps and ordering.
* Preserve raw tool arguments and results.
* Extract file and test artifacts where possible.
* Identify edits from patches or workspace differences.
* Classify test outcomes.
* Record parsing uncertainty.
* Produce warnings when information is unavailable.
* Maintain source-to-model traceability.
The transformation should distinguish between:
Observed value
Inferred value
Missing value
For example:
phase = Verification
phaseConfidence = 0.92
phaseSource = inferred
This prevents the system from presenting classifier outputs as direct observations.
10. Model-to-model transformations
The canonical model will be transformed into derived models.
Canonical-to-behavioral transformation
M_{\text{trajectory}} \rightarrow M_{\text{behavior}}
This transformation identifies:
* Phases.
* Phase transitions.
* Repeated patterns.
* Backtracking.
* Recovery episodes.
* Candidate failure points.
For example:
Search -> Read -> Edit -> Test(failed) -> Edit -> Test(passed)
may become:
Exploration -> Implementation -> Verification
                         -> Recovery -> Verification
Behavioral-to-analysis transformation
M_{\text{behavior}} \rightarrow M_{\text{analysis}}
This transformation computes:
* Metrics.
* Pattern occurrences.
* Comparison results.
* Evidence links.
* Confidence scores.
* Warnings.
An analysis result should include both its value and its evidence:
MetricResult {
    name = "context_before_edit"
    value = 0.75
    evidence = [Step#1, Step#2, Step#4, Step#5]
}
This makes the analysis auditable.
11. Initial quantitative operators
The MVP should provide a deliberately small operator library.
Activity metrics
* Number of total steps.
* Number of tool calls.
* Number of search operations.
* Number of edits.
* Number of test executions.
* Number of failed tool calls.
Efficiency metrics
* Tool calls per successful task.
* Tokens or cost per successful task, when available.
* Time to first edit.
* Time to first validation.
* Number of redundant operations.
* Repetition rate.
Process metrics
* Context-retrieval-before-edit ratio.
* Validation-to-edit ratio.
* Failed-test recovery rate.
* Number of backtracking episodes.
* Number of hypothesis revisions.
* Unvalidated edit count.
* Premature termination indicator.
Outcome metrics
* Final task status.
* Test pass rate.
* Patch acceptance.
* Recovery success.
* Termination reason.
These metrics should be interpreted carefully. Recent large-scale studies indicate that trajectory length alone is a poor measure because it is confounded by both agent identity and task difficulty. Structural signals such as reading before editing and validation behavior are more informative than raw length.[arxiv]
12. Behavioral pattern detectors
The MVP should implement a small number of explainable detectors.
Premature editing
EditStep occurs before sufficient ContextRetrieval
This should not be defined by an arbitrary fixed number of reads alone. A later version could use task-specific relevance, but the MVP can begin with transparent heuristics.
Repeated failure loop
Edit -> Test(failed) -> Edit -> Test(failed)
The detector should report:
* Number of repetitions.
* Files repeatedly modified.
* Error classes.
* Whether the agent changed its strategy.
Insufficient validation
EditStep exists
and no relevant TestStep follows
False termination
TerminationStep
and no successful or relevant validation evidence
Out-of-order action
For example:
EditStep occurs before required context retrieval
or:
Dependent tool action occurs before the action that creates its prerequisite
Unproductive exploration
A sequence of retrieval operations that repeatedly targets irrelevant or already inspected artifacts without producing a meaningful state change.
These patterns align with current coding-agent research, which has identified failure-to-act, out-of-order actions, false termination, excessive exploration, and weak validation as important process-level behaviors.[arxiv]
13. Trajectory comparison
The DSL should support comparison at three levels.
Same task, different agents
This is the most important comparison because it controls for task difficulty.
compare AgentA.T42 with AgentB.T42
Same agent, different tasks
This helps analyze task-dependent behavior.
Aggregate comparison
compare agent OpenHands with agent SWEAgent
over tasks [T1..T100]
using metrics [
    validation_ratio,
    repetition_rate,
    recovery_rate,
    tool_efficiency
]
Comparison should include both scalar metrics and structural alignment.
A possible comparison output is:
Dimension	Agent A	Agent B
Context retrieval before edit	0.80	0.20
Edits	2	6
Failed tests	0	3
Recovery rate	Not applicable	0.67
Repetition rate	0.05	0.41
Final outcome	Resolved	Resolved
This demonstrates why two successful trajectories should not automatically be considered equivalent.
14. Evaluation plan
The MVP should be evaluated in four stages.
Representation validity
Test whether the canonical model can represent traces from both supported frameworks without losing essential information.
Measure:
* Parsing success.
* Event coverage.
* Attribute coverage.
* Provenance coverage.
* Number of unsupported or ambiguous events.
Transformation correctness
Manually annotate a sample of raw traces and compare the generated model against the annotations.
Possible metrics:
* Event classification accuracy.
* Phase classification accuracy.
* Test-result extraction accuracy.
* Edit extraction accuracy.
* Provenance precision.
Analysis usefulness
Evaluate whether the DSL metrics and detectors distinguish successful and unsuccessful trajectories.
Use:
* Per-task comparison.
* Cross-agent comparison.
* Correlation with final success.
* Early-prefix prediction as an optional experiment.
* Qualitative inspection of explanations.
Practical utility
Measure:
* Runtime overhead.
* Transformation time.
* Model size.
* Query execution time.
* Effort required to add a new metric.
* Effort required to add a new input trace format.
A particularly relevant baseline is direct analysis over raw logs. The comparison should ask:
Does the model-driven representation make analysis more accurate, reusable, explainable, or easier to extend than framework-specific scripts over raw traces?
15. Dataset and implementation strategy
For the initial implementation:
* Select two agent frameworks with different trace schemas.
* Use a controlled subset of a coding benchmark.
* Run several agents on the same tasks.
* Store complete raw traces, workspace snapshots, diffs, test results, and telemetry.
* Use both successful and failed trajectories.
* Preserve task identity so comparisons control for task difficulty.
The initial dataset does not need to be very large. A realistic MVP could use:
* 50–100 tasks.
* Two agent frameworks.
* Two or three models.
* Multiple runs per task when feasible.
* A manually annotated subset for validation.
The project can later scale toward datasets such as CodeTraceBench or trajectory collections used by TRAJEVAL. CodeTracer specifically emphasizes heterogeneous traces, hierarchical state histories, stage-level supervision, and failure-onset localization, making its design relevant to your future extension.[arxiv]
16. Expected contributions
The MVP should claim contributions at the appropriate level:
1. A domain metamodel for coding-agent trajectories that separates raw observations, canonical actions, behavioral phases, and derived analyses.
2. A trace-to-model transformation approach for normalizing heterogeneous coding-agent execution logs.
3. An analysis DSL for declaratively specifying trajectory metrics, patterns, and comparisons.
4. A provenance mechanism connecting analysis results to raw execution evidence.
5. An empirical evaluation demonstrating cross-framework trajectory analysis and comparison.
6. A set of reusable process indicators for validation, repetition, recovery, premature editing, and termination quality.
The contribution should not initially be presented as a new coding-agent benchmark or a new agent architecture. It is an MDE infrastructure and analysis contribution for coding-agent research.
17. Revised MVP statement
A concise version of the practical MVP is:
The MVP will implement a model-driven framework that transforms heterogeneous coding-agent execution traces into a canonical trajectory model and exposes a DSL for quantitative analysis, behavioral pattern detection, and trajectory comparison. The project will focus on one analysis DSL rather than a separate trajectory-description DSL. The canonical model will represent tools, observations, edits, tests, artifacts, phases, outcomes, and provenance links. Model-to-model transformations will derive behavioral and analysis models, while model-to-text transformations will generate interpretable reports. The MVP will be evaluated on multiple agent frameworks and common coding tasks by measuring representation coverage, transformation accuracy, analysis usefulness, explainability, and extensibility.
18. Recommended positioning
The most defensible positioning is:
An MDE-based semantic intermediate representation and analysis DSL for coding-agent trajectories.
This distinguishes your work from:
* Ordinary log parsers.
* Dashboards that visualize raw traces.
* Benchmarks that only score final patches.
* Agent frameworks that generate trajectories.
* LLM-based evaluators that review trajectories without a formal metamodel.
Your key novelty is the combination of:
\text{semantic abstraction}
+
\text{declarative analysis}
+
\text{cross-framework normalization}
+
\text{traceability}
The second DSL should therefore be the centerpiece. The first DSL can be removed from the MVP, while a future version may add a textual notation only if researchers need to manually create, edit, or synthesize trajectory models.
