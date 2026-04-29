# Held-out reference annotations

These provisional labels cover seven paired issues. The researcher has yet to review individual records. Keep this first pass intact and record adjudications with run ID, action IDs, original value, revised value, evidence and reason. Review the queue below before comparing DSL outputs.

## Method

Each run went to a fresh Codex session (GPT-6.3 Astra, one pass per run) with the [frozen protocol](../../protocol.md), one [raw packet](../../dataset/annotation-inputs/evaluation/), and a command listing and indexed rows derived from that packet. Sessions had no prior conversation, development predictions or other annotators' labels. No held-out DSL predictions were supplied. The coordinator had seen the development pilot and the aggregate sampling screen. This is single-pass AI annotation with shared processing. There is no inter-rater agreement estimate.

The annotators classified operations, phases, setup actions, check types and the first confirmed product change, and supplied evidence and overrides. The coordinator attached source references, derived paths, ranges and outcomes from the records, and computed phase blocks and candidate sequences. Counts below are reference candidates, not transformation accuracy. Raw trajectory indices are zero-based. Action IDs start at one. The phase string uses ordinary digits for counts. For a failed check with no eligible retry, the record identifies the interruption or the next distinct command.

The [annotator instructions](instructions.txt) record the common task. The first three sessions (OpenHands fairlearn, sqlfluff and pyupgrade) received the same labeling schema directly, without the final reminder about failed writes and missing numeric codes.

## Review priorities

- Inspect all positive repairs and retries. Check whether a change of file represents a change of strategy. Creating a diagnostic script can also explain a switch.
- Some annotators counted filtered grep output as a read while others assigned it to search. Review both interpretations across runs. The development pass treated standalone searches as other operations. Preserve the initial labels when making corrections.
- Check scripts that reported internal errors despite a zero process exit, pipeline exit codes, and SQL lint commands used as reproduction checks. A failed invocation alone gives no evidence of a failed assertion.
- Check clipped outputs, inferred ranges and missing paths. The per-run review_notes fields contain the individual decisions. Requested overlap and displayed overlap have separate labels.

## Provisional counts

- 503 actions across 140 phase blocks. Of 123 check commands, 33 failed and one lacks a result.
- 22 edit–check–edit windows yielded four same-file and one different-file match. All five came from OpenHands, four from microdf alone. All five began with edits to scripts used for checking.
- 69 adjacent read pairs yielded 26 requested overlaps, 25 disjoint pairs and 18 uncertain pairs. Of 11 pairs with two explicit ranges, four overlap. For displayed code there were 23 overlaps, 22 disjoint pairs, seven failed requests and 17 uncertain pairs.
- Of 33 failed checks, three recovered, four failed again, 25 had no qualifying retry and one retry has an unknown outcome. The SWE-agent Fairlearn trace ends before the final result.

## Coverage by trajectory

| Issue | Agent | Actions | Checks | Repair triples | Read pairs | Failed checks |
|---|---|---:|---:|---:|---:|---:|
| [PSLmodels__microdf-219](a6aff6d3f6.json) | swe_agent | 17 | 1 | 0 | 9 | 1 |
| [PSLmodels__microdf-219](chatcmpl-728d8aad28efd31255fd8cc2a5563cf7.json) | openhands | 55 | 23 | 11 | 3 | 5 |
| [asottile__pyupgrade-545](2c4b600210.json) | swe_agent | 10 | 2 | 0 | 1 | 0 |
| [asottile__pyupgrade-545](chatcmpl-3031edf528b4929a223d94ae0d621e02.json) | openhands | 64 | 16 | 2 | 9 | 3 |
| [fairlearn__fairlearn-906](c7f6378f49.json) | swe_agent | 22 | 5 | 1 | 4 | 4 |
| [fairlearn__fairlearn-906](chatcmpl-02b773525216f135b07da92fe0adfb32.json) | openhands | 51 | 13 | 2 | 3 | 4 |
| [joke2k__django-environ-329](11980d7d62.json) | swe_agent | 8 | 0 | 0 | 1 | 0 |
| [joke2k__django-environ-329](chatcmpl-4260f338a995b4b62b5f058deffc3394.json) | openhands | 48 | 12 | 0 | 9 | 4 |
| [microsoft__electionguard-python-654](6ca14c52f9.json) | swe_agent | 17 | 3 | 0 | 1 | 1 |
| [microsoft__electionguard-python-654](chatcmpl-ab7a19b4f3630b2ccea88d1cd7f92891.json) | openhands | 51 | 15 | 2 | 10 | 3 |
| [scrapy__scrapy-5118](dee1a23f28.json) | swe_agent | 9 | 0 | 0 | 1 | 0 |
| [scrapy__scrapy-5118](chatcmpl-71fc299e07a7308c70e9ed8bf02aa844.json) | openhands | 68 | 19 | 2 | 1 | 3 |
| [sqlfluff__sqlfluff-4041](c0fc8196f3.json) | swe_agent | 24 | 4 | 1 | 7 | 2 |
| [sqlfluff__sqlfluff-4041](chatcmpl-2e00686e1172547021c6259fa8a501e3.json) | openhands | 59 | 10 | 1 | 10 | 3 |

## Repair and retry matches

- [PSLmodels__microdf-219](chatcmpl-728d8aad28efd31255fd8cc2a5563cf7.json) (openhands), study 2, actions 16, 17, 18 — same_file.
- [PSLmodels__microdf-219](chatcmpl-728d8aad28efd31255fd8cc2a5563cf7.json) (openhands), study 4, actions 17, 18, 19 — still_failing.
- [PSLmodels__microdf-219](chatcmpl-728d8aad28efd31255fd8cc2a5563cf7.json) (openhands), study 2, actions 18, 19, 20 — same_file.
- [PSLmodels__microdf-219](chatcmpl-728d8aad28efd31255fd8cc2a5563cf7.json) (openhands), study 4, actions 19, 20, 21 — recovered.
- [PSLmodels__microdf-219](chatcmpl-728d8aad28efd31255fd8cc2a5563cf7.json) (openhands), study 2, actions 39, 40, 41 — different_file.
- [PSLmodels__microdf-219](chatcmpl-728d8aad28efd31255fd8cc2a5563cf7.json) (openhands), study 2, actions 47, 48, 49 — same_file.
- [PSLmodels__microdf-219](chatcmpl-728d8aad28efd31255fd8cc2a5563cf7.json) (openhands), study 4, actions 48, 49, 50 — recovered.
- [asottile__pyupgrade-545](chatcmpl-3031edf528b4929a223d94ae0d621e02.json) (openhands), study 4, actions 44, 46, 47 — recovered.
- [fairlearn__fairlearn-906](c7f6378f49.json) (swe_agent), study 4, actions 3, 5 — still_failing.
- [fairlearn__fairlearn-906](c7f6378f49.json) (swe_agent), study 4, actions 11, 12, 13, 14, 15 — still_failing.
- [sqlfluff__sqlfluff-4041](chatcmpl-2e00686e1172547021c6259fa8a501e3.json) (openhands), study 2, actions 34, 35, 36 — same_file.
- [sqlfluff__sqlfluff-4041](chatcmpl-2e00686e1172547021c6259fa8a501e3.json) (openhands), study 4, actions 35, 36, 37 — still_failing.

## Uncertain cases and failed views

- [PSLmodels__microdf-219](chatcmpl-728d8aad28efd31255fd8cc2a5563cf7.json) (openhands), study 3, actions 9, 10 — unknown.
- [asottile__pyupgrade-545](chatcmpl-3031edf528b4929a223d94ae0d621e02.json) (openhands), study 3, actions 17, 18 — unknown.
- [asottile__pyupgrade-545](chatcmpl-3031edf528b4929a223d94ae0d621e02.json) (openhands), study 3, actions 18, 19 — unknown.
- [asottile__pyupgrade-545](chatcmpl-3031edf528b4929a223d94ae0d621e02.json) (openhands), study 3, actions 19, 20 — unknown.
- [asottile__pyupgrade-545](chatcmpl-3031edf528b4929a223d94ae0d621e02.json) (openhands), study 3, actions 33, 34 — unknown.
- [asottile__pyupgrade-545](chatcmpl-3031edf528b4929a223d94ae0d621e02.json) (openhands), study 3, actions 39, 40 — no_overlap. A request failed.
- [asottile__pyupgrade-545](chatcmpl-3031edf528b4929a223d94ae0d621e02.json) (openhands), study 3, actions 40, 41 — overlap. A request failed.
- [fairlearn__fairlearn-906](c7f6378f49.json) (swe_agent), study 3, actions 8, 9 — no_overlap. A request failed.
- [fairlearn__fairlearn-906](c7f6378f49.json) (swe_agent), study 4, actions 15, 20, 21, 22 — unknown.
- [fairlearn__fairlearn-906](c7f6378f49.json) (swe_agent), study 3, actions 16, 17 — no_overlap. A request failed.
- [fairlearn__fairlearn-906](chatcmpl-02b773525216f135b07da92fe0adfb32.json) (openhands), study 3, actions 10, 11 — unknown.
- [joke2k__django-environ-329](chatcmpl-4260f338a995b4b62b5f058deffc3394.json) (openhands), study 3, actions 9, 10 — unknown.
- [joke2k__django-environ-329](chatcmpl-4260f338a995b4b62b5f058deffc3394.json) (openhands), study 3, actions 10, 11 — unknown.
- [joke2k__django-environ-329](chatcmpl-4260f338a995b4b62b5f058deffc3394.json) (openhands), study 3, actions 12, 13 — unknown.
- [joke2k__django-environ-329](chatcmpl-4260f338a995b4b62b5f058deffc3394.json) (openhands), study 3, actions 13, 14 — unknown.
- [joke2k__django-environ-329](chatcmpl-4260f338a995b4b62b5f058deffc3394.json) (openhands), study 3, actions 43, 44 — unknown.
- [microsoft__electionguard-python-654](chatcmpl-ab7a19b4f3630b2ccea88d1cd7f92891.json) (openhands), study 3, actions 17, 18 — overlap. A request failed.
- [microsoft__electionguard-python-654](chatcmpl-ab7a19b4f3630b2ccea88d1cd7f92891.json) (openhands), study 3, actions 18, 19 — overlap. A request failed.
- [sqlfluff__sqlfluff-4041](chatcmpl-2e00686e1172547021c6259fa8a501e3.json) (openhands), study 3, actions 15, 16 — unknown.
- [sqlfluff__sqlfluff-4041](chatcmpl-2e00686e1172547021c6259fa8a501e3.json) (openhands), study 3, actions 20, 21 — unknown.
- [sqlfluff__sqlfluff-4041](chatcmpl-2e00686e1172547021c6259fa8a501e3.json) (openhands), study 3, actions 22, 23 — unknown.
- [sqlfluff__sqlfluff-4041](chatcmpl-2e00686e1172547021c6259fa8a501e3.json) (openhands), study 3, actions 23, 24 — unknown.
- [sqlfluff__sqlfluff-4041](chatcmpl-2e00686e1172547021c6259fa8a501e3.json) (openhands), study 3, actions 24, 25 — unknown.
- [sqlfluff__sqlfluff-4041](chatcmpl-2e00686e1172547021c6259fa8a501e3.json) (openhands), study 3, actions 28, 29 — unknown.
- [sqlfluff__sqlfluff-4041](chatcmpl-2e00686e1172547021c6259fa8a501e3.json) (openhands), study 3, actions 29, 30 — unknown.

## Additional review sample

First example of each available category per run.
- [PSLmodels__microdf-219](a6aff6d3f6.json) (swe_agent), actions [6, 7] — overlap.
- [PSLmodels__microdf-219](a6aff6d3f6.json) (swe_agent), actions [7, 8] — no_overlap.
- [PSLmodels__microdf-219](a6aff6d3f6.json) (swe_agent), actions [3] — no_retry.
- [PSLmodels__microdf-219](chatcmpl-728d8aad28efd31255fd8cc2a5563cf7.json) (openhands), actions [14, 15, 16] — excluded.
- [PSLmodels__microdf-219](chatcmpl-728d8aad28efd31255fd8cc2a5563cf7.json) (openhands), actions [8, 9] — no_overlap.
- [PSLmodels__microdf-219](chatcmpl-728d8aad28efd31255fd8cc2a5563cf7.json) (openhands), actions [7] — no_retry.
- [asottile__pyupgrade-545](2c4b600210.json) (swe_agent), actions [5, 6] — overlap.
- [asottile__pyupgrade-545](chatcmpl-3031edf528b4929a223d94ae0d621e02.json) (openhands), actions [35, 36, 37] — excluded.
- [asottile__pyupgrade-545](chatcmpl-3031edf528b4929a223d94ae0d621e02.json) (openhands), actions [40, 41] — overlap.
- [asottile__pyupgrade-545](chatcmpl-3031edf528b4929a223d94ae0d621e02.json) (openhands), actions [4, 5] — no_overlap.
- [asottile__pyupgrade-545](chatcmpl-3031edf528b4929a223d94ae0d621e02.json) (openhands), actions [8] — no_retry.
- [fairlearn__fairlearn-906](c7f6378f49.json) (swe_agent), actions [10, 11, 12] — excluded.
- [fairlearn__fairlearn-906](c7f6378f49.json) (swe_agent), actions [17, 18] — overlap.
- [fairlearn__fairlearn-906](c7f6378f49.json) (swe_agent), actions [8, 9] — no_overlap.
- [fairlearn__fairlearn-906](c7f6378f49.json) (swe_agent), actions [5] — no_retry.
- [fairlearn__fairlearn-906](chatcmpl-02b773525216f135b07da92fe0adfb32.json) (openhands), actions [21, 22, 23] — excluded.
- [fairlearn__fairlearn-906](chatcmpl-02b773525216f135b07da92fe0adfb32.json) (openhands), actions [11, 12] — no_overlap.
- [fairlearn__fairlearn-906](chatcmpl-02b773525216f135b07da92fe0adfb32.json) (openhands), actions [34] — no_retry.
- [joke2k__django-environ-329](11980d7d62.json) (swe_agent), actions [3, 4] — overlap.
- [joke2k__django-environ-329](chatcmpl-4260f338a995b4b62b5f058deffc3394.json) (openhands), actions [11, 12] — overlap.
- [joke2k__django-environ-329](chatcmpl-4260f338a995b4b62b5f058deffc3394.json) (openhands), actions [14, 15] — no_overlap.
- [joke2k__django-environ-329](chatcmpl-4260f338a995b4b62b5f058deffc3394.json) (openhands), actions [6, 7] — no_retry.
- [microsoft__electionguard-python-654](6ca14c52f9.json) (swe_agent), actions [11, 12] — overlap.
- [microsoft__electionguard-python-654](6ca14c52f9.json) (swe_agent), actions [3] — no_retry.
- [microsoft__electionguard-python-654](chatcmpl-ab7a19b4f3630b2ccea88d1cd7f92891.json) (openhands), actions [31, 32, 33] — excluded.
- [microsoft__electionguard-python-654](chatcmpl-ab7a19b4f3630b2ccea88d1cd7f92891.json) (openhands), actions [15, 16] — overlap.
- [microsoft__electionguard-python-654](chatcmpl-ab7a19b4f3630b2ccea88d1cd7f92891.json) (openhands), actions [6, 7] — no_overlap.
- [microsoft__electionguard-python-654](chatcmpl-ab7a19b4f3630b2ccea88d1cd7f92891.json) (openhands), actions [8, 10] — no_retry.
- [scrapy__scrapy-5118](dee1a23f28.json) (swe_agent), actions [3, 4] — overlap.
- [scrapy__scrapy-5118](chatcmpl-71fc299e07a7308c70e9ed8bf02aa844.json) (openhands), actions [16, 17, 18] — excluded.
- [scrapy__scrapy-5118](chatcmpl-71fc299e07a7308c70e9ed8bf02aa844.json) (openhands), actions [29, 30] — no_overlap.
- [scrapy__scrapy-5118](chatcmpl-71fc299e07a7308c70e9ed8bf02aa844.json) (openhands), actions [26, 27, 28] — no_retry.
- [sqlfluff__sqlfluff-4041](c0fc8196f3.json) (swe_agent), actions [16, 17, 18] — excluded.
- [sqlfluff__sqlfluff-4041](c0fc8196f3.json) (swe_agent), actions [6, 7] — overlap.
- [sqlfluff__sqlfluff-4041](c0fc8196f3.json) (swe_agent), actions [3, 4] — no_retry.
- [sqlfluff__sqlfluff-4041](chatcmpl-2e00686e1172547021c6259fa8a501e3.json) (openhands), actions [21, 22] — overlap.
- [sqlfluff__sqlfluff-4041](chatcmpl-2e00686e1172547021c6259fa8a501e3.json) (openhands), actions [3, 4] — no_overlap.
- [sqlfluff__sqlfluff-4041](chatcmpl-2e00686e1172547021c6259fa8a501e3.json) (openhands), actions [37] — no_retry.
