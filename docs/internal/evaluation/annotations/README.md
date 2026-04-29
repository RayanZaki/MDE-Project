# Development annotations

Use [version 2](development-v2/) with the [frozen reference protocol](../protocol.md). The researcher approved the three interpretation choices below. Individual records still await human review. These counts describe six development runs. The 14 held-out runs are reserved for evaluation.

| Decision | Change from the first pass |
|---|---|
| Compare paths with recorded working directories | Four failed checks now qualify as same-file repairs. The original paths and literal decisions remain available. All four involve scripts created during the run. |
| Separate requested and displayed overlap | Of 30 adjacent read pairs, nine have overlapping requested or inferred ranges. Six show overlapping code and three include a rejected request. Across all 30 pairs, six include a failed request, 16 display disjoint code and two remain uncertain. |
| Include reproduction scripts | Three additional script executions count as checks. The 57 checks comprise 27 project tests, 19 reproduction scripts and 11 other generated tests. |

The additional checks are SWE-agent fffw action 28 (a standalone concatenation example) and OpenHands fffw actions 25 and 28 (a metadata diagnostic). The latter adds an edit–check–edit window at 27–29. Its command succeeded. Of nine windows, five succeed and four fail. The retry counts and phase boundaries are unchanged. No eligible switch occurred in these development runs.

Version 2 uses the first pass as its starting point. Codex applied the approved policies and checked all action windows against the revised operation labels. The field label in study 3 describes requested overlap, including bounds inferred from output. Filter on explicit_ranges for explicit requests only. The field display_label describes observed overlap. For study 2, literal_label preserves the string comparison.

## Original pass

Six provisional AI-assisted references, pending human review. Each [development](development/) filename matches a [raw packet](../dataset/annotation-inputs/development/). Action IDs start at 1. Source indices start at 0 within the packet's trajectory array. Phase strings use ordinary digits for run lengths.

### Original review questions

1. **Paths.** In [DVC](development/chatcmpl-d991c11159f8d04d9d79abac3fe494fc.json), actions 50–52 create an absolute path ending in test_comprehensive.py, execute the script by relative name after changing directories, then edit that absolute path. The literal comparison excludes it. Resolving the explicit working directory identifies the same file. [fffw](development/chatcmpl-4551978034f83e7d2f527be73c4ce8c8.json) contains the same situation at 19–21, 29–31 and 53–55. I recommend resolving relative targets only with an explicit, unambiguous working directory and retaining both original strings. Keep the literal results for comparison.
2. **Requested versus displayed lines.** DVC 31–32 and 37–38 include rejected ranges. [CherryPy](development/chatcmpl-b508c26f5f8b0c340801d6a17d938e39.json) 19–20 also includes a rejected request. Count these for attempted overlap and exclude failed reads when measuring successful display. Check the one-line overlaps in DVC 18–19 and CherryPy 32–33. Review all bounds marked displayed, including [SWE-agent scrolling](development/564ee7fb37.json).
3. **Test scope and phase boundaries.** Review whether [fffw reproduction scripts](development/1817f08fbc.json) count as checks. The two tracebacks at 3 and 5 establish failure without explicit exit codes. Check whether [pipeline.dvc](development/b870550ae4.json) is product configuration or a reproduction artifact. The provisional boundary is its creation.
4. **Retries.** Inspect the three recoveries at OpenHands fffw 30–32 and 54–57 and DVC 51–53. Compare the continuing failures at SWE-agent fffw 3–5 and OpenHands DVC 43–45. All three recoveries involved an intervening edit. Also examine a negative, such as the changed pytest command in OpenHands fffw 44–45.

### Coverage before review

| Study | Development counts |
|---|---|
| Phases | 267 actions in 71 consecutive phase blocks |
| Repair | 8 triples, 4 successful commands and 4 failed commands with path aliases. No eligible triples under literal matching |
| Repeated reads | 30 pairs, 9 overlaps (5 with two explicit ranges), 17 disjoint or different-file pairs, 4 uncertain |
| Recovery | 17 failed checks, 3 recovered, 2 still failing, 12 without a qualifying retry |

These are candidate labels. They describe the selected runs and provide no estimate of DSL accuracy. The initial selection screen included directory views and other coarse matches. These counts apply the narrower file-read definition.

### Provenance and review procedure

Codex (GPT-6.3 Astra) used the [study protocol](protocol-v1.md), inspected raw commands and selected observation excerpts, and assigned operation and phase labels by run. Local scripts extracted source references, parsed outcomes and ranges, and derived candidate windows. Prior conversation included DVC pilot predictions and rules. This development pass is AI-assisted and unblinded. No human review or independent second pass has occurred.

The annotations treat explicit directory listings as navigation, standalone search commands as other operations, test discovery as inspection, and a recorded traceback as evidence of command failure. Compound shell commands stay together. A command exit code describes the shell invocation. Review any interpretation of a compound command before attributing an outcome to a particular subcommand.

Preserve these files as the first pass. Record corrections separately with run ID, action IDs, original label, revised label, evidence and rationale. Freeze definitions after review. For held-out annotation, use fresh sessions with only the protocol and one raw packet each. Keep the pilot results, these annotations and predictions outside those sessions.
