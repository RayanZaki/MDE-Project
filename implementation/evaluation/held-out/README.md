# Held-out evaluation

The [frozen pipeline](../held-out-lock.json) processed 503 actions in 14 runs on seven paired issues. The six development runs cover different issues and repositories. The lock records SHA-256 fingerprints of 98 files, including specifications, interpreter source, helpers, scorers, the protocol, the held-out corpus, raw logs, annotation packets and reference labels. No rules or labels were changed after the freeze.

The [references](../annotations/evaluation/) are single-pass AI annotations awaiting human review. Aggregate annotation results and review priorities were available before the freeze. The split measures generalization to different trajectories under these conditions. It was not a blind study. Agent family and language model vary together.

## Comparison across variants

| Measure | F1 baseline | F2 | F3 |
|---|---:|---:|---:|
| CS1 phase accuracy | 72.4% | 78.3% | 90.1% |
| CS1 phase macro-F1 | .676 | .775 | .860 |
| CS1 boundary F1 | .586 | .699 | .771 |
| CS2 eligible triple F1 | .370 | 1.000 | 1.000 |
| CS3 requested overlap F1 | .378 | .267 | 1.000 |
| CS3 displayed overlap F1 | .235 | .222 | 1.000 |
| CS4 check and outcome F1 | .892 | .917 | .917 |
| CS4 retry event F1 | .833 | .769 | .769 |

Variant names are local to each [case study](../README.md). The scores pool runs. Unknown reference labels are excluded separately for each criterion. Event matching uses the run and ordered action IDs. A wrong label on a known event counts as an extra prediction and a missed reference.

## CS1 phase mapping

The operation, argument and context mappings correctly classified 364, 394 and 453 actions respectively. The context mapping recovered 121 of 126 phase boundaries and introduced 67 extra boundaries. Of 50 incorrect labels, 25 assigned general activity to localization steps. Python supplies previous-step and history information for the context mapping.

| Agent | Actions | Operation macro-F1 | Argument macro-F1 | Context macro-F1 |
|---|---:|---:|---:|---:|
| SWE-agent | 107 | .728 | .724 | .848 |
| OpenHands | 396 | .642 | .781 | .849 |

[Phase sequences, confusion counts and boundary errors](phase-comparison.json)

## CS2 repair loops

The sequence rule returned 22 triples. Requiring failure eliminated all 17 false positives. Requiring a matching target made no further difference. The full rule recovered four returns to the same file and one switch. All three retained paths agreed for each match. The 14 timeline views selected the expected action IDs.

All five matches were OpenHands script edits, four on a single issue in microdf. No eligible SWE-agent triple was annotated. A comparison of same-file proportions between agents is therefore unavailable. The sample provides no evidence that checking the target improves detection beyond requiring failure.

[Eligibility by rule](repair-comparison.json) and [path and label checks](scores.json)

## CS3 repeated inspection

The pipeline recovered 48 of 69 annotated adjacent read pairs. It recovered all 24 SWE-agent pairs and 24 of 45 OpenHands pairs. Each missed pair included an operation classified as search. Of these 21 pairs, 17 had unknown requested overlap and four were disjoint.

The same-file rule found seven of 26 requested overlaps. Explicit ranges alone found four. Using Python to extract numbered responses and intersect ranges recovered all 26 requested overlaps and all 23 displayed overlaps, including the exact shared-line counts. SWE-agent accounted for 19 of each. OpenHands accounted for seven requested and four displayed overlaps. The scorer excluded 18 unknown request labels and 17 unknown display labels. Only four of seven failed-request pairs were identified. Perfect positive overlap scores therefore coexist with incomplete pair coverage.

[Per-pair predictions, shared-line counts and errors](read-comparison.json)

## CS4 failure recovery

Of 123 reference checks, one had an unknown outcome. Traceback recognition increased exact check-and-outcome matches from 107 to 110. The completion rule added no matches. Seven retries had known outcomes and one was uncertain. All variants correctly identified three recoveries and two continued failures in OpenHands, each with intervening edits. The retained commands, outcomes, edit IDs and paths agreed for these five matches.

Both missed retries came from the SWE-agent Fairlearn run. The reference records two continued failures, one without an edit and one with three edits. Warnings preceded the tracebacks, while the frozen rule required a traceback at the start of the response. F2 and F3 recognized the first pair but emitted an unknown result. Under exact scoring this adds one false positive and leaves the reference event missed. The second pair went undetected. The improved check score thus coincided with lower retry F1.

[Retry events, retained fields and per-agent chart counts](retry-comparison.json)

## Reproduction

From the project root, run the following commands with the demo prerequisites.

```sh
node evaluation/run-studies.mjs --held-out
python3 evaluation/score-studies.py --held-out
```

Generated models, views and scores go to `output/evaluation/evaluation/`. The five JSON reports here preserve the first scored results. The runner and scorer check the frozen inputs before processing. Preserve this snapshot when testing future changes. Run the commands without the flag to reproduce the development comparison.
