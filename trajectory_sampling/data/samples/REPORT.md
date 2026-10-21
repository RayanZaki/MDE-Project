# REPORT

Generated 2026-10-08T21:31:09 by `sample_trajectories.py`.

# Step 1 - dataset inspection

## SWE-agent - `nebius/SWE-agent-trajectories`

- Revision: `68195a1450865274106246d0d0296a1d6807b88e`
- Parquet files: 12 (train-00000-of-00012.parquet, train-00001-of-00012.parquet, ...)
- Rows: **80,036** (dataset card says 80,036; matches)

### Schema (top-level fields; nested structs abbreviated)

| field | type |
|---|---|
| instance_id | `string` |
| model_name | `string` |
| target | `bool` |
| trajectory | `list<struct<cutoff_date: string, mask: bool, role: string, system_prompt: string, text: string>>` |
| exit_status | `string` |
| generated_patch | `string` |
| eval_logs | `string` |

All expected fields are present; no extra fields.

### Labels and exit status

Success label `target` raw values: `False`: 66,647, `True`: 13,389

`exit_status`: 9 distinct values

| exit_status | count | share | resolved |
|---|---|---|---|
| submitted | 51,087 | 63.8% | 12,672 |
| submitted (exit_context) | 21,026 | 26.3% | 712 |
| exit_context | 3,568 | 4.5% | 0 |
| early_exit | 3,176 | 4.0% | 0 |
| submitted_no_patch | 1,066 | 1.3% | 0 |
| submitted (exit_format) | 80 | 0.1% | 5 |
| exit_format | 20 | 0.0% | 0 |
| submitted (exit_cost) | 10 | 0.0% | 0 |
| exit_cost | 3 | 0.0% | 0 |

Distinct `model_name` values: **3**

| model_name | rows | resolved | resolve rate |
|---|---|---|---|
| swe-agent-llama-405b | 1,191 | 308 | 25.9% |
| swe-agent-llama-70b | 74,792 | 12,467 | 16.7% |
| swe-agent-llama-8b | 4,053 | 614 | 15.1% |

### Distributions

| what | min | median | p90 | max | mean |
|---|---|---|---|---|---|
| trajectory items (all) | 2 | 35 | 101 | 817 | 54 |
| trajectory items (resolved) | 7 | 25 | 53 | 483 | 31 |
| trajectory items (unresolved) | 2 | 39 | 109 | 817 | 58 |
| generated_patch chars (all) | 0 | 809 | 2,765 | 1,862,250 | 2,882 |
| generated_patch chars (non-empty only) | 68 | 932 | 2,972 | 1,862,250 | 3,269 |
| eval_logs chars (non-null) | 284 | 3,504 | 12,323 | 16,776,579 | 6,795 |

- trajectories with 0 items: 0
- patch null: 9,294; patch null or whitespace-only: 9,478
- eval_logs null: 9,397; eval_logs > 1,000,000 chars: 1; > 100,000 chars: 171
- `n_items` = length of the `trajectory` list (SWE-agent: includes the system-prompt item; OpenHands: all messages incl. tool messages)

- distinct instance_ids: 3,591
- distinct repos: 1,276 (NO repo field in this dataset; derived from instance_id `owner__repo-<n>` and used only as a sampling key, never written into rows; the dataset card's comparison table reports 1,202 repos, so treat the derived count as approximate)

## OpenHands - `nebius/SWE-rebench-openhands-trajectories`

- Revision: `35455389ab51bf5e2306bfd436ef72d0f98bf882`
- Parquet files: 1 (trajectories.parquet)
- Rows: **67,074** (dataset card says 67,074; matches)

### Schema (top-level fields; nested structs abbreviated)

| field | type |
|---|---|
| trajectory_id | `string` |
| instance_id | `string` |
| repo | `string` |
| trajectory | `list<struct<content: string, name: string, role: string, tool_call_id: string, tool_calls: list<struct<function: struct<2 fields>, id: string, type: string>>>>` |
| tools | `list<struct<function: struct<description: string, name: string, parameters: struct<4 fields>>, type: string>>` |
| model_patch | `string` |
| exit_status | `string` |
| resolved | `int64` |
| gen_tests_correct | `double` |
| pred_passes_gen_tests | `double` |

**Schema differences vs. expected fields:**

- expected `pred_passes_gen_test` is MISSING; closest actual field: `pred_passes_gen_tests` (using the actual name)
- unexpected extra field `tools` (kept in saved rows)
- unexpected extra field `pred_passes_gen_tests` (kept in saved rows)

Notes: `gen_tests_correct` / `pred_passes_gen_tests` are nullable **double**, not int as the card says; `tools` is the per-row tool schema list (about 15k chars per row, not in the card's field table). No per-row model column: model = Qwen3-Coder-480B-A35B-Instruct (from the dataset card).

### Labels and exit status

Success label `resolved` raw values: `0`: 34,913, `1`: 32,161

`exit_status`: 7 distinct values

| exit_status | count | share | resolved |
|---|---|---|---|
| submit | 60,739 | 90.6% | 31,020 |
| RuntimeError: Agent reached maximum iteration. Current iteration: 100, max iteration: 100 | 6,003 | 8.9% | 1,093 |
| AgentStuckInLoopError: Agent got stuck in a loop | 252 | 0.4% | 20 |
| Timeout: litellm.Timeout: APITimeoutError - Request timed out. Error_str: Request timed out. | 36 | 0.1% | 17 |
| RuntimeError: There was an unexpected error while running the agent: ServiceUnavailableError. You ca | 29 | 0.0% | 7 |
| unknown | 10 | 0.0% | 3 |
| AttributeError: 'str' object has no attribute 'get' | 5 | 0.0% | 1 |

### Distributions

| what | min | median | p90 | max | mean |
|---|---|---|---|---|---|
| trajectory items (all) | 23 | 123 | 195 | 201 | 130 |
| trajectory items (resolved) | 43 | 113 | 167 | 201 | 119 |
| trajectory items (unresolved) | 23 | 135 | 201 | 201 | 139 |
| model_patch chars (all) | 0 | 4,562 | 27,430 | 127,953 | 10,716 |
| model_patch chars (non-empty only) | 154 | 4,574 | 27,443 | 127,953 | 10,725 |

- trajectories with 0 items: 0
- patch null: 0; patch null or whitespace-only: 56
- no eval_logs field in this dataset
- `n_items` = length of the `trajectory` list (SWE-agent: includes the system-prompt item; OpenHands: all messages incl. tool messages)

- distinct instance_ids: 6,306
- distinct repos (`repo` field): 1,823

## Overlap between the two datasets

- instance_ids in SWE-agent: 3,591; in OpenHands: 6,306
- **instance_ids in BOTH: 1,203**
- rows with an overlapping instance_id: SWE-agent 35,181, OpenHands 13,368
- repos in both (SWE-agent repo derived from instance_id): 848

# Step 2 - sampling

## Sampling

Seed: **42**. Parameters: `n=60`, `success_frac=0.5`, `n_long=5`, `n_edge=4`, `max_per_repo=3`, `max_both=15`, `min_items=4`, `exit_diversity=False`, quantiles short<=0.75, long in [0.9, 0.99], `eval_logs_inline_max=100000`.

Revisions: swe_agent=`68195a1450`, openhands=`35455389ab`.

Method: edge cases first (empty trajectory / empty-or-null patch), then shared instance_ids (same task in both datasets), then long trajectories, then short-to-medium rows. Every step balances (success, model), then prefers repos used least so far, and keeps rows with overlapping instance_ids out of non-shared slots.

Length thresholds (n_items of regular rows):

| dataset | short/medium <= | long >= | long <= |
|---|---|---|---|
| SWE-agent | 65 | 99 | 293 |
| OpenHands | 153 | 195 | 201 |

Shared-task slots: SWE-agent 15, OpenHands 15; instance_ids present in **both** samples: 15.

### SWE-agent sample composition (60 rows)

|  |  |
|---|---|
| resolved / unresolved | 30 / 30 |
| by bucket | edge=4, shared=15, long=5, regular=36 |
| by length class | short_medium=55, long=5 |
| by model | swe-agent-llama-8b=22, swe-agent-llama-405b=15, swe-agent-llama-70b=23 |
| in_both=true | 15 |
| selection relaxations | none |
| edge-case shortfall | 0 |

exit_status in sample: `submitted`=44, `submitted (exit_context)`=12, `submitted_no_patch`=2, `exit_context`=1, `early_exit`=1

### OpenHands sample composition (60 rows)

|  |  |
|---|---|
| resolved / unresolved | 30 / 30 |
| by bucket | edge=4, shared=15, long=5, regular=36 |
| by length class | short_medium=55, long=5 |
| by model | Qwen3-Coder-480B-A35B-Instruct=60 |
| in_both=true | 15 |
| selection relaxations | none |
| edge-case shortfall | 0 |

exit_status in sample: `submit`=57, `RuntimeError: Agent reached maximum iteration. Current itera`=3

## Verification

| dataset | check | result | detail |
|---|---|---|---|
| swe_agent | every file parses as JSON | PASS | 60/60 |
| swe_agent | success label present and equals manifest | PASS | 60/60 |
| swe_agent | patch field present | PASS | 60/60 |
| swe_agent | trajectory non-empty (except labelled empty edge cases) | PASS | 60/60 |
| swe_agent | saved fields == all source columns | PASS | 60/60 |
| swe_agent | re-assembled file hash == hash recorded at read time (all files) | PASS | 60/60 |
| swe_agent | 5 random rows: source re-read hash == written hash | PASS | 5/5 |
| swe_agent | count == 60 | PASS | 60 |
| swe_agent | successful == 30 | PASS | 30 |
| swe_agent | unsuccessful == 30 | PASS | 30 |
| swe_agent | every model_name represented | PASS | swe-agent-llama-405b=15, swe-agent-llama-70b=23, swe-agent-llama-8b=22 |
| swe_agent | every model represented among successful rows | PASS | swe-agent-llama-405b=6, swe-agent-llama-70b=12, swe-agent-llama-8b=12 |
| swe_agent | every model represented among unsuccessful rows | PASS | swe-agent-llama-405b=9, swe-agent-llama-70b=11, swe-agent-llama-8b=10 |
| swe_agent | long trajectories (~5) | PASS | 5 |
| swe_agent | edge cases (3-5; asked for 4) | PASS | 4 |
| swe_agent | in_both rows <= 15 | PASS | 15 |
| swe_agent | repos with > 3 rows | PASS | 0 repos over cap; 57 distinct repos |
| openhands | every file parses as JSON | PASS | 60/60 |
| openhands | success label present and equals manifest | PASS | 60/60 |
| openhands | patch field present | PASS | 60/60 |
| openhands | trajectory non-empty (except labelled empty edge cases) | PASS | 60/60 |
| openhands | saved fields == all source columns | PASS | 60/60 |
| openhands | re-assembled file hash == hash recorded at read time (all files) | PASS | 60/60 |
| openhands | tool-call `arguments` still raw strings | PASS | 60/60 |
| openhands | 5 random rows: source re-read hash == written hash | PASS | 5/5 |
| openhands | count == 60 | PASS | 60 |
| openhands | successful == 30 | PASS | 30 |
| openhands | unsuccessful == 30 | PASS | 30 |
| openhands | long trajectories (~5) | PASS | 5 |
| openhands | edge cases (3-5; asked for 4) | PASS | 4 |
| openhands | in_both rows <= 15 | PASS | 15 |
| openhands | repos with > 3 rows | PASS | 0 repos over cap; 58 distinct repos |

**32/32 checks passed.**

`data/samples_tiny` written with 10 short trajectories (committable test fixtures).

