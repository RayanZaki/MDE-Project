# Development evaluation of the four initial formalisms

We compared the outputs of the [initial transformations](studies/README.md) with the [provisional v2 references](annotations/development-v2/) on six development trajectories from three issues. These cases informed the definitions and the rules. The results measure agreement on those examples. Human review is pending.

## Agreement

| Criterion | Matched | Extra | Missed | Precision | Recall | F1 |
|---|---:|---:|---:|---:|---:|---:|
| Phase per action, micro-average | 212 | 55 | 55 | .794 | .794 | .794 |
| Check invocation and outcome | 53 | 4 | 4 | .930 | .930 | .930 |
| Repair triple and file comparison | 4 | 0 | 0 | 1.000 | 1.000 | 1.000 |
| Same-file rule against requested overlap | 6 | 4 | 3 | .600 | .667 | .632 |
| Same-file rule against displayed overlap | 3 | 7 | 3 | .300 | .500 | .375 |
| Retry outcome and intervening edits | 4 | 0 | 1 | 1.000 | .800 | .889 |

Every event must match the run and ordered action IDs. A wrong label counts as both an extra prediction and a missed reference. Unknown reference cases are excluded for that criterion. A missing system prediction for a known positive counts as a miss. The scorer checks the raw record index and call ID and follows action positions through the base, operation and phase models. The repair and retry comparisons use the [summary calculations](summarize-studies.py). Rows share evidence and should be read separately.

| Agent | Correct phases | Phase macro-F1 | Check and outcome | Repairs | Requested overlap | Displayed overlap | Retries |
|---|---:|---:|---:|---:|---:|---:|---:|
| SWE-agent | 46/63 | .515 | 0/4 | No eligible case | 0/3 | 0/3 | 0/1 |
| OpenHands | 166/204 | .719 | 53/53 | 4/4 | 6/6 | 3/3 | 4/4 |

Fractions show matches over reference positives. They omit extra predictions. All four repairs involved edits to the same test or reproduction script. The data provide no evidence about detecting a file switch or a SWE-agent repair loop.

## What the DSL expresses

**Phases.** The rules assign one of four labels to each action. The reference uses the first confirmed product edit to distinguish diagnosis from verification. The initial rules treat every edit as patching. Of the 37 predicted patches, 16 were annotated as localization and 12 as verification. Macro-F1 across the four phases was .706. The DSL can label operations and match bounded sequences. Tracking an arbitrary preceding product change requires additional state. Python compresses the resulting phase strings.

| Reference / prediction | Localization | Patching | Verification | General |
|---|---:|---:|---:|---:|
| Localization | 137 | 16 | 17 | 3 |
| Patching | 0 | 9 | 0 | 2 |
| Verification | 0 | 12 | 40 | 2 |
| General | 0 | 0 | 0 | 26 |

**Repair.** The DSL can match the three steps, require a failed command and compare known paths for equality. The interpreter resolves some Python targets using the command directory. A second field-level check confirmed all three paths in all four reference loops. A missing equality marker can mean either a switch or an unknown path. The Python summary distinguishes unequal absolute paths and leaves ambiguous comparisons open.

**Repeated inspection.** The DSL identifies adjacent reads of the same known file. It lacks numeric interval comparison. Of 12 predicted pairs, two have uncertain requested overlap and two have uncertain display status. These are excluded separately. Six of ten scorable predictions overlap by request. Only three overlap in displayed code because three requests failed. The three missed overlaps involve SWE-agent navigation commands whose displayed ranges require evidence from the editor output. A separate Python calculation found all five positive overlaps among pairs with two explicit numeric ranges. This restricted calculation says nothing about coverage of inferred ranges.

**Recovery.** The DSL compares command strings and tests both outcomes. Python retrieves the edit IDs skipped between checks. In the SWE-agent fffw run, the original reproduction command and its retry both raised exceptions. The unified records lacked numeric exit codes for these and two other script invocations. The outcome lookup returned unknown for all four. This accounts for the missed retry and the four check disagreements. The distinction between unavailable exit codes and a failed command should be preserved when revising the rules.

## Reproduction

From the repository root, run the following with the demo prerequisites and Python 3.10+.

```sh
node evaluation/run-studies.mjs
python3 evaluation/score-studies.py
```

The [scorer](score-studies.py) writes per-run disagreements, confusion counts, excluded cases and per-agent scores to `output/evaluation/development/scores.json`. It reports undefined metrics as null. Freeze both baseline and revised specifications before scoring the held-out issues. Review the [annotation queue](annotations/evaluation/README.md) first, including the inconsistent treatment of filtered searches.

## CS1 development comparison

We kept the same six trajectories, action order and provisional references for all three [phase mappings](studies/README.md#cs1-phase-variants). A boundary is the position where the predicted phase changes within a run. Boundary F1 measures agreement on these positions independently of the phase names.

| Mapping | SWE-agent | OpenHands | Correct | Accuracy | Macro-F1 | Boundary F1 |
|---|---:|---:|---:|---:|---:|---:|
| F1 operations | 46/63 | 166/204 | 212/267 | 79.4% | .706 | .663 |
| F2 arguments | 53/63 | 178/204 | 231/267 | 86.5% | .873 | .818 |
| F3 arguments and context | 60/63 | 203/204 | 263/267 | 98.5% | .969 | .970 |

F2 identified edits to test files but assigned verification to 29 actions annotated as localization. F3 used the first apparent product change to separate exploratory checks from later verification. It recovered 64 of 65 reference boundaries and introduced three extra boundaries.

Three remaining disagreements arose in the SWE-agent fffw run. The agent created, edited and ran concat_with_fffw.py to reproduce the problem. The filename gave no indication of that purpose. F3 interpreted the writes as patching and the execution as verification. In the OpenHands CherryPy run, F3 treated a Python import check as inspection while the reference classified it as setup.

F2 runs entirely in the DSL. F3 adds a Python context pass before each of two DSL transformations. These scores describe agreement on development data used to revise the rules. They do not establish performance on unseen issues.

## CS2 repair-loop eligibility

We evaluated three [rules](studies/README.md#cs2-repair-loop-comparisons) on the same six runs. A prediction had to identify the three actions of an eligible loop in order. This comparison measures loop detection. The baseline table above also checks the final file classification.

| Rule | Correct | Extra | Missed | Precision | Recall | F1 |
|---|---:|---:|---:|---:|---:|---:|
| Edit, test, edit | 4 | 5 | 0 | .444 | 1.000 | .615 |
| Also require failure | 4 | 0 | 0 | 1.000 | 1.000 | 1.000 |
| Also require the first edit and test to target the same file | 4 | 0 | 0 | 1.000 | 1.000 | 1.000 |

Five of the nine triples contained successful checks. In all four remaining triples, the failed command targeted the first edited file. These runs therefore provide no evidence about the added value of checking the target. We retain that condition because the research question concerns a check on the edited file.

All four eligible loops came from OpenHands runs and returned to the same file. The development sample cannot establish how reliably the rule detects file switches or support a comparison between agents. We separately test a switch, a return, an unrelated target, a successful command, an unavailable outcome and each of the three missing paths using synthetic inputs. These cases are excluded from the table.

## CS3 repeated inspection

We compared [three mappings](studies/README.md#cs3-repeated-inspection) on 30 adjacent file-read pairs. Of these, 26 had known requested overlap and 28 had known display status. We scored each criterion separately. F1 and F2 use the same prediction for both criteria. F3 distinguishes requests from responses.

| Mapping | Requested precision | Recall | F1 | Displayed precision | Recall | F1 |
|---|---:|---:|---:|---:|---:|---:|
| F1 same file | .600 | .667 | .632 | .300 | .500 | .375 |
| F2 explicit request ranges | 1.000 | .556 | .714 | .600 | .500 | .545 |
| F3 request and response evidence | 1.000 | 1.000 | 1.000 | 1.000 | 1.000 | 1.000 |

F2 detected five of nine requested overlaps. The four missed pairs involved three editor navigation sequences and one open-ended request. F3 recovered the missing bounds from numbered responses and matched the reference counts for all nine requested overlaps and all six displayed overlaps. Six pairs contained a failed request. Three of those pairs had overlapping requests.

For example, in the OpenHands DVC run, the agent requested lines 70–77 and then 70–76. The requests shared seven lines. The editor rejected the first request because the file ended at line 76, so the pair provides no evidence that the agent saw those lines twice.

The DSL identifies adjacent reads and selects the overlap markers. Python extracts ranges and computes intersections for F2 and F3. The results measure agreement with provisional annotations on the development runs. They depend on the editor response formats observed in those runs.

## CS4 recovery after a failed check

We held the retry pattern fixed and varied [how the DSL determines check outcomes](studies/README.md#cs4-failure-recovery). Each retry must match the reference check IDs, ordered intervening edit IDs and recovery label. We also compared the retained command, both outcomes and edit paths.

| Evidence | Correct check outcomes | Unknown outcomes | Matched retries | Precision | Recall | F1 |
|---|---:|---:|---:|---:|---:|---:|
| F1 exit code | 53/57 | 4 | 4/5 | 1.000 | .800 | .889 |
| F2 plus traceback | 56/57 | 1 | 5/5 | 1.000 | 1.000 | 1.000 |
| F3 plus completion message | 57/57 | 0 | 5/5 | 1.000 | 1.000 | 1.000 |

In the SWE-agent fffw run, two invocations of the same reproduction script lacked exit codes. The first raised a module import error. After a setup step, the second raised an attribute error. F2 identified a retry that still failed, even though the error changed. F3 resolved the outcome of a separate successful script execution. This added no retry.

| Retry outcome | With intervening edits | Without intervening edits |
|---|---:|---:|
| Recovered | 3 | 0 |
| Still failing | 0 | 2 |

Both revised mappings matched the retained fields and the per-agent chart counts for all five retries. Python recovered edit IDs and paths between the two matched checks. The DSL classified the check outcomes and matched retries. These five examples cannot establish that editing caused recovery. The output patterns were developed on these runs and still require evaluation on unseen issues.
