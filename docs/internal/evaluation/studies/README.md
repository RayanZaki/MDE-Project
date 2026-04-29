# Development case studies

From the project root, use the demo Java toolchain, Node.js and Python 3.10+.

```sh
node evaluation/run-studies.mjs
```

The [runner](../run-studies.mjs) reads the development corpus and selects the six development IDs from the manifest. It writes twenty XMI models, fourteen visualization files and a per-run summary under `output/evaluation/development/`. Running it again replaces these generated files. It uses no annotation labels.

## Shared input

[Base](base.behavior) selects actions and preserves tool, command, file and outcome. [Operations](operations.behavior) refines shell commands using the recorded text. A direct Python script invocation is a candidate check. This can include utilities. The rules exclude pytest collection, version and help requests from execution. An absent exit code gives an unknown outcome, including some SWE-agent failures evident in stderr. Directory views can be classified as reads. Unmatched actions keep their place in the sequence.

## Four initial formalisms

| Study | DSL output | View | Additional computation |
|---|---|---|---|
| [Phases](phases.behavior) | One phase per operation. Inspection maps to L, edits to P, checks to V and other activity to G. | [Transition graph](phases.viz) | Collapse consecutive identical phases into a string. |
| [Repairs](repairs.behavior) | FailedLoop for each edit, failed check on that path and edit. SameFileLoop marks the equal-path subset. | [Timeline](repairs.viz) per run | Compare retained edit paths once per FailedLoop. Leave missing or incomparable paths unknown. |
| [Reads](reads.behavior) | ReadPair for adjacent reads and SameFileRead for matching paths. | [Histogram](reads.viz) of same-file counts | Retrieve explicit numeric view ranges from unified arguments and count shared requested lines. |
| [Retries](retries.behavior) | Match the same command after failure, skipping reads, setup and edits. The second outcome distinguishes recovery, continued failure and uncertainty. | [Bar chart](retries.viz) | Recover intervening edit IDs from the original operation sequence. |

The [Python summary](../summarize-studies.py) performs the additional computations. Action IDs are one-based within each run. It checks action counts, operation order and timeline counts. It uses the originating steps for overlapping matches. The two repair labels and the two read labels overlap, so summing either pair would double count.

## Development observations

The baseline produced phases for 267 actions, four repair candidates (all same-file), 12 same-file read pairs and four retries (three recoveries and one continued failure). Of the 12 pairs, five had overlapping explicit ranges, four were disjoint and three lacked usable explicit bounds. These figures are output counts. Agreement with reviewed annotations requires separate scoring.

The phase rules lack the history needed to distinguish test work before and after the first product change. Path equality depends on the unified target and the interpreter's existing Python command handling. The read histogram measures file identity. Requested overlap and successful display are different criteria, and the baseline leaves displayed overlap unclassified. Retry detection depends on recorded exit codes and exact command text. Preserve these initial specifications for comparison with later revisions.

## CS1 phase variants

All variants classify the same ordered operations. Each emits a phase for every action. F1 retains the original [operation mapping](phases.behavior).

[F2](phases-f2.behavior) uses [argument rules](evidence.behavior) to recognize test directories and filenames suggesting tests, reproduction, debugging or verification. It assigns these edits and check executions to verification. Other edits remain patch attempts. The rules also recognize shell script invocations, opening hidden paths, DVC metadata writes and diff inspection. These are heuristics. A shell script may perform setup, for example.

[F3](phases-f3.behavior) uses the same evidence plus a [Python helper](../phase-context.py) in two passes. The first exposes the preceding kind and the linked editor response. The [change rules](changes.behavior) treat a line edit immediately following a test edit as a continuation. A positive editor response for a presumed product edit emits Changed. The second pass records whether Changed occurred earlier in this run, resetting the flag at each trajectory boundary. The [lookup](check-phase.yaml) assigns test work and diff review to localization before this point and verification afterwards. Unconfirmed product attempts and DVC metadata edits receive P without setting the flag.

The helper supplies history because a sequence match can replace several actions. The DSL makes the phase decisions. F3 therefore measures the combined pipeline. A file display is only a proxy for a successful write. No rule compares repository snapshots. Each variant has its own transition view.

## CS2 repair-loop comparisons

The [sequence rule](repairs-sequence.behavior) emits every adjacent EDIT, TEST, EDIT triple. The [failure rule](repairs-failure.behavior) additionally requires a failed check. The [original full rule](repairs.behavior) also requires the check target to equal the first edit path. The scorer compares each prediction with the eligible triples by run and ordered action IDs. It scores the final path classification and retained paths separately for the full rule.

The [synthetic checks](../repair-cases.py) run the full DSL on eight small operation sequences under `output/evaluation/repair-cases/`. They verify loop detection, the same-file marker, the three retained paths and the links to the input actions. A missing final path preserves the loop without a same-file marker. Missing evidence for eligibility produces no match. These checks start from operation models, so they do not test raw log parsing or path resolution. They never enter the development scores.

## CS3 repeated inspection

The [original DSL](reads.behavior) produces adjacent read pairs and the same-file marker (F1). The [range helper](../read_ranges.py) follows each pair to the unified actions and their linked observations. It excludes directory listings, reads numeric view arguments and computes inclusive interval intersections. A shared endpoint contributes one line. The DSL lacks numeric interval arithmetic, so F2 and F3 both use Python.

The [overlap rules](overlaps.behavior) emit ExplicitOverlap (F2) for positive intersections with two explicit numeric ranges. F3 also accepts ranges inferred from numbered editor responses. A SWE-agent file header supplies the navigation path. An open-ended request uses the final numbered line when the response starts at the requested line. The helper leaves clipped or discontinuous displays unresolved. It assumes a contiguous numbered response without a clipping notice represents the full returned window.

F3 emits RequestedOverlap and DisplayedOverlap independently. FailedRequest marks pairs containing a rejected request. Each overlap keeps its shared-line count and links through the range pair to both actions. The [histogram](overlaps.viz) counts only DisplayedOverlap markers. The other markers can overlap and should be counted separately.

Run `python3 evaluation/test_read_ranges.py` for isolated interval and response checks.

## CS4 failure recovery

The base and operation mappings retain the linked observation text as checkOutput. F1 uses only the exit code. [F2](tracebacks.behavior) infers failure for an unknown result when the response starts with a Python traceback and ends with a recognized exception signature. [F3](completions.behavior) also accepts the explicit completion message observed in the logs. Both rules preserve recorded outcomes. Unrecognized output stays unknown. These patterns are specific to the observed tools and may miss other messages.

The runner applies the same [retry rule](retries.behavior) and [bar chart](retries.viz) to each version. The rule accepts reads, setup and edits between attempts. A different test or another operation interrupts the match. The DSL compares stored commands literally. The protocol trims outer whitespace, so differences in leading or trailing spaces can cause a missed match.

The [scorer](../score_retries.py) follows the two matched checks to recover the intervening edit IDs and paths in Python. It checks command text, both outcomes, event labels, source positions and chart counts. It reports all four combinations of retry outcome and intervening edits. [Synthetic sequences](../retry-cases.py) exercise the two combinations absent from development data, conflicting evidence, missing evidence, interruptions and overlapping retries. They run outside the study corpus.
