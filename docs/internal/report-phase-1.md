# Phase 1: Raw-trace metamodels

This section explains how the two raw-trace metamodels were derived and how far they were checked. The metamodels are
`eclipse/model/swe_agent_raw.ecore` and `eclipse/model/openhands_raw.ecore`. The field-by-field comparison behind them
is in `docs/trace-format-comparison.md`.

## 1. Goal

A raw-trace metamodel describes one agent's log format exactly as stored, with no interpretation. Keeping it this
close to the log has two benefits. Everything that interprets the data (finding the command in a message, decoding
tool-call arguments, matching a call to its result) happens in one place, the raw-to-canonical transformation, where it
can be tested. And a trace that fails to load shows up as a gap in the metamodel and not as a silent error later.

## 2. Sources

| | SWE-agent | OpenHands |
|---|---|---|
| dataset | `nebius/SWE-agent-trajectories` | `nebius/SWE-rebench-openhands-trajectories` |
| rows | 80,036 | 67,074 |
| one row is | one run of one model on one task | one run on one task |
| model | `model_name` column (three Llama sizes) | Qwen3-Coder-480B-A35B-Instruct, stated on the dataset card only |

The two datasets share 1,203 task IDs, so the same task can be compared across agents. Rows were sampled
deterministically (seed 42) by `trajectory_sampling/sample_trajectories.py` and stored unchanged: 60 rows per dataset in
the local sample, and a small committed fixture set in `trajectory_sampling/data/samples_tiny/`.

## 3. Method

1. **Pick one shared task and read both traces by hand.** The task was `ShawHahnLab__igseq-57` (a
   `ZeroDivisionError` fix). Both agents resolved it, and it is the shortest shared pair in the local sample (15 versus 77
   trajectory items). For each file I recorded message types and nesting, IDs and timestamps, how a tool call links to
   its result, and where the patch, test output and final status are stored.
2. **Check that the reading holds beyond one example.** A script counted the same structural properties over all 120
   local rows. This turned the observations into rules, and it exposed the exceptions listed in section 5.
3. **Write one Ecore metamodel per format by hand.** I did not use a JSON discoverer: the schemas are small and
   regular, and two decisions (section 4) are modelling choices a discoverer would not make.
4. **Load every trace as a model and fix what does not fit.** `trajectory_sampling/load_raw_models.py` builds an instance
   of the metamodel for each fixture and reports any JSON key without a matching feature. Section 6 gives the result.

## 4. The metamodels

### SWE-agent (`sweagent`)

```
SweAgentRun ──< trajectory >── TrajectoryItem (abstract: index, mask)
                                 ├─ SystemItem  (systemPrompt, cutoffDate)
                                 ├─ UserItem    (text)
                                 └─ AiItem      (text)
```

`SweAgentRun` holds the row-level fields: `instanceId`, `modelName`, `target`, `exitStatus`, `generatedPatch`,
`evalLogs` (with `evalLogsFile` for the sampler's side file).

- **Item subtypes follow the `role` field** (`system`, `user`, `ai`). The three roles carry different fields in
  the JSON (`system_prompt` and `cutoff_date` appear only on the system item), so subtyping avoids a class full of
  nullable attributes.
- **`index` is an explicit attribute.** Items have no IDs, and position is the only identity the format offers. The
  link from a command to its observation is positional, so the index has to survive in the model.
- **Commands stay inside `AiItem.text`.** The command is a fenced block in free text. Extracting it is a parsing
  decision, so it belongs to the transformation.

### OpenHands (`openhands`)

```
OpenHandsRun ──< tools >────── ToolSpec (type, name, description, parametersJson)
             ──< trajectory >─ ChatMessage (index, role: ChatRole, content, name, toolCallId)
                                  └──< toolCalls >── ToolCall (id, type, functionName, arguments)
```

- **`ChatMessage` is a single class with a `ChatRole` enum** (`system`, `user`, `assistant`, `tool`). All four roles use
  the same five JSON keys, so subclasses would add nothing.
- **`ToolCall.id` is marked as an ID and `ChatMessage.toolCallId` stays a plain string.** The call-to-result link
  is a string match in the data. I did not turn it into an EReference, so the metamodel does not claim a link that
  the data only implies. The transformation resolves it.
- **`arguments` is kept as the raw JSON string.** Decoding it is the transformation's job.
- **`ToolSpec` flattens each tool's parameter schema into `parametersJson`.** In the parquet file every tool lists the
  union of all tools' parameters (12 properties, mostly null), which is an artifact of the storage format. Modelling
  that structure would add detail that carries no information.
- **`resolved` is an integer**, `genTestsCorrect` and `predPassesGenTests` are nullable doubles. These are the
  types the dataset actually uses, not the ones the dataset card documents.

## 5. What the comparison found

| | SWE-agent | OpenHands |
|---|---|---|
| unit | flat text turns | chat messages with nested tool calls |
| item IDs | none | tool-call ID only |
| timestamps | none in the trace | none |
| call → result | by position, item *i* → *i+1* | by ID, `tool_call_id` |
| exit code | none, inferred from text | printed in the shell result footer |
| patch | `generated_patch` | `model_patch` |
| grading output | `eval_logs` (per-test results) | none |
| final status | `exit_status` + `target` (bool) | `exit_status` + `resolved` (0/1) |

Counts over the 120 local rows, which the metamodels had to accommodate:

- SWE-agent: every row has the same item pattern (system, user, then alternating ai and user). Of 1,194 `ai` items,
  1,192 contain one fenced command and 2 contain two. 4 rows have `eval_logs = null`. The `exit_status` vocabulary has
  five values (`submitted`, `submitted (exit_context)`, `submitted_no_patch`, `exit_context`, `early_exit`).
- OpenHands: every assistant message has zero or one tool call (no parallel calls). Every row ends on an assistant
  message whose final call has no result: the `finish` call in the 57 rows that end with `submit`, and an ordinary
  `str_replace_editor` or `execute_bash` call in the 3 rows that end with
  `RuntimeError: Agent reached maximum iteration…`. There are no orphan results.
- In the shared pair, the OpenHands patch also contains an extra file (`issue.md`) that the agent created. Any later
  analysis of "files touched" has to treat the patch as a list of files.

## 6. Validation

`load_raw_models.py` loaded all 120 local rows and all 12 committed fixtures into their metamodels with no unmapped
JSON key and no type or enum error. The check can fail: pyecore rejects a value of the wrong type or an unknown
enum literal on assignment, and a test with a bad `index` and a bad `role` confirmed both are rejected.

So the metamodels cover every field present in the sampled data without any change after the first draft.

## 7. Limitations

- **Coverage is a sample, not the datasets.** 120 rows out of about 147,000. Rare fields or odd rows elsewhere in the
  datasets could still not fit. The sample deliberately includes edge cases (empty patches, empty trajectories,
  long runs), which makes this less likely but does not rule it out.
- **The load check used pyecore, not EMF.** pyecore implements the Ecore API in Python, and I used it because
  the sample data is already loaded in a Python environment. The metamodels are opened and displayed in Eclipse
  (Ecore Tools and Sirius), but loading instances there is not done yet.
- **Types are the only constraint checked.** A pass shows that fields exist and have the right type. It does not show
  that the data is meaningful, for example that every tool message answers a call that exists. The comparison counts above
  cover those cases for the sample, but they are not enforced in the metamodel (no OCL invariants yet).
- **`eval_logs` is one string.** Its structure (patch application, test command, per-test results) is parsed in the
  transformation, not modelled here.
- **One manually read pair.** The detailed reading was done on one shared task, then checked statistically over the
  sample. Properties that matter only in rare traces were checked by counts, not read by hand.
