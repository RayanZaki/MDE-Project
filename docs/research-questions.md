# Main research questions

Analyze these questions once the trajectory transformation and visual pattern tools are ready. Compare agent–model configurations on shared tasks and retain links to the recorded events behind each match.

## What do agents do after a failed test on a task both configurations resolve?

Compare how often each configuration reads the file it next edits, edits directly, or takes another observable path after a failed test. For example, compare `TEST(failed) → READ(parser.py) → EDIT(parser.py)` with `TEST(failed) → EDIT(parser.py)`. Keep failures without an observable follow-up visible in the counts.

**Prior work and remaining question.** Borysenko and colleagues already classify the first action after 2,034 failures, including reads and direct edits, and pool failed tests, failed builds, and tool errors in their main recovery table. SWE-agent also reports next-command frequencies after common command sequences. The narrower question here concerns failed tests specifically, whether the read targets the file subsequently edited, and whether configurations differ on the same tasks they both resolve. The reviewed results do not establish that comparison. [Agent-friendly documentation study](https://arxiv.org/html/2608.20195#S4.SS2.SSS3) · [SWE-agent study](https://openreview.net/pdf?id=mXpq6ut8J3)

## What does file identity reveal about repair loops on shared tasks?

Find `EDIT → TEST(failed) → EDIT` in the action model. For those same matches, compare revisiting the same file with switching files. Ask whether retaining file identity changes the comparison between configurations. Report unresolved or ambiguous edit targets as unknown.

**Prior work and remaining question.** Prior studies count modify–test–modify loops, distinguish edits to previously edited files from other edits, and compare file-level behavior on shared tasks. The reviewed work does not report the specific comparison of the files immediately before and after an observed failed test within the same set of repair-loop matches. This question makes the value of the file-aware behavioral model directly measurable. [Confidence vs. Competence](https://doi.org/10.1145/3822603) · [Beyond Resolution Rates](https://arxiv.org/html/2604.02547) · [TraceProbe](https://arxiv.org/html/2607.06184)

## How often do resolved runs end with a product edit after a passing check and no observed retest?

Among resolved runs with an observed passing check, find `TEST(passed) → product edit → termination` cases with no subsequent observed check. Report the eligible run count, and validate that candidate edits change product code.

**Prior work and remaining question.** Soei reports how often code-editing episodes end without an independent check. A separate public empirical analysis directly measures submissions without a test or script after the final product edit, including in the Nebius SWE-agent corpus, and relates this to benchmark resolution. This question conditions specifically on a prior passing check and a resolved run. It is best framed as a focused extension and replication check across configurations. [Soei](https://arxiv.org/abs/2610.39468) · [Public analysis of post-edit verification](https://huggingface.co/blog/serkanpeker/done-claims)

## How do agents gather context and narrow their search before the first source-code edit?

On shared tasks, compare where each configuration starts, how it moves from broad search to files or symbols, and which files it reads before its first product-code edit. For example, one configuration may open and edit the file named in the issue immediately, while another reads a related caller or configuration file before making the same first edit. Consider clues from the issue, search results, code references, and runtime output when the trace records them.

Compare action-only sequences with sequences that retain file identity. Use files changed in the reference patch as one measurable reference point. Review a small set of unchanged files, such as callers and tests, to assess what context they contributed. A read shows which material the agent accessed. Claims about its relevance need evidence from the task or code.

**Prior work and remaining question.** SWE-agent describes broad-to-narrow navigation, Graphectory compares localization phases, and TraceProbe compares file and function selection. The narrower comparison here follows the routes agents take and the context they access before the same first edit on matched tasks. [SWE-agent](https://proceedings.neurips.cc/paper_files/paper/2024/file/5a7c947568c1b1328ccc5230172e1e7c-Paper-Conference.pdf) · [Graphectory](https://arxiv.org/html/2512.02393) · [TraceProbe](https://arxiv.org/html/2607.06184)

## Traceability requirement

Every element emitted by a behavioral transformation retains links to the input element or elements that produced it. A carried-forward element retains its origin. A replacement links to every element in its match, and overlapping replacements may share source elements. When a behavioral model is transformed again, following those links must reach the original unified elements and their raw-event evidence.

For example, a `RepairAttempt(failed)` links to the edit and failed test it replaces. A later `RepeatedRepair` links to both repair attempts, so each original edit and test remains inspectable.

## Evaluation priority

Prioritize the file-identity repair-loop question as a candidate for a distinct empirical finding. The failed-test and first-edit questions examine recovery and context gathering. The question about product edits after a passing check is a replication or demonstration candidate. The literature check is targeted, so it supports these scoped distinctions without establishing exhaustive novelty. Report counts with denominators, inspect representative matches against raw events, and limit conclusions to the tasks and agent–model configurations studied.
