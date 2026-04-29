# Comparing how coding agents fix bugs

## Context and motivation

### Slide 1 — How autonomous coding agents work

**On slide**

**Issue and repository → Choose a tool → Act → Observe the result → … → Submit a patch**

- An autonomous coding agent chooses what to do next from the task and the results of its previous actions. It can search, edit, and run checks over multiple steps. [1]
- SWE-bench gives systems real software issues and uses tests to evaluate the submitted patches, enabling comparisons across systems. [2]

**Say**

“Give an agent a repository and an issue. It can decide which files to inspect, what to edit, and which checks to run. Each result informs what it does next. Eventually it submits a patch. SWE-bench gives different systems a common set of tasks and uses tests to assess whether their patches resolve them.” [1] [2]

**Layout**

Show the issue and repository at the left, a loop around **Choose a tool → Act → Observe**, and **Submit a patch** at the right. Put **SWE-bench evaluates the submitted patch** beneath the output.

### Slide 2 — When a coding agent gets stuck

**On slide**

**A benchmark tells us whether the submission worked.** To understand the run, ask where the agent first ran into trouble and what it tried next.

**Illustrative trace** — Read a file → edit → test fails → reread the file → revise the edit → test passes.

**Say**

“Suppose the first edit fails a test. The agent could retry the same command, read the error, or change its approach. Here it rereads a file, revises its edit, and the test passes. Looking at the steps lets us ask how it recovered. A run can also have many more steps, which makes those patterns hard to spot in a raw log.”

**Layout**

Keep the failed test and the later recovery visible in one row. Use the same trace on the Graphectory and CodeTracer slides.

### Slide 3 — Same bug, two ways of solving it

**On slide**

**Trajectory** — The ordered record of an agent’s actions and the responses they produced during one run. [3]

Both runs of `igseq` issue #57 were marked **resolved**.

- **SWE-agent** — Ran the command from the bug report → opened and edited the file → reran the command.
- **OpenHands** — Read existing tests and code → wrote a script to reproduce the crash → edited the file and checked additional cases.

**Say**

“One agent started with the failing command from the bug report. The other read the code and tests before writing its own script to trigger the crash. Both resolved the issue. A *trajectory* captures that sequence of commands, edits, and outputs. Liu and colleagues used trajectories to compare problem-solving strategies and look for recurring failure patterns.” [3]

**Layout**

Show two horizontal paths leading to the same **Resolved** label. Highlight what each agent did before its first edit to the application code.

**Evidence**

Local demo corpus, `ShawHahnLab__igseq-57`. [SWE-agent run](../workbench/corpus.xmi#L12) · [OpenHands run](../workbench/corpus.xmi#L755)

## Problem framing

### Slide 4 — Graphectory labels steps by their purpose

**On slide**

**What phase of the repair is the agent in?** Graphectory assigns actions labels based on familiar software-repair activities. [3]

**Same illustrative run, shown as a unified trajectory**

`cat parser.py → apply_patch → pytest → cat parser.py → apply_patch → pytest`

Attach the observations **exit code 1** and **exit code 0** to the first and second `pytest` actions, respectively.

**Localization → Patching → Validation → Localization → Patching → Validation**

**Say**

“The top row shows the commands and tool calls recorded as actions. The test outcomes are observations attached to the two `pytest` calls. Graphectory builds a graph of actions and labels them by their role in the repair. The phase sequence, called Langutory in the paper, makes the return from validation to localization easy to see. Both test actions appear as validation in that sequence, even though their observations differ.” [3]

**Layout**

Show commands and tool calls in the upper row, with a compact observation label inside each test card. Align each phase label directly under its action. Use the same color for both occurrences of a phase. The example shows the phase projection of an illustrative run. The full Graphectory graph retains action and structural information.

### Slide 5 — CodeTracer tracks changes in state

**On slide**

**What changed the working state, and where did the failure begin?** CodeTracer builds a hierarchical trace tree. Actions that inspect the current state stay attached to it. Actions that change code or the environment lead to a child state. [6]

**Same illustrative run**

- **State 0 · Original code** — Read the file.
- **State 1 · First edit** — Test fails. Reread the file.
- **State 2 · Revised code** — Test passes.

**Say**

“Read the same run through CodeTracer’s model. The initial read leaves the code unchanged. The first edit creates a new state, and the failed check and reread are evidence under that state. The corrective edit creates another state, where the check passes. CodeTracer uses this tree and execution stages to locate where a failure began and which steps support that diagnosis. In this example the checks are treated as observations.” [6]

**Layout**

Use three state boxes joined by arrows labeled **First edit** and **Corrective edit**. Attach the read and check observations to the corresponding states. The drawing is an illustration of the state-based perspective, independent of any particular CodeTracer run.

### Slide 6 — Why abstractions are hard to reuse

**On slide**

- **Choose what matters.** Decide which phases, states, or details answer the research question. That takes domain judgment.
- **Implement the representation.** Encode the mapping or state reconstruction and build the analysis that uses it.
- **Keep the evidence the question requires.** A phase sequence can show a return to localization while hiding whether the test passed or which file the agent reread.

**Say**

“Each approach answers a different question. There is work in choosing the categories and work in turning them into an analysis you can run. Graphectory’s authors, for example, used human judgment to resolve ambiguous phase labels. Once you pick a representation, details it leaves out can make other patterns invisible. If both checks are labeled Validation, the phase sequence alone cannot tell you how the agent responded to a failed test.” [3] [6]

**Transition to the project goal**

“How can researchers define a new behavioral view without rebuilding the analysis pipeline, and still follow what they see back to the original trace?”

## Project goal

### Slide 7 — Study the same run at different levels

**On slide**

**Behavior** — What the agent does across a run, such as searching for the bug, checking a fix, or returning to edit after a failure.

**Goal** — Let researchers choose the behavioral abstraction that fits each question and trace its results back to the original run.

- **Stages of work** — When was the agent looking for the bug, editing code, or checking the fix?
- **Repair attempts** — What did the agent do after a failed check?
- **Side-by-side runs** — How did two agents approach the same bug?

**Say**

“Start from one shared trajectory. If I want to study the agent’s strategy, I can label steps as finding the bug, patching, or checking. If I want to study how it recovered, I can focus on tests and group edits into repair attempts. I can come back to that same run with another question and follow each result back to its original commands and outputs.”

**Layout**

Show a sequence of raw actions across the top. Under it, show the same actions as a timeline labeled **Find the bug**, **Edit**, and **Check**, with a bracket around **Edit → Failed check → Edit** to show a return to editing. Add a second run below it when introducing the comparison.

## Solution

### Slide 8 — Trajectory Workbench

**On slide**

**A workbench for defining multiple behavioral abstractions of the same trajectory with a small rule language.**

- **Start from one unified trajectory.**
- **Write your own `.behavior` rules.** Label steps by repair phase in one model, or group an edit and its test into a repair attempt in another.
- **Visualize the model that answers your question.** Each derived step links back to its source evidence.

**Say**

“Trajectory Workbench gives researchers a small domain-specific language, or DSL, for defining their own abstractions. I can write one set of rules to label repair phases and another to group edits and tests into repair attempts. Both analyses can start from the same unified trajectory. When the question changes, I can write a new rule set and choose a visualization for the resulting model.”

**Layout**

Keep the title and one-sentence description above a branching diagram. Separate the behavioral models from the visualizations they feed.

```text
                      ┌─ Phase rules ───→ Repair phases ──→ Phase graph
Unified trajectory ──┤
                      └─ Repair rules ──→ Repair attempts ──→ Repair timeline
```

## Model-driven architecture

### Slide 9 — From agent logs to an interactive view

**On slide**

```text
SWE-agent JSON ── Xtend loader ──→ SWE-agent raw model ──┐
                                                        ├─ Xtend + EMF ──→ Unified corpus
OpenHands JSON ── Xtend loader ──→ OpenHands raw model ──┘                 (corpus.xmi)

Unified corpus ── .behavior ──→ Behavioral model ── .behavior ──→ Refined behavioral model
                                                                             │
                                                                       Compile .viz
                                                                             ↓
Interactive view ←── Render ── Visualization data (.vir.json) ────────────────┘
```

**Say**

“First, an Xtend loader reads each JSON trace into an EMF model that follows that agent’s own metamodel. Then two Xtend transformations use EMF to map those separate models into one unified corpus of actions and outputs. From there, the researcher writes behavior rules to label actions or group them into patterns, and chooses what to visualize. For example, the workbench can show what usually follows a patch and link each transition back to the steps behind it.”

**Layout**

Use two lanes for the raw logs and keep them separate through loading. Label the raw model boxes with their metamodels, `swe_agent_raw.ecore` and `openhands_raw.ecore`. Merge the lanes at the unified corpus, which conforms to `trajectory.ecore`. Put the researcher-authored `.behavior` and `.viz` files above their arrows. End with a small graph showing **Patch → Verify**.

**Presenter note**

The first arrow is text-to-model. `RawLoader.xtend` creates in-memory EMF models from JSON. The second arrow is model-to-model. `SweAgentTransform.xtend` and `OpenHandsTransform.xtend` build the shared model, and `Main.xtend` validates it and saves it as `corpus.xmi`. [Raw loader](../eclipse/src/mde/trajectory/RawLoader.xtend) · [Xtend pipeline](../eclipse/src/mde/trajectory/Pipeline.xtend) · [Model transformations](transformation-definition.md#11-implementation)

In the phase-flow example, the behavior rules build `tool-phases.xmi` and refine it through `command-phases.xmi` into `phases.xmi`. The declaration `phase-flow.viz` then produces `phase-flow.vir.json`, which contains the graph data and evidence. [Phase mapping stages](graphectory-demo.md#2-action--phase-mapping) · [Visualization declaration](../workbench/visualizations/phase-flow.viz)

### Slide 10 — Load each log into its own raw model

**On slide**

```mermaid
classDiagram
    direction LR
    SweAgentRun "1" *-- "0..*" TrajectoryItem : trajectory
    TrajectoryItem <|-- SystemItem
    TrajectoryItem <|-- UserItem
    TrajectoryItem <|-- AiItem
    class TrajectoryItem {
        <<abstract>>
        +int index
    }
    class AiItem {
        +String text
    }
    class UserItem {
        +String text
    }

    OpenHandsRun "1" *-- "0..*" ChatMessage : trajectory
    ChatMessage "1" *-- "0..*" ToolCall : toolCalls
    class ChatMessage {
        +ChatRole role
        +String content
        +String toolCallId
    }
    class ToolCall {
        +String id
        +String functionName
        +String arguments
    }
```

**Say**

“The Xtend loader reads each JSON file and creates EMF objects using the agent’s own Ecore metamodel. A SWE-agent command is embedded in the text of a trajectory item. In OpenHands, a tool call is a separate object nested inside a chat message. At this stage, we keep those differences so the next transformation can handle each format correctly.”

**Layout**

Put two small JSON excerpts next to these simplified class structures. Highlight the SWE-agent text field and the OpenHands tool call ID. [Xtend loader](../eclipse/src/mde/trajectory/RawLoader.xtend) · [SWE-agent metamodel](../eclipse/model/swe_agent_raw.ecore) · [OpenHands metamodel](../eclipse/model/openhands_raw.ecore)

### Slide 11 — Transform both raw models into a unified corpus

**On slide**

```mermaid
---
config:
  class:
    hideEmptyMembersBox: true
    nodeSpacing: 10
    rankSpacing: 20
    diagramPadding: 4
    padding: 4
---
classDiagram
    direction TB
    Corpus *-- "*" Agent : agents
    Corpus *-- "*" Task : tasks
    Corpus *-- "*" Trajectory : trajectories
    Agent "1" <-- Trajectory : agent
    Task "1" -- "*" Trajectory : task / trajectories
    Trajectory *-- "*" Step : ordered steps
    Trajectory *-- "0..1" Patch : patch
    Trajectory *-- "1" Outcome : outcome
    Step <|-- Message
    Step <|-- Action
    Step <|-- Observation
    Action "1" -- "0..1" Observation : observation / action
    Action *-- "*" Argument : arguments
    Patch *-- "*" FileChange : files
    Trajectory *-- "1" SourceRef : source
    Step *-- "1" SourceRef : source
    Patch *-- "1" SourceRef : source
    Outcome *-- "1" SourceRef : source
    Outcome *-- "0..1" SourceRef : resolvedSource

    class Step {
        <<abstract>>
        +int index
    }
    class Action {
        +String tool
        +String rawCommand
    }
    class Observation {
        +Integer exitCode
    }
    class SourceRef {
        +String file
        +Integer itemIndex
    }
    class Outcome {
        +Boolean resolved
    }
```

**Say**

“The two Xtend transformations create the same types of steps. SWE-agent commands are extracted from fenced text, and an observation is linked by its position after a command. OpenHands tool responses are matched to calls using the tool call ID. Both transformations produce an Action and an Observation in the shared model. Each step carries a reference to where it came from. We save the result as `corpus.xmi`.”

**Layout**

Show one mapping example from each agent feeding into the same **Action → Observation** pair. Keep the step types and source reference in focus. [Unified metamodel](../eclipse/model/trajectory.ecore) · [SWE-agent transformation](../eclipse/src/mde/trajectory/SweAgentTransform.xtend) · [OpenHands transformation](../eclipse/src/mde/trajectory/OpenHandsTransform.xtend)

### Reading the transformation diagrams

Use the same three-column layout on Slides 12–14. The left column is the input, the center is the researcher’s specification, and the right is the output. Dashed arrows point up to mean **conforms to**. A solid arrow across the bottom shows **T**, the transformation applied to the input using the specification.

Introduce the levels from the bottom up. **M1** contains the actual models and the parsed specification. **M2** defines their structure. **M3** defines how those metamodels are expressed. In the diagram, **MM₁** and **MM₂** are the input and output types, and **MM_T** defines the structure of the transformation specification.

### Slide 12 — Apply behavior rules to unified steps

**On slide**

```text
M3 (MMM)                             Ecore
                       ↗               ↑                 ↖
M2 (metamodels)   MM₁ Unified       MM_T DSL metamodel  MM₂ Behavioral
                    ↑                  ↑                   ↑
M1 (models)       M₁ corpus.xmi     M_T parsed          M₂ classify.xmi
                                         classify.behavior
                    └───── T: apply classification rules ───→┘
```

**Rule type and scheduling** — FRule-like rules apply to all matches in the input. The engine scans the trajectory in order and tries the rules in declaration order at each position. [5]

**Say**

“Start at the bottom with a model that records commands and outputs. Above it, the unified metamodel defines what an action and an observation are. The researcher writes rules in a domain-specific language, or DSL. Xtext parses the `.behavior` file into the specification model in the middle. The workbench runs those rules and produces a behavioral model with steps such as EDIT or TEST, with fields such as the test outcome. Ecore describes the structure of all three metamodels on this slide.” [4]

**Presenter note**

`Behavior.xtext` defines what researchers can write and tells Xtext to infer the DSL metamodel, **MM_T**. The parsed rule file is **M_T**. Both `.behavior` and `.viz` use the same inferred Ecore package, with `Transformation` and `Visualization` as the two declaration types. [Xtext grammar](../eclipse/mde.trajectory.behavior/src/mde/trajectory/behavior/Behavior.xtext) · [Unified metamodel](../eclipse/model/trajectory.ecore) · [Classification rules](../examples/behavior/classify.behavior)

In MoTif terminology, an FRule applies to the matches in its match set, and an SRule keeps applying and searching for matches until none remain. In Trajectory Workbench, every rule matches the same selected input sequence for that pass. Overlapping matches can both emit steps, and results starting at the same position follow declaration order. [MoTif scheduling terminology](https://atompm.readthedocs.io/en/latest/modelling_transformation.html#the-motif-scheduling-language) · [Rule evaluator](../eclipse/mde.trajectory.behavior/src/mde/trajectory/behavior/BehaviorRunner.java#L186)

**Metamodel inset**

Zoom into **MM_T** and show how a rule is structured.

```mermaid
classDiagram
    direction TB
    Transformation *-- "0..*" Mapping : mappings
    Transformation *-- "1..*" Rule : rules
    Rule *-- "1..*" Binding : pattern (ordered)
    Rule *-- "0..*" Condition : conditions
    Rule *-- "1" Value : kind to emit
    Rule *-- "0..*" Assignment : fields
    class Transformation {
        +Source source
        +String inputFile
        +String[] selected
    }
    class Rule {
        +String name
        +String[] ignored
    }
    class Mapping {
        +String name
        +String file
    }
    class Binding {
        +String kind
        +String alias
    }
    class Condition {
        +Operator operator
    }
    class Assignment {
        +String name
    }
```

**Implementation example**

`BehaviorRunner` reads the parsed rules, selects steps from each input trajectory, matches the rules, and saves the result as XMI. Show an `execute_bash` call whose command matches `pytest`. A lookup uses the recorded exit code to emit a `TEST` step with an outcome such as `passed`, `failed`, or `unknown`. [Implementation](../eclipse/mde.trajectory.behavior/src/mde/trajectory/behavior/BehaviorRunner.java) · [Test outcome mapping](../examples/behavior/test-outcomes.yaml)

### Slide 13 — Refine one behavioral model into another

**On slide**

```text
M3 (MMM)                             Ecore
                       ↗               ↑                 ↖
M2 (metamodels)   MM₁ Behavioral    MM_T DSL metamodel  MM₂ Behavioral
                    ↑                  ↑                   ↑
M1 (models)       M₁ classify.xmi   M_T parsed          M₂ repair.xmi
                                         repair.behavior
                    └────── T: group edits and tests ──────→┘
```

**Say**

“We can apply more rules to a behavioral model. Here, a rule takes an EDIT followed by a TEST and represents them as one repair attempt. The new step keeps the edited file, the test outcome, and links to the two steps that produced it. Both models use the same behavioral metamodel. It defines the shape of a behavioral step, and the rule supplies the kind, such as EDIT or RepairAttempt.” [Behavioral metamodel](../eclipse/model/behavior.ecore) · [Repair rule](../examples/behavior/repair.behavior)

**Visual example**

`Edit parser.py → Failed test` becomes **Repair attempt · parser.py · failed**. Use the same color for MM₁ and MM₂ to show they are the same metamodel.

**Between transformations** — The input declaration sets the dependency. `repair.behavior` reads the output of `classify.behavior`, so classification runs first. [Repair rule](../examples/behavior/repair.behavior)

**Metamodel inset**

```mermaid
classDiagram
    direction TB
    BehaviorCorpus "1" *-- "0..*" BehaviorTrajectory : trajectories
    BehaviorTrajectory "1" *-- "0..*" BehaviorStep : steps (ordered)
    BehaviorStep "1" *-- "0..*" Field : fields
    BehaviorTrajectory --> "1" EObject : origin
    BehaviorStep --> "1..*" EObject : origins
    BehaviorStep --> "0..*" EObject : matched (ordered)
    class BehaviorStep {
        +String kind
        +String rule
    }
    class Field {
        +String name
        +String value
    }
```

Point to `kind` to explain how the same metamodel represents both `EDIT` and `RepairAttempt`. Point to `matched` to show how the repair attempt identifies its edit and test in order. [Behavioral metamodel](../eclipse/model/behavior.ecore)

### Slide 14 — Compile a visualization declaration

**On slide**

```text
M3 (MMM)                    Ecore                         JSON Schema 2020-12
                       ↗               ↖                        ↑
M2 (metamodels)   MM₁ Behavioral    MM_T DSL metamodel  MM₂ Visualization schema
                    ↑                  ↑                        ↑
M1 (models)       M₁ phases.xmi     M_T parsed          M₂ phase-flow.vir.json
                                         phase-flow.viz
                    └──── T: compile the visualization ──────→┘
```

**Say**

“The researcher writes `transitions * by kind` in the visualization declaration. The compiler reads the labeled steps in `phases.xmi`, counts adjacent pairs within each run, and groups them by kind. It produces graph data with a count and evidence for each edge.”

**Output schema inset**

Show the graph portion of the visualization intermediate representation (VIR).

```mermaid
classDiagram
    direction TB
    VirDocument *-- "1..*" GraphView : views
    GraphView *-- "0..*" GraphNode : nodes
    GraphView *-- "0..*" GraphEdge : edges
    GraphEdge *-- "1..*" Occurrence : occurrences
    GraphNode *-- "1..*" EvidenceRef : evidence
    Occurrence *-- "1" EvidenceRef : from
    Occurrence *-- "1" EvidenceRef : to
    class VirDocument {
        +String schemaVersion
        +Object declaration
        +Object[] sources
    }
    class GraphNode {
        +String id
        +String label
        +int count
    }
    class GraphEdge {
        +String from
        +String to
        +int count
        +int outgoing
        +number probability
    }
    class EvidenceRef {
        +String uri
        +String fragment
        +String trajectory
    }
```

This excerpt shows the graph view. The schema supports other view types as well.

**MM₂** is the JSON Schema for that output. [Phase-flow declaration](../workbench/visualizations/phase-flow.viz) · [Transition compiler](../eclipse/mde.trajectory.behavior/src/mde/trajectory/behavior/TransitionCompiler.java) · [VIR schema](../eclipse/model/visualization.schema.json)

### Slide 15 — Render the view and inspect the evidence

**On slide**

```text
VIR graph data → Workbench graph → Select the “Patch → Verify” edge → Inspect source steps
```

**Say**

“The workbench sends the compiled data to the browser. The renderer draws the nodes and edges. When a researcher selects Patch → Verify, the evidence panel shows the pairs of steps behind that edge. In the saved phase-flow example there are 56 such pairs, about 62% of the transitions leaving Patch.”

**Layout**

Show a screenshot of the graph with **Patch → Verify** selected and the evidence panel open. Draw one pointer from the edge to an example pair in the panel. [Workbench renderer](../viewer/visualization.js) · [Saved phase-flow data](../output/graphectory/phase-flow.vir.json)

## Live demo

Switch to Trajectory Workbench. Show one behavior rule, preview the phase graph, and open the evidence behind an edge. Use a timeline to inspect one run around a failed check. [Demo walkthrough](tool-demo-walkthrough.md)

## After the demo

### Slide 16 — What can researchers use it for?

**On slide**

- **Investigate a failure.** What did the agent try after a check failed?
- **Compare approaches to the same bug.** What did each agent inspect before its first code edit?
- **Repeat an analysis on another set of runs.** Apply the same behavior rules and visualization declaration, then inspect the evidence behind the results.

**Say**

“A researcher can start with one run and inspect the commands around a failure. Then they can apply the same rules to both agents’ runs of a shared task. The phase-flow demo is an example of reusing an analysis from the literature on our own corpus.” [3] · [Demo analysis](graphectory-demo.md)

### Slide 17 — Limitations

**On slide**

- **What the logs record.** The demo has no timestamps, and its SWE-agent logs have no recorded exit codes. We count steps and can observe exit-code-based failures only for OpenHands.
- **What the rules can express.** Phase labels depend on the researcher’s rules. The current DSL can match local sequences but cannot ask whether an edit has already happened anywhere earlier in the run.
- **What the sample supports.** The demo covers 12 runs on six shared tasks. The agents also use different language models, so observed differences describe these configurations on these tasks.

**Say**

“A gap in the log affects what we can conclude. For example, a run with an unknown test outcome belongs in the unknown category. And if we change the rules for what counts as checking a fix, the phase counts can change. Those details matter when we compare runs.” [Demo corpus and caveats](graphectory-demo.md#8-caveats) · [DSL limits](graphectory-demo.md#7-what-the-dsl-cannot-express)

### Slide 18 — Future work

**On slide**

1. **Validate the behavior rules.** Hand-label a small set of runs and check the detected steps and patterns against the original logs.
2. **Capture more context.** Let rules use earlier events in the run and retain comparable file and test-outcome evidence across agents.
3. **Study repair loops on shared tasks.** After a failed test, how often does the agent edit the same file again, and how often does it switch files?

**Say**

“The next study would take a pattern we can explain on a slide, an edit followed by a failed test and another edit, and check whether the two edits target the same file. We would report which runs have enough evidence for that comparison and inspect representative matches by hand.” [Planned research questions](research-questions.md)

## References

- [1] Yang et al. (2024). *SWE-agent: Agent-Computer Interfaces Enable Automated Software Engineering*. NeurIPS. [Paper](https://papers.neurips.cc/paper_files/paper/2024/hash/5a7c947568c1b1328ccc5230172e1e7c-Abstract-Conference.html)
- [2] Jimenez et al. (2024). *SWE-bench: Can Language Models Resolve Real-World GitHub Issues?* ICLR. [Paper](https://arxiv.org/html/2310.06770)
- [3] Liu et al. (2026). *Process-Centric Analysis of Agentic Software Systems*. OOPSLA. [Paper, §§2.3 and 3.3–3.4](https://arxiv.org/html/2512.02393)
- [4] Eclipse Xtext documentation. *The Grammar Language*. [EPackage declarations and Ecore model inference](https://eclipse.dev/Xtext/documentation/301_grammarlanguage.html#epackage-declarations)
- [5] AToMPM documentation. *Modelling a Model Transformation*. [The MoTif Scheduling Language](https://atompm.readthedocs.io/en/latest/modelling_transformation.html#the-motif-scheduling-language)
- [6] Li et al. (2026). *CodeTracer: Towards Traceable Agent States*. arXiv preprint. [Paper, §3.1](https://arxiv.org/html/2604.11641#S3.SS1)
