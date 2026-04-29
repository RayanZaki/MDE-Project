# Trajectory Workbench evaluation

The study asks which behaviors researchers can express in the DSL, how closely the resulting models match independent annotations, and whether revising rules improves agreement. The [development annotations and review guide](annotations/README.md) cover the six development runs. The [reference protocol](protocol.md) incorporates the three approved decisions. The [held-out annotation guide](annotations/evaluation/README.md) covers 14 runs and links to provisional references. See the [development results](development-results.md) for baseline scores, the CS1–CS4 comparisons and expressiveness. The [held-out report](held-out/README.md) covers all frozen variants. Human review of the provisional labels is pending.

## Four case studies

| Study | What to identify | Evidence to retain |
|---|---|---|
| Problem-solving phases | Localization, patching, verification and general activity | Ordered actions, phase boundaries and run lengths |
| Repair strategies | Whether an edit after a failed test returns to the same file | Both edit paths, test target and outcome |
| Repeated inspection | Whether consecutive reads share lines | File paths and inclusive line ranges |
| Failure recovery | Whether the same check succeeds on retry | Command identities, both outcomes and intervening edits |

## Reproduce the held-out evaluation

Run `node evaluation/run-studies.mjs --held-out` followed by `python3 evaluation/score-studies.py --held-out`. Both check the [frozen files](held-out-lock.json). Results go to `output/evaluation/evaluation/`. The [original results](held-out/) are retained separately.

## Run the development studies

Run `node evaluation/run-studies.mjs` from the repository root. The [study guide](studies/README.md) describes the DSL transformations, views and additional calculations. Then run `python3 evaluation/score-studies.py` to measure agreement with the development references. Generated models and results go to `output/evaluation/development/`. See `scores.json` for the four baselines, `phase-comparison.json` for CS1 phase sequences, errors and boundary scores, `repair-comparison.json` for CS2 eligibility by rule, `read-comparison.json` for CS3 requested and displayed overlaps, and `retry-comparison.json` for CS4 outcomes, retry events and intervening edits. Synthetic repair and retry checks run separately.

### Fixed development set

Every baseline and refinement uses the same six runs from CherryPy 1578, DVC 3729 and fffw 68 (267 actions). The runner and scorer check the [baseline snapshot](dataset/development-lock.json) before processing. It pins the run metadata, raw trajectories, annotation packets, unified corpus, protocol and v2 reference labels. The check also rejects overlap with evaluation issues or run IDs. The transformation receives only the development corpus. If a reference correction is necessary, document it and recompute all versions against the same revised snapshot.

## Selected trajectories

Each issue has one SWE-agent run and one OpenHands run. All four studies use the same sample. The [manifest](dataset/manifest.json) links each run ID to its issue, model, source file and action count. The [selection notes](dataset/README.md) document the sampling decisions and limitations.

| Split | Paired issues | Trajectories | Actions | Inputs | Unified model |
|---|---:|---:|---:|---|---|
| Development | 3 | 6 | 267 | [Packets](dataset/annotation-inputs/development/) | [XMI](dataset/development/corpus.xmi) |
| Held-out evaluation | 7 | 14 | 503 | [Packets](dataset/annotation-inputs/evaluation/) | [XMI](dataset/evaluation/corpus.xmi) |

For a manifest entry, the original JSON is at `dataset/<split>/<file>`. The corresponding annotation packet is at `dataset/annotation-inputs/<split>/<run_id>.json`. Each packet preserves the ordered raw trajectory and includes only the identifiers needed to associate it with the run.

## Annotation workflow for replication

1. Start with the [annotation protocol](protocol.md) and one development packet per independent session. Give the annotator only those two inputs. Keep the rules, model outputs, manifest and other annotations outside the session.
2. Review uncertain cases, rare matches and a sample of positive and negative examples. Preserve original annotations and record corrections with reasons.
3. Use development cases to revise the definitions and transformations. Freeze the protocol and all rule versions before opening the held-out packets.
4. Apply the same protocol to the held-out runs. Compare all rule versions with the reviewed references. Report results by case study and agent family, including missing evidence and unsupported requirements.

## Reproduce the original DVC pilot

The [pilot report](pilot.md) covers two runs of DVC issue 3729. The [runner](evaluate-transforms.mjs) reads the demo [corpus](../workbench/corpus.xmi) and calls the [Python scorer](score-transforms.py). The scorer contains reference labels specific to those two runs and checks the corpus checksum.

With the [demo prerequisites](../README.md) and Python 3.10 or newer, run this command from the repository root.

```sh
node evaluation/evaluate-transforms.mjs
```

The runner prints discrepancies, the synthetic retry check and agreement totals. A successful exit means scoring completed. The pilot currently reports agreement on 87 of 88 action labels with outcomes and 80 of 88 phase labels. The pilot scores apply only to the two development runs.
