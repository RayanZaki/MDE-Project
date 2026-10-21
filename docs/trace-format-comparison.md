# Raw trace format comparison: one shared task

Phase 1 note. It reverse-engineers the two raw formats on one task that appears in both datasets and feeds the
first Ecore metamodels in `eclipse/model/`.

## Shared task

**`ShawHahnLab__igseq-57`**: "tree color-coding crashes when exactly one set is defined". The bug is a
`ZeroDivisionError` in `igseq/tree.py:317`, `make_seq_set_colors`.

| | SWE-agent | OpenHands |
|---|---|---|
| fixture | `trajectory_sampling/data/samples_tiny/swe_agent/ShawHahnLab__igseq-57__6cdd8d7683.json` | `trajectory_sampling/data/samples_tiny/openhands/ShawHahnLab__igseq-57__chatcmpl-2d65c7d07e958659950019c91ab75278.json` |
| model | `swe-agent-llama-8b` | Qwen3-Coder-480B-A35B-Instruct (dataset card, not in row) |
| outcome | resolved (`target: true`), `exit_status: "submitted"` | resolved (`resolved: 1`), `exit_status: "submit"` |
| trajectory items | 15 (1 system, 7 user, 7 ai) | 77 (1 system, 1 user, 38 assistant, 37 tool) |
| actions | 7 | 38 tool calls (21 `execute_bash`, 14 `str_replace_editor`, 2 `think`, 1 `finish`) |
| fix | `max(len(seq_sets)-1, 1)`, one-line `edit` | `if len(seq_sets) <= 1` branch via `str_replace` |

Why this task: both agents resolved it, it is the shortest shared pair in the local sample, and the two runs
behave very differently. SWE-agent reproduces the bug and edits right away. OpenHands explores for about 20 actions,
writes a reproduction script, then validates repeatedly. That makes it a good fixture for the metrics *time to first
edit*, *context before edit* and *validation ratio*.

All structural claims below were also checked against the 60 + 60 rows in the local `data/samples/`.

---

## SWE-agent file

### Message types and nesting

```
row
├── instance_id, model_name, target, exit_status, generated_patch, eval_logs   (flat scalars)
└── trajectory: list of items {role, text, system_prompt, cutoff_date, mask}
      [0]  role=system   system_prompt=<tool docs + RESPONSE FORMAT>, text=null, cutoff_date="01.01.2023"
      [1]  role=user     text=<issue + instructions + "(Open file: n/a)\n(Current directory: /igseq)\nbash-$">
      [2]  role=ai       text=<discussion prose> + one ```fenced command```
      [3]  role=user     text=<command output> + state footer "(Open file: …)(Current directory: …)bash-$"
      …    ai / user alternate strictly …
      [14] role=ai       text=… ```submit```            (last item: no observation follows)
```

- The list is flat: there are no tool-call objects. Each item has the same 5 keys, and keys that don't apply are
  `null`.
- Roles are `system` / `user` / `ai`. The `user` role covers both the task prompt (item 1) and every environment
  observation (items 3, 5, …).
- `mask` is a training flag (`true` on `ai` items) and has no behavioral meaning.
- Each action is embedded in free text. The `ai` text is the DISCUSSION followed by exactly one fenced code block
  holding the command (1192 of 1194 `ai` items in the sample; 2 have two fences, and the last one is the command).
  Commands are SWE-agent ACI commands (`open`, `goto`, `scroll_*`, `search_file`, `search_dir`, `find_file`,
  `create`, `edit N:M … end_of_edit`, `submit`) or plain shell (`python`, `pytest`, `rm`, …).
- Observations end with a state footer (open file, cwd) that the parser should strip and keep as attributes.

Action sequence for this task: `[2]` run repro command → `[4]` `find_file "tree.py"` → `[6]` `open igseq/tree.py 317`
→ `[8]` `edit 317:317` → `[10]` re-run repro → `[12]` `rm out.nex` → `[14]` `submit`.

### IDs and timestamps

- Row: `instance_id` only. There is no trajectory or run ID. The fixture file name uses a content hash
  (`6cdd8d7683`) because a task can have several runs (several models).
- Items have **no IDs**. The only identity is the position in the list.
- **No timestamps** in the trajectory. `cutoff_date` on item 0 is the model's knowledge cutoff, not a time.
- `eval_logs` contains wall-clock timestamps from the evaluation harness (`2024-10-20 19:30:47,632 …`), but they
  describe the evaluation run, not the agent's steps.

### Tool call → result linking

- **Positional.** The command in `ai[i]` produces the observation in `user[i+1]`. The order is strictly
  `s, u, (a, u)*, a`, so the final `submit` has no observation.
- There is no exit code. Success or failure has to be inferred from the observation text (tracebacks,
  `Your command ran successfully and did not produce any output.`, …).

### Patch, test output, final status

| what | where |
|---|---|
| patch | `generated_patch` (unified diff with a leading `\n`). Only `igseq/tree.py` changes. |
| in-run test output | Only in `user` observation text after a `python`/`pytest` command. Here the agent never ran the test suite; it only re-ran the repro command (`[10]` → `[11]`). |
| harness test output | `eval_logs`: patch-apply log, test command, then pytest output between `___TESTS_SECTION___` and `___TESTS_SECTION_END___`, then a verdict line (`All tests passed.`). Note: the run shows `2 failed, 11 passed`, but the verdict still says "All tests passed": the 2 failures are live tests outside the graded set. |
| final status | `exit_status` (`submitted`, `submitted (exit_context)`, `submitted_no_patch`, `exit_context`, `early_exit`) plus `target` (bool = resolved) |

---

## OpenHands file

### Message types and nesting

```
row
├── trajectory_id, instance_id, repo, model_patch, exit_status, resolved,
│   gen_tests_correct, pred_passes_gen_tests                                (flat scalars)
├── tools: list of {type:"function", function:{name, description, parameters}}   (5 tool schemas, ~15k chars)
└── trajectory: list of OpenAI chat messages {role, content, name, tool_call_id, tool_calls}
      [0]  role=system      content=<OpenHands system prompt>
      [1]  role=user        content=<uploaded_files> + issue + 8-phase instructions
      [2]  role=assistant   content=<prose, often "">   tool_calls=[{id, type, function:{name, arguments}}]
      [3]  role=tool        content=<result text>       name=<tool name>   tool_call_id=<id from [2]>
      …    assistant / tool alternate …
      [76] role=assistant   content="## Summary\n\n"     tool_calls=[finish(message=…)]   (no tool reply)
```

- Messages nest one level: `assistant.tool_calls[*].function.{name, arguments}`. `arguments` is a **JSON string**
  (kept raw by the sampler) and has to be decoded a second time.
- In this dataset each assistant message has 0 or 1 tool calls (no parallel calls in the 60-row sample), so the
  sequence is effectively `s, u, (a, t)*, a`.
- Tools: `execute_bash`, `str_replace_editor` (sub-command `view` / `create` / `str_replace` / `insert` /
  `undo_edit`), `think`, `task_tracker`, `finish`. The parquet struct unions every tool's parameters, so each schema
  lists the same 12 properties and the unused ones are `null`.
- `execute_bash` results end with a footer
  `[The command completed with exit code N.] [Current working directory: …] [Python interpreter: …]`.
  `str_replace_editor` results have no exit code.

### IDs and timestamps

- Row: `trajectory_id` (`chatcmpl-…`, an LLM completion ID, unique per run), `instance_id`, `repo` (`owner/name`).
- Tool calls: `id` = `chatcmpl-tool-<32 hex>`. Tool messages repeat it in `tool_call_id`. Other messages have no ID,
  only their list position.
- **No timestamps** anywhere in the row (no message times, no eval log).

### Tool call → result linking

- **Explicit, by ID.** `assistant.tool_calls[k].id == tool.tool_call_id`, and `tool.name` repeats the function name.
  In this run, 37 of 38 calls are matched. The unmatched one is the terminal `finish` call. Across the sample there
  are no orphan results, and each row has exactly one dangling call (the final one).
- Exit status of a shell action is parsed from the footer text, e.g. `[16]` pytest → exit 1 (live tests fail without
  `fasttree`/`muscle`), and `[54]`/`[58]`/`[70]` pytest → exit 0.

### Patch, test output, final status

| what | where |
|---|---|
| patch | `model_patch` (unified diff). It includes `igseq/tree.py` **and a new `issue.md`**, so the canonical patch must keep a per-file list and not assume a single file. |
| in-run test output | `tool` messages answering `execute_bash` calls that run `pytest` or ad-hoc scripts (`reproduce_issue.py`, `comprehensive_test.py`, `final_verification.py`). |
| harness test output | **None.** There is no eval log. `gen_tests_correct` / `pred_passes_gen_tests` are nullable doubles (null here) and only give a summary. |
| final status | `exit_status` (`submit`, or e.g. `RuntimeError: Agent reached maximum iteration…`) plus `resolved` (0/1 int). The `finish` call's `message` argument holds the agent's own summary. |

---

## Differences that matter for modeling

| concern | SWE-agent | OpenHands | consequence for the canonical model |
|---|---|---|---|
| unit of record | flat text turns | chat messages with nested tool calls | canonical `Action` + `Observation` steps, built by parsing (SWE) or by unnesting (OH) |
| action encoding | fenced command in free text | structured `function.name` + JSON `arguments` | normalize to `tool` + `rawCommand` + key/value `arguments` + an `ActionKind` classification |
| call → result link | position (`i → i+1`) | ID (`tool_call_id`) | explicit `Action.observation` reference; how it was resolved is recorded in provenance |
| message IDs | none | tool-call IDs only | provenance = (source file, item index, optional raw ID) |
| timestamps | none (only in eval harness) | none | order by step **index**; `Step.timestamp` stays null; time-based metrics fall back to step counts |
| exit codes | none, inferred from text | parsed from `execute_bash` footer | `Observation.exitCode` is optional |
| reasoning | DISCUSSION prose in the same item | `content` of the assistant message, plus `think` tool calls | `Action.thought`; `think` is mapped to `ActionKind::THINK` |
| roles | `system/user/ai` (`user` = task *and* observation) | `system/user/assistant/tool` | `user` items after index 1 in SWE-agent become `Observation`s |
| terminal step | `submit` command, no observation | `finish` tool call, no tool reply | `ActionKind::SUBMIT`, observation absent by design |
| patch | `generated_patch` | `model_patch` (may contain extra files) | `Patch` with per-file `FileChange` |
| evaluation | `eval_logs` with per-test results | none (only summary doubles) | `Evaluation` is optional (0..1) |
| status vocab | `submitted…`, `exit_context`, `early_exit`; `target` bool | `submit`, `RuntimeError…`; `resolved` int | keep raw string + normalized `Termination` enum + `resolved` boolean |
| run identity | none (instance_id + model) | `trajectory_id` | canonical `runId` = `trajectory_id`, or the fixture hash for SWE-agent |
| model | `model_name` column | not in row (dataset card) | `Agent.modelName` set by the transformation, with `modelNameProvenance` OBSERVED (SWE-agent) or INFERRED (OpenHands) |

Design decisions taken for the first metamodels:

1. **Two raw metamodels that mirror the JSON** (`swe_agent_raw.ecore`, `openhands_raw.ecore`). They do no
   interpretation: SWE-agent commands stay in `text`, and OpenHands `arguments` stays a raw string. All parsing
   happens in the raw → canonical transformation, so it can be tested.
2. **One canonical metamodel** (`trajectory.ecore`). A `Trajectory` is an ordered list of `Step`s (`Message`,
   `Action`, `Observation`) linked to a shared `Task`. Every step and every derived artifact (`Patch`,
   `Evaluation`, `Outcome`) carries a `SourceRef` back to the raw item (file + index + optional raw ID).
3. **Timestamps are optional in the canonical model** (`Step.timestamp`, `Trajectory.startedAt/endedAt`, all 0..1).
   Neither current source has them, but other formats may. Ordering always uses `Step.index`; time-based metrics use
   timestamps when present and fall back to step counts otherwise.
4. The **behavioral model** (phases) is out of scope here and will be layered on top of `Step` in Phase 3.
