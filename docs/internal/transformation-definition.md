# Raw-to-unified transformation: definition (Phase 2)

> Historical specification: this document describes the earlier classification-based transformation.
> On the structural-model branch, `ActionKind`, derived `TestRun`s, inferred error flags and normalized
> termination categories have been removed. The descriptions and counts for those elements below do not
> describe the current pipeline; a revised transformation definition is still needed.
> In particular, SWE-agent `targetPath` is now extracted only from explicit paths in supported commands.
> The reported `openFile` and `workingDirectory` remain on the observation; they are not copied to actions.
> `Outcome.resolved` now preserves missing as unknown. Its `resolvedSource` points to `target` for
> SWE-agent or `resolved` for OpenHands; `Outcome.source` identifies the separate exit-status field.
> Benchmark evaluation logs stay in the raw data. The current unified model does not include
> `Evaluation` or `TestResult`.

This note defines the transformation (T2M) from each raw-trace model to the unified model in
`eclipse/model/trajectory.ecore`. It contains the pipeline, the mapping table from raw tool calls to unified steps,
and the derivation rules for observations, test runs, patches and outcomes. The rules were chosen from counts over the
120 local sample rows (60 per agent), quoted where they decided something.

Status: **implemented in Xtend** (`eclipse/src/mde/trajectory/`, section 11) and checked by 43 tests plus runs on the 12
committed fixtures and the 120 local rows. This note is the specification the code follows; where they differ, one of
the two is wrong.

## 1. Principles

1. **Index order is unified.** `Step.index` is the position in the unified step list, and every step keeps its raw
   index in `SourceRef.itemIndex`. In all current data the two are equal, because each raw item becomes exactly one
   step. A raw item that yields several steps (an OpenHands message with several tool calls) gets consecutive step
   indices and the same `itemIndex`, so `Step.index` stays strictly increasing. No steps are reordered, merged or
   dropped.
2. **Every element carries a `SourceRef`** (`file`, `itemIndex`, `field`, optional `rawId`). Row-level elements (patch,
   outcome, evaluation) have `itemIndex = null`.
3. **Every derived attribute gets a `Provenance`.** `OBSERVED` when the raw log states it, `INFERRED` when a rule here
   decides it, `MISSING` when the source has nothing (the value is `null`).
4. **Never guess silently.** A step that no rule classifies becomes `ActionKind.OTHER`, gets `INFERRED`, and produces
   a warning (section 7).
5. **Same rules for both agents wherever the meaning is the same.** The two formats differ only in how a step is
   recovered (section 3), not in how it is classified (section 4).

## 2. Pipeline

Each format has its own front end (stages 1–3) and shares the rest.

| stage | what it does | SWE-agent | OpenHands |
|---|---|---|---|
| 1. Load | read the raw model | `SweAgentRun` | `OpenHandsRun` |
| 2. Build steps | turn raw items into `Message`, `Action`, `Observation` | section 3.1 | section 3.2 |
| 3. Link | set `Action.observation`, `Observation.link` | by position | by `tool_call_id` |
| 4. Classify | set `Action.kind` + `kindProvenance` (section 4) | shared | shared |
| 5. Observe | set exit code, error flag (section 5) | shared, different evidence | shared, different evidence |
| 6. Derive | `TestRun`, `Patch`/`FileChange`, `Outcome`, `Evaluation` (sections 6–7) | shared | shared |
| 7. Check | invariants and warnings (section 8) | shared | shared |

Stages 4–7 work on the unified model only. Stages 1–3 are the only code that touches raw structures.

## 3. Building steps

### 3.1 SWE-agent

| raw item | unified |
|---|---|
| `SystemItem` (index 0) | `Message(role=SYSTEM, text=systemPrompt)` |
| `UserItem` at index 1 | `Message(role=TASK, text)` |
| `AiItem` | `Action`: `thought` = text before the last fenced block, `rawCommand` = contents of the last fenced block, `tool` = first word of the command |
| `UserItem` at index ≥ 2 | `Observation`: `content` = text without the state footer; `openFile` and `workingDirectory` parsed from the footer `(Open file: …)(Current directory: …)bash-$` |

- **Command extraction:** use the **last** fenced block. 2 of 1,194 `ai` items had two fences; the last one is what
  SWE-agent executes.
- **No fence:** an `ai` item without a fenced block becomes `Message(role=AGENT)` and a warning. This was not
  observed in the sample, but the rule must exist.
- **Linking:** `Action` at index *i* gets the `Observation` at *i+1* with `link = POSITIONAL`. The last action
  (`submit`) has no observation, and that is not an error.
- **Arguments:** `edit 317:317 …` gives `Argument(name="range", value="317:317")`; `open path N` gives `path` and
  `line`; and so on. Only commands the metrics need (`open`, `edit`, `create`, `goto`) get argument parsing in the first
  version.
- **`targetPath`:**
  - the path named in the command, for `open`, `create`, and `search_file <term> <file>`;
  - the currently open file, taken from the `(Open file: …)` footer of the preceding observation, for commands that
    act on whichever file is open: `edit`, `goto`, `scroll_up`, `scroll_down`, and `search_file <term>` without a file
    (20 of the 99 `search_file` calls in the sample have no file argument);
  - null for everything else (`search_dir`, `find_file`, shell commands), and when the footer says `n/a`.

  The footer shows an absolute path and a command may give a relative one, so both are normalized (strip the working
  directory prefix) before they are compared or stored.

### 3.2 OpenHands

| raw message | unified |
|---|---|
| `system` (index 0) | `Message(role=SYSTEM)` |
| `user` at index 1 | `Message(role=TASK)` |
| `assistant` **with** a tool call | one `Action` per tool call: `thought` = message `content`, `tool` = `functionName` (plus `.` and the sub-command for `str_replace_editor`), arguments decoded from the JSON string |
| `assistant` without a tool call | `Message(role=AGENT)` |
| `tool` | `Observation` with `rawId` = `toolCallId` |

- **Linking:** match `ToolCall.id` to `ChatMessage.toolCallId`; `link = BY_ID`. The sample has at most one call per
  message and no orphan results, but the transformation must handle several calls per message (one `Action` per call,
  all sharing the message's `itemIndex` and told apart by `SourceRef.field`, e.g. `tool_calls[1]`).
- **Dangling call:** a call without a result is allowed for the last call of the run. Anywhere else it is a warning.
- **Arguments:** every key of the decoded JSON becomes an `Argument`. A JSON parse failure keeps `rawCommand` as the
  raw string, sets no arguments, and warns.
- **`rawCommand`:** `command` for `execute_bash`; the sub-command plus path for `str_replace_editor`;
  `null` for `think`/`finish`.
- **`targetPath`:** the `path` argument for `str_replace_editor`; null for others.

## 4. Classification: `Action.kind`

`kindProvenance` is **OBSERVED** when the tool or command name alone fixes the kind, and **INFERRED** when the
kind comes from the text of a shell command.

### 4.1 Tools that fix the kind

| source | kind | provenance |
|---|---|---|
| OH `think` | `THINK` | OBSERVED |
| OH `task_tracker` | `PLAN` | OBSERVED |
| OH `finish` | `SUBMIT` | OBSERVED |
| OH `str_replace_editor view` on a file | `READ` | OBSERVED, or INFERRED on fallback (see below) |
| OH `str_replace_editor view` on a directory | `NAVIGATE` | OBSERVED, or INFERRED on fallback (see below) |
| OH `str_replace_editor create` | `CREATE` | OBSERVED |
| OH `str_replace_editor str_replace` / `insert` / `undo_edit` | `EDIT` | OBSERVED |
| SWE `open` | `READ` | OBSERVED |
| SWE `goto`, `scroll_up`, `scroll_down` | `NAVIGATE` | OBSERVED |
| SWE `search_file`, `search_dir`, `find_file` | `SEARCH` | OBSERVED |
| SWE `edit` | `EDIT` | OBSERVED |
| SWE `create` | `CREATE` | OBSERVED |
| SWE `submit` | `SUBMIT` | OBSERVED |

**File or directory for `view`.** The call carries only a `path`, so the kind is decided from the tool's reply, in this
order (the observation is already linked at this stage):

1. The reply starts with `Here's the files and directories` → `NAVIGATE`, **OBSERVED**.
   The reply starts with ``Here's the result of running `cat -n` `` → `READ`, **OBSERVED**.
2. The reply starts with `ERROR` and the call had a `view_range` argument → `READ`, **INFERRED**. Only files accept a
   `view_range`, and every error in the sample was `Invalid view_range parameter…` on a file.
3. Anything else, including a call with no reply → path heuristic, **INFERRED**, plus the warning `VIEW_FALLBACK`.
   The heuristic: a path ending in `/`, or whose last segment has no `.`, is a directory.

Why not the path alone: on the 886 `view` calls in the OpenHands sample it was wrong 46 times (5.2%). 42 were
directories read as files, mostly the repo root, whose folder name ends in a version such as `…__0.3`; 4 were files
with no extension. Against the reply text:

| path heuristic \ reply | directory | file | error | unknown |
|---|---|---|---|---|
| directory | 107 | 4 | 0 | 0 |
| file | 42 | 711 | 22 | 0 |

The reply text is not ground truth either, but three independent checks agree with it: all 886 replies match one of the
known patterns; all 864 successful replies echo the exact path of the call; and none of the 529 calls with a
`view_range` got a directory reply. The sample is one OpenHands version (v0.54.0 per the dataset card), so an
unrecognized reply must fall to rule 3 and warn, not fail.

### 4.2 Shell commands (OH `execute_bash`, SWE plain commands)

Measured in the sample: OH 1,899 `execute_bash` calls (1,880 are compound, almost all because of a leading
`cd /workspace/… &&`); SWE has 111 `python …`, 18 `pytest`, 51 `search_dir`, and a tail of `ls`, `rm`, `pip`, `grep`,
`find`, `mkdir`, …

**Normalise first.** Strip leading `cd <dir> &&`, leading `VAR=value` assignments, and a leading `timeout N`. Then split on
`&&`, `;`, and `|`, and classify each segment. The command's kind is the highest-precedence segment kind:

`TEST` (any origin) > `SEARCH` > `READ` > `NAVIGATE` > `RUN` (everything else, including `python` on a file that is not the agent's own)

| segment pattern | kind | notes |
|---|---|---|
| `pytest`, `python -m pytest`, `python -m unittest`, `tox`, `nosetests`, `manage.py test`, `make test`, `./scripts/test` | `TEST` | 441 in the sample (420 OH + 21 SWE) |
| `python <file>` where the file name was **created earlier in the same trajectory** by a `CREATE` action | `TEST` | 598 in the sample (490 OH + 108 SWE). It is the agent's own reproduction or verification script |
| `python -c …`, `python - <<EOF` | `TEST` | origin `AD_HOC`. 184 in OH (`-c` and heredocs), none in SWE. An ad-hoc check, not a test suite |
| `python <file>` where the file was **not** created by the agent | `RUN` | 15 in the sample; could be a repo script or a CLI |
| `grep`, `find`, `rg`, `ag` | `SEARCH` | |
| `cat > file`, `tee file` (writes a file) | `CREATE` | the written file counts as agent-created |
| `cat`, `head`, `tail`, `sed -n`, `wc` | `READ` | |
| `ls`, `pwd`, `tree` | `NAVIGATE` | |
| `git diff/status/log/show`, `pip`, `conda`, `rm`, `mkdir`, `mv`, `chmod`, `export`, `make`, `echo`, anything else | `RUN` | |
| only `cd` | `NAVIGATE` | the directory change is the action |
| empty after normalising | `OTHER` + warning | |

Why an agent-created script is a `TEST`: the validation-ratio metric needs to count "the agent checked its work", and
in both agents the checking is mostly done by running its own script. Counting only real test runners would leave
about 58% of verification invisible (598 of the 1,039 runs that are test runners or the agent's own scripts). The cost is that the same kind also covers
**reproduction before the fix**. The DSL separates these by position (a `TEST` before the first `EDIT` is
reproduction; a `TEST` after is validation), so the unified model does not need two kinds.

Every shell classification is `INFERRED`. A rule that cannot say is better than a wrong `OBSERVED`.

Known blind spot: a reproduction through the project's own command line (for example `igseq tree …` in the shared
task) is a plain `RUN`, because nothing in the command says it is a check. The SWE-agent run of `igseq-57` has no
`TEST` for that reason.

**Origin of a test.** `ActionKind` stays the same for all three kinds of test. The origin is recorded on the
`TestRun` (section 6.1), so no kind has to be split:

| command pattern | `TestOrigin` |
|---|---|
| runner command (`pytest`, `python -m pytest`, `tox`, `make test`, …) | `REPO_TEST_SUITE` |
| `python <file>` where `<file>` was created earlier by the agent | `AGENT_SCRIPT` |
| `python -c …`, `python - <<EOF` | `AD_HOC` |

The origin is set by the same rules that set the kind, so `originProvenance` is `INFERRED` for every run.

### 4.3 Crosswalk to the plan's step names

The plan lists step kinds (reasoning, context retrieval, search, edit, test, environment, termination). They map to
`ActionKind`, so no second enum is needed:

| plan name | `ActionKind` |
|---|---|
| reasoning | `THINK`, `PLAN` |
| context retrieval | `READ`, `NAVIGATE` |
| search | `SEARCH` |
| edit | `EDIT`, `CREATE` |
| test | `TEST` |
| environment | `RUN` |
| termination | `SUBMIT` |

The DSL can expose the plan's names as definitions over `ActionKind`.

## 5. Observations: exit code and error flag

| value | OpenHands | SWE-agent |
|---|---|---|
| `exitCode` | regex `\[The command completed with exit code (\d+)\.\]` on `execute_bash` results → **OBSERVED**. Other tools: null, **MISSING** | always null, **MISSING** |
| `isError` | `exitCode ≠ 0` → true, `= 0` → false, both **OBSERVED**. `str_replace_editor` result starting with `ERROR` or `Invalid` → true, otherwise false, both **INFERRED**. `think`, `finish`, `task_tracker`: null, **MISSING** | see below, **INFERRED** |

SWE-agent has no exit codes, so `isError` is guessed from the text:

- contains `Traceback (most recent call last)`, `Error:` at the start of a line, `command not found`, `No such file`,
  `EXECUTION FAILED`, or a pytest summary with `failed` → `true`, **INFERRED**
- starts with `Your command ran successfully` → `false`, **INFERRED**
- anything else (a file listing, a search result) → `null`, **MISSING**

The patterns are a first list. The error list must be checked against real observations before the recovery-rate
metric is trusted.

## 6. Derived elements

### 6.1 `TestRun`

One per `Action` with `kind = TEST`.

- `status`: OH with an exit code → `PASSED` if 0 else `FAILED`, **OBSERVED**. Otherwise a pytest summary line
  (`N failed`, `N passed`) → **OBSERVED**. Otherwise `isError` of the observation → **INFERRED**. Otherwise `UNKNOWN`,
  **MISSING**. (`UNKNOWN` is a literal of `TestStatus` because an unset enum attribute reads as its first literal in
  EMF and can never be null.)
- `passed` / `failed`: parsed from the pytest summary line when present, else null.
- `origin`: from the table in section 4.2, **INFERRED** (`originProvenance`).

**Metric filter.** A metric that counts the project's own test runs filters on `origin = REPO_TEST_SUITE`. Validation
ratio, for example, is defined over `TestRun`s with that origin only. `AGENT_SCRIPT` and `AD_HOC` runs are still in the
model, so a second metric can count them (for instance, "how often did the agent verify with its own code").
The filter is part of the metric definition, not a change to the model, so it belongs in the scope note when the
metrics are written there.
- A test action with no observation (it cannot happen except at the end of a run) has `MISSING`.

### 6.2 `Patch` and `FileChange`

Parsed from `generatedPatch` / `modelPatch` (all **OBSERVED**, the diff is stored verbatim):

- one `FileChange` per `diff --git a/X b/Y` header; `path` = `Y`
- `changeType`: `new file mode` → `ADDED`, `deleted file mode` → `DELETED`, else `MODIFIED`
- `linesAdded` / `linesRemoved`: count of lines starting `+` / `-` inside hunks (excluding `+++` / `---`)
- A SWE-agent patch starts with a blank line; strip it before parsing.
- A null or whitespace-only patch gives **no `Patch` element** and a warning only if the exit status says a patch was
  expected (`submitted`).
- An OpenHands patch may include files the agent made as scratch (`issue.md` in the shared pair). The transformation
  keeps all files and does not filter. Filtering is an analysis decision, not a mapping.

### 6.3 `Outcome`

`rawExitStatus` is copied (**OBSERVED**). `termination` is **INFERRED** from it by this table; `resolved` is
**OBSERVED** (SWE `target`; OH `resolved` ≠ 0).

| raw `exit_status` | `Termination` | note |
|---|---|---|
| `submitted`, `submit` | `SUBMITTED` | |
| `submitted_no_patch` | `SUBMITTED` | warn: no patch |
| `submitted (exit_context)`, `exit_context` | `CONTEXT_EXHAUSTED` | the run was cut off by the context limit; for `submitted (exit_context)` the harness still submitted whatever was in the working tree |
| `RuntimeError: Agent reached maximum iteration…` | `STEP_LIMIT` | |
| other `RuntimeError…` | `ERROR` | |
| `early_exit` | `OTHER` | warn; the meaning is not confirmed |
| anything else | `OTHER` | warn |

Two rows of this table are my reading of the status text, not documented behavior (`submitted (exit_context)`,
`early_exit`). They are marked `INFERRED` for that reason, and should be checked against the SWE-agent source.

### 6.4 `Evaluation` (SWE-agent only)

Parsed from `evalLogs` (or from the sibling file named by `evalLogsFile`):

- `results`: lines between `___TESTS_SECTION___` and `___TESTS_SECTION_END___` that match
  `^(PASSED|FAILED|ERROR|SKIPPED) (\S+)` → one `TestResult` each, **OBSERVED**
- `verdict`: the last non-empty line of the log
- null `evalLogs` (4 of 60 rows) gives no `Evaluation` element. OpenHands never gives one.

The shared task shows why `verdict` and `results` are both kept: the verdict was `All tests passed.` while 2 of the
13 listed results were `FAILED` (tests outside the graded set). Neither field is derived from the other.

### 6.5 `Agent`, `Task`, `Trajectory`

- `Task.instanceId` = `instance_id` (both formats); `Task.repo` = OH `repo`, null for SWE-agent.
- `Agent`: one per (family, model name) pair, shared (see `Agent.modelNameProvenance`).
- `Trajectory.runId`: OH `trajectory_id`; SWE-agent has none, so use the fixture hash from the file name.
- `startedAt` / `endedAt` and every `Step.timestamp`: null in both formats.

## 7. Warnings

The transformation never aborts on odd input. It emits one warning per problem, in the form
`WARN <file>#<index> <code>: <detail>`, and prints per-code counts at the end.

| code | raised when |
|---|---|
| `NO_COMMAND` | SWE `ai` item without a fenced block |
| `NO_FOOTER` | SWE `user` item after index 1 without the `bash-$` footer |
| `UNKNOWN_TOOL` | OH tool name not in section 4.1 |
| `VIEW_FALLBACK` | OH `view` kind decided by the path heuristic because the reply was missing or unrecognized |
| `UNCLASSIFIED_SHELL` | shell command left as `OTHER` |
| `BAD_ARGUMENTS` | OH tool-call arguments are not valid JSON |
| `DANGLING_CALL` | call with no result anywhere but the end of the run |
| `ORPHAN_RESULT` | result whose `tool_call_id` matches no call |
| `UNKNOWN_STATUS` | `exit_status` not in the table in 6.3 |
| `NO_PATCH` | `submitted` run with a null or empty patch |
| `NO_EVAL_SECTION` | SWE-agent `eval_logs` present but without the test-section markers |

## 8. Invariants

Each invariant is enforced as close to the model as it can be expressed. After a transformation, run EMF validation on
the output model (it checks the first two groups); the third group is checked by the transformation's own tests.
EMF does not enforce lower bounds or OCL when an object is built, so nothing is guaranteed until validation runs.

### 8.1 Multiplicities in `trajectory.ecore` (nothing extra to write)

- Every `Step`, `Patch`, `Outcome` and `Evaluation` has a `SourceRef` (`source`, lower bound 1).
- Every `Observation` has exactly one `Action` (`Observation.action`, lower bound 1, one-to-one with `Action.observation`).
- Every `TestRun` points to an `Action`; every `Trajectory` has a task, an agent, a source and an outcome.

### 8.2 OCL constraints in `trajectory.ecore`

| class | constraint | meaning |
|---|---|---|
| `Trajectory` | `stepIndicesIncrease` | `Step.index` strictly increases along `steps` |
| `Trajectory` | `actionHasObservationUnlessLast` | every `Action` has an `Observation`, except when it is the last step |
| `Observation` | `observationFollowsAction` | the action's index is smaller than the observation's |
| `Observation` | `exitCodeProvenanceConsistent`, `isErrorProvenanceConsistent` | the value is null exactly when its provenance is `MISSING` |
| `TestRun` | `actionIsTest` | the action's kind is `TEST` |
| `TestRun` | `statusProvenanceConsistent` | `status` is `UNKNOWN` exactly when its provenance is `MISSING` |

The constraints use the Pivot OCL delegate. They are validated in Eclipse (Ecore Tools / the OCL console). They have not
been run yet, because there is no unified model instance to run them on until the transformation exists.

### 8.3 Transformation tests (cannot be in the metamodel)

These compare the unified model with the raw one, which no single metamodel can see:

1. `Step.index` equals `SourceRef.itemIndex` for every step whose raw item produced a single step (all of the fixtures).
2. The number of steps equals the number of raw items, plus one per extra tool call in an OpenHands message with several calls.
3. SWE-agent: every `user` item after index 1 ends with the shell-prompt footer `bash-$`. A missing footer produces the
   warning `NO_FOOTER`, because the item may be a real user turn and not an observation (section 3.1).

## 9. How it will be validated

1. Run both front ends on the shared task `ShawHahnLab__igseq-57` and read the output against the two raw files by hand
   (the 15-item SWE-agent run and the 77-message OpenHands run).
2. Run on the 12 committed fixtures, then on the 120 local rows, and report warning counts per code. The target is to
   explain every warning, not to reach zero.
3. For the Phase 6 accuracy check, hand-label `kind` for a sample of steps and compare against the `INFERRED` ones.

## 10. Open decisions

1. ~~Implementation language.~~ Settled: Xtend (section 11).
2. ~~`python <agent-created script>` as `TEST`~~ Settled: the kind stays `TEST` and the origin `AGENT_SCRIPT` is recorded on
   `TestRun` (section 4.2). The validation-ratio metric filters on `REPO_TEST_SUITE`, so it no longer depends on this rule.
   What still needs checking is the file-creation detection behind `AGENT_SCRIPT`, which is part of the implementation tests.
3. ~~`view` of file vs directory~~ Settled in section 4.1: the reply text decides, the path heuristic is a fallback.

## 11. Implementation

Code is in `eclipse/src/mde/trajectory/` (Xtend); tests are in `eclipse/test/mde/trajectory/`.

| file | role |
|---|---|
| `Main` | command line: transforms a fixture folder, validates, writes `corpus.xmi`, prints a summary |
| `Pipeline` | loads every fixture of both agents and runs the two transformations on a shared `Context` |
| `RawLoader` | stage 1: JSON → raw model |
| `SweAgentTransform`, `OpenHandsTransform` | stages 2–5 for each format |
| `TransformBase` | building unified elements, and the derivations of stage 6 (`TestRun`, `Patch`, `Outcome`, `Evaluation`) |
| `Classifier` | section 4, as pure functions on strings |
| `Derive` | the parsing and mapping rules of sections 3, 5 and 6, as pure functions |
| `Validation` | section 8 |
| `Dyn`, `Meta`, `Context`, `Warnings` | dynamic-EMF helper, metamodel loading, shared state, warning list |

Design choices:

- **Dynamic EMF.** The code reads and writes models through the `.ecore` files at run time, so it needs no genmodel and no
  code generation. A misspelled class or feature name throws at once. Switching to generated classes later would only
  touch `Dyn` and the call sites.
- **`Classifier` and `Derive` do not touch EMF.** Every rule of sections 4–6 is a function from strings to values, so it is
  unit-tested without building a model.
- **Unified text is XML-safe.** XML 1.0 cannot carry control characters, and terminal output contains ANSI escapes
  (0x1b). In unified text they appear as `\uXXXX`; the raw model and the source files keep the original.
- **The OCL constraints are mirrored in `Validation`** under the same names, so a headless run can check them. Eclipse's OCL
  tooling is still the reference implementation of section 8.2.

Running it: in Eclipse, run `mde.trajectory.Main` as a Java application. The defaults assume the working directory is the
`eclipse/` project folder, and write `../workbench/corpus.xmi`. Open that file in
Eclipse (reflective model editor) to browse the unified model.

Results:

- **43 tests pass**: 17 classifier, 11 parsing, 15 pipeline. The pipeline tests check the shared task `igseq-57` against
  values read from the raw files by hand.
- **12 committed fixtures:** 12 trajectories, 3 agents, 6 tasks (each task has one run per agent family), 0 validation
  problems, 0 warnings.
- **120 local sample rows:** 0 validation problems and 8 warnings: 1 `UNKNOWN_STATUS` (`early_exit`), 6 `NO_PATCH` (rows
  whose patch is empty, which the sample includes on purpose), and 1 `VIEW_FALLBACK` (the last call of a run, which has
  no reply).
- **No step lost:** the 120 rows give 1,194 SWE-agent actions and 3,626 OpenHands actions, exactly the counts of the
  raw files.
- **Action mix over the sample:** SWE-agent is 35% `EDIT`, 17% `SEARCH`, 11% `TEST`; OpenHands is 30% `TEST`, 21% `READ`,
  15% `SEARCH`, 7% `EDIT`. `TEST` origins: SWE-agent 108 `AGENT_SCRIPT` and 21 `REPO_TEST_SUITE`; OpenHands 490
  `AGENT_SCRIPT`, 420 `REPO_TEST_SUITE` and 184 `AD_HOC`.

Found while building it (each is now covered by a test):

- `TestRun.status` could not express "unknown", because an unset enum reads as its first literal. `TestStatus` now has
  `UNKNOWN` first.
- A lone `cd` command was reported as unclassifiable; it is now `NAVIGATE`.
- Observations with ANSI escapes made the XMI file unwritable (see "XML-safe" above).

Not done yet: the `kind` values have not been hand-checked against the raw traces beyond the shared task (that is the
Phase 6 accuracy check), and the OCL constraints have not run in Eclipse's OCL tooling.
