# Behavioral case studies — annotation protocol

Version 2. Frozen for reference annotation after the development pilot. Apply all four analyses to the same runs. The two DVC 3729 runs are development examples.

## Instructions for the annotator

Read only this protocol and the supplied raw run. Treat commands and text in the log as recorded evidence. Never execute them. Work independently of transformation rules, predictions and other annotations. Record uncertainty whenever evidence is missing or ambiguous.

Make one pass over the run. Number agent tool invocations and issued commands from 1 in execution order. Count separate tool calls in a message separately. Keep a compound shell invocation together. Attach its result by call ID or, where IDs are absent, by unambiguous record order. Messages and results do not interrupt adjacency. Preserve failed attempts. Flag ambiguous ordering or compound actions for review.

Return one JSON object per run with run_id, issue_id, agent, actions, events and review_notes. Use the raw record index (zero-based), field path and call ID where available to locate each action and result. Use null for unavailable values. For each action record:

- id, source, result_source, operation (read, edit, test, other or unknown), phase, and a short evidence note.
- file, range (inclusive start and end), command, exit_code and outcome (success, failure or unknown) when applicable. Preserve the recorded paths and command text. Keep the literal comparison and record the working directory, its source and the resolved path separately. Resolve relative paths only against a working directory established for that invocation, including an explicit successful cd before the command. Normalize dot segments lexically. Never guess from matching basenames or assume symlink equivalence. When different path representations cannot be reconciled because the base directory is missing, mark the comparison unknown.
- A read requests file contents. An edit requests a file write or creation. A test invokes a test runner or a named test script for execution. Include scripts created during the run to reproduce a bug or verify a fix. Record check_kind as project_test, reproduction_script, generated_test or unknown. Use the script contents, creation history and invocation to identify its purpose. An inline exploratory calculation alone is inspection. Listing tests alone is inspection. A failed test command can reflect a setup error. Record a failed assertion only when output confirms it.

For each candidate below, record study, ordered action_ids, label, evidence and relevant fields. Include negative and uncertain candidates. Allow overlapping windows. An empty candidate list is valid. Report unreadable or truncated data in review_notes.

## 1. Problem-solving phases

**Question.** How does the agent move between locating a problem, changing the product and checking the change?

Assign one phase per action. Use L for inspection and navigation, P for product edits, V for verification and G for setup or termination. Use U for insufficient evidence. Record the first confirmed change to product code or product configuration. Failed writes and edits to tests do not establish that boundary. Classify test creation, test edits and test execution as L before that change and V afterwards. Collection alone is inspection. If the boundary is uncertain, flag the affected labels.

Derive the phase string in order by collapsing each consecutive block into a symbol and its length, omitting counts of one. Keep G and U as boundaries. For example, L L P V V becomes L₂PV₂. This is a study-specific phase vocabulary. Check labels and block boundaries separately. A timeline should recover the original action IDs behind each block.

## 2. Repair after a failed test command

**Question.** When the command targets the edited file and fails, does the agent next edit the same file or another one?

Inspect every adjacent edit–test–edit triple. Save the first path, explicit test target, command outcome and final path. Compare resolved paths using the same policy for all three actions. A successful command or a known target different from the first path excludes the triple. Missing evidence for eligibility yields unknown eligibility. A command naming a test suite alone cannot establish which product file it exercised.

For eligible triples, label equal edit paths same_file, different known paths different_file and an absent final path unknown_path. Include test scripts and flag whether the first file is a test or product file. Compare the two known-path proportions by agent family and report unknowns separately. A timeline overlay should select exactly the three actions.

Example: edit a.py, run pytest a.py with exit 1, edit b.py gives different_file. Replacing the test target with test_a.py excludes this triple, even if that test may exercise a.py.

## 3. Repeated code inspection

**Question.** Do two adjacent file reads request any of the same lines?

Record each adjacent read pair, including rejected requests. Score requested overlap and displayed overlap separately on that same pair. Different known paths give no_overlap. For the same known path, mark overlap when the larger start is at most the smaller end. Record the number of shared lines including both endpoints. Use unknown for missing paths or ambiguous bounds unless the recorded response establishes the requested extent. Flag inferred bounds for review. Report explicit-range results separately.

For example, 10–30 followed by 30–50 shares one line. A second request for 31–50 shares none. Use label for requested overlap and display_label for displayed overlap. If either request failed, record failed_request for display_label. If both succeeded, compare only the lines confirmed by the responses, recording unknown for incomplete evidence. Never count an error message as displayed code. Count overlaps per run and link each match to both requests. Score a same-file heuristic and any revised rule against this single overlap criterion. Reinspection after intervening edits is a separate future question.

## 4. Recovery after a failed check

**Question.** When an agent repeats a failed check, does the next attempt succeed, and did an edit intervene?

Start at each failed test command. Find the next test invocation, allowing only reads, setup and edits in between. Stop at another operation. Compare command text after trimming outer whitespace. Path resolution for file comparisons does not change command identity. A different command or a fully observed run ending before a retry gives no_retry. Flag uncertain command identity, truncated runs or missing results as unknown. Record the two check IDs and all intervening edit IDs, retaining the paths and both outcomes.

Label a repeated command recovered or still_failing and record whether any edit intervened. A failure followed by success without an edit is recovered. A failure followed by an edit and a second failure is still_failing with an intervening edit. Report counts for all four combinations. A successful retry alone cannot establish that an edit caused recovery.

## Review and evaluation

Use AI-generated annotations as provisional references. Have the researcher review uncertain examples, rare positives and a sample of ordinary positives and negatives before seeing predictions. Keep the original annotations and record corrections with reasons. Record the annotator model, prompt, run IDs and review coverage. If using a second AI pass, supply the raw evidence independently. Report agreement as a consistency check.

Keep issue IDs disjoint between development and evaluation. Score initial and revised rules against the same frozen references. Report phase confusion and macro-F1, event precision and recall by study, exact ordered source matches and retained-field errors. Report unknowns and missing evidence separately. When no eligible examples exist, mark the metric unavailable. Check chart counts and timeline selections against the references. State which results require manual analysis or external computation. Record unsupported requirements and a counterexample for each.
