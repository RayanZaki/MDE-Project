# Does the behavioral DSL capture the intended analysis?

The paired DVC pilot found that **the rules identified all five edit–test attempts, but only four of seven reported repeated views had demonstrably overlapping line ranges**. The gap matters when interpreting a reread as wasted effort. The same file can contain several distinct regions of interest.

## Evaluation 1 — expressiveness

Can an analyst specify the intended behavioral output using the [transformation grammar](../eclipse/mde.trajectory.behavior/src/mde/trajectory/behavior/Behavior.xtext), YAML and any finite chain of transformations? The unit is one goal drawn from the [research questions](../docs/research-questions.md) or [Graphectory demo](../docs/graphectory-demo.md). We assess construction of the behavioral model. Comparing agent populations and charting results are separate tasks.

**Exact** requires a direct encoding of the stated condition for the specified inputs. **Approximate** means a useful substitute loses a distinction, with a case that exposes the loss. **Unsupported** means no faithful output or useful substitute for that operation was identified. We exclude external preprocessing, enumerating the observed run IDs and modifying the engine. Ratings describe available language features. Existing rules can still implement an expressible goal incorrectly.

| Intended output | Rating | Evidence or limiting case |
|---|---|---|
| Map a known tool vocabulary to labels with a fallback | Exact | [Tool phases](../workbench/files/tool-phases.behavior) uses an exact YAML lookup and default. |
| Recognize a test invocation by its actual purpose across shell commands | Approximate | [Classification](../examples/behavior/classify.behavior) matches command text. A test runner can list tests without executing them. |
| Pair each edit with an immediately following test and retain the outcome | Exact | [Repair](../examples/behavior/repair.behavior) binds adjacent steps and copies the test result. |
| Find edit–failed test–edit and mark known identical paths | Exact | [Repair loops](../examples/behavior/repair-loops.behavior) emits each triple with both paths and a separate equality marker. Missing paths cannot satisfy equality. |
| Assign every loop one of same, switched or unknown | Approximate | Both paths survive, but general field inequality and explicit missing-value tests are absent. Absence of the equality marker alone conflates switched and unknown. |
| Classify test work relative to the first product patch | Approximate | [Phase mapping](../workbench/files/phases.yaml) uses fixed labels. The same test before and after an arbitrary history receives the same phase. |
| Find failed checks with a positive decimal exit code | Exact | [Detectors](../workbench/files/detectors.behavior) matches the outcome on Verify steps. Missing codes remain unobserved. |
| Detect an immediate patch after such a failure | Exact | The backtrack rule binds Verify then Patch with a failure condition. |
| Detect a consecutive retry of the same check that also fails, ignoring reads and setup | Exact | Compare commands and require both outcomes to match `"[1-9][0-9]*"`. The saved rule omits the second condition. |
| Detect repeated reads of overlapping line ranges | Approximate | File equality cannot distinguish disjoint ranges. The variable-length arguments list holds the ranges. |
| Identify the last product edit after a passing check with no later check before termination | Unsupported | An adjacent pair cannot establish absence across an arbitrary suffix. There is no end-of-run assertion or general negative lookahead over steps. |
| Split a shell pipeline into an ordered step per subcommand | Unsupported | A rule emits one step per match and cannot iterate over a variable number of command fragments. |

**Six exact, four approximate, two unsupported** across these 12 selected goals. These are design judgments with examples, not a percentage of all possible user requests. The last two ratings concern the current implementation and are open to counterexamples.

## Evaluation 2 — semantic accuracy

We selected the two runs of `iterative__dvc-3729` because they cover different trace formats, repeated file views, failed checks and a retry. SWE-agent `b870550ae4` has 19 actions and OpenHands `chatcmpl-d991c11159f8d04d9d79abac3fe494fc` has 69. This is a purposive sample. The task serves to test transformations regardless of resolution status.

The assistant applied the reference decisions below to the unified inputs, using commands, paths, arguments and observations as evidence. The assistant had seen the rules and demo summaries and recorded the expected outputs separately before scoring. These expected outputs serve as the reference for the specified tasks. Action numbers start at one within each run and exclude messages and observations. [Unified inputs](../workbench/corpus.xmi) · [Reference annotations](score-transforms.py)

### Reference decisions

- **Actions.** Label editor writes EDIT, explicit open/view attempts READ, and test suite or named test script executions TEST. Other actions remain Action. Collection alone does not execute tests. A nonzero command exit means a failed check, including selection errors. It does not establish a failed assertion. Missing codes do not count as failures.
- **Phases.** Classify by attempted operation. Inspection and navigation are Localize, workspace writes are Patch, and project checks are Verify. Setup, thinking and termination are General. Apply the contextual exception in the mapping comments. Test creation, editing and execution are Localize before the first product patch (OpenHands 48) and Verify afterwards. Listing tests is inspection. SWE-agent pipeline execution is a project check and DVC stage writes are workspace changes.
- **Events.** Use adjacent actions for attempts, loops and direct edits after failure, including edits to tests. Compare explicit file paths literally. A retry requires identical failing commands separated only by reads or setup. Score failure events against executed checks independently of contextual phase labels.
- **Views.** Compare two definitions on the same predictions. The file criterion requires consecutive views of the same known file. The stricter criterion also requires two explicit inclusive ranges sharing at least one line. An unbounded request supplies insufficient evidence under this convention. This measures requested ranges, not what the agent actually saw.

### Scoring and results

Follow XMI origins through the chain to the ordered unified action positions. For labels require the expected class at that position, plus the outcome for TEST. For events require the exact ordered action tuple, plus the attempt outcome or both loop paths where applicable. Count duplicates separately. Precision is matches divided by predictions, recall is matches divided by reference events. Exact agreement requires the entire ordered sequence for that row to agree within a run, including empty sequences.

| Output | Matches / predicted / reference | Precision | Recall | Exact runs |
|---|---:|---:|---:|---:|
| Action labels and test outcomes | 87 / 88 / 88 | 98.9% | 98.9% | 1/2 |
| Contextual phases | 80 / 88 / 88 | 90.9% | 90.9% | 1/2 |
| Edit–test attempts | 5 / 5 / 5 | 100% | 100% | 2/2 |
| Failed checks | 7 / 7 / 7 | 100% | 100% | 2/2 |
| Immediate edit after failure | 1 / 1 / 1 | 100% | 100% | 2/2 |
| Failed retries | 1 / 1 / 1 | 100% | 100% | 2/2 |
| Repair loops with both paths | 1 / 1 / 1 | 100% | 100% | 2/2 |
| Same-file loop markers | 1 / 1 / 1 | 100% | 100% | 2/2 |
| Repeated views by file | 7 / 7 / 7 | 100% | 100% | 2/2 |
| Repeated views by explicit overlap | 4 / 7 / 4 | 57.1% | 100% | 1/2 |

Both label streams preserved all 88 action positions in order and reached unified actions with source filenames. This check does not validate the raw event contents or every observation link. All positive event examples came from OpenHands. The SWE-agent run contributed empty event sequences. The rows share evidence and should not be pooled.

### Where the interpretation changes the result

- OpenHands 62 ran `pytest ... --collect-only | head -20`. It received TEST/passed and Verify. This is the sole action error and one phase error.
- The other seven phase disagreements concern pre-patch tests or test creation (6, 42, 43, 45) and post-patch test writes (50, 52, 67). The current fixed mapping treats writes as Patch and runs as Verify.
- Actions 50–52 created, ran and edited `test_comprehensive.py`. The loop is a same-file test repair. It provides no evidence of a product-code repair or a file switch.
- Views 25–26 requested lines 120–135 and 220–240. Views 29–30 also requested disjoint ranges. Views 17–18 lack an explicit first range. Counting that unbounded request as a whole-file view would raise precision to 5/7 (71.4%). Views 18–19 share only line 650.
- The real retry at 43 and 45 failed twice. A separate synthetic probe supplied identical Verify commands with exits 1 then 0. The saved rule emitted **one unresolved retry where zero were expected**. Add a failure condition on the second outcome to distinguish recovery. The probe is excluded from the real-trace table.

### Reproduction and limits

From the repository root run `node evaluation/evaluate-transforms.mjs` with the demo Java dependencies and Python 3.10+. The runner builds fresh models in a temporary directory, prints disagreements and totals, then removes the temporary outputs. It leaves the saved rules and models intact. The scorer checks the corpus hash to prevent accidental ordinal drift. A successful command means scoring completed, even when discrepancies were found.

This pilot supports local pattern matching on the observed examples. The results cover one task pair, and the sample contains no repair loops with switched or missing edit paths. Additional task pairs would extend coverage to those cases. The reported scores measure agreement with the expected outputs for the defined tasks.
