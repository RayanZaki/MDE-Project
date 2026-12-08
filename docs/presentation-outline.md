# From benchmark scores to coding-agent trajectories

## Slide 1 — What can we learn from a coding agent’s run?

**On slide** — Two examples using the same bug.

- **The tests fail.** What happened before the failure?
- **Both patches pass the same tests.** The agent using a hosted frontier model finishes quickly. The agent using an open-weight model takes longer. How do we compare them?

**Say** — “Imagine asking two coding agents to fix the same bug. If the tests fail, you want to know where to start looking. If both patches pass the same tests and one agent takes much longer, you might want to know what it spent that extra time doing. Was it running more checks, or repeating work?”

**Speaker note** — These are hypothetical examples. If speed is the priority, the faster run did better on time. For a comparison of how the agents worked, look at what they read, changed, and tested. The demo logs support comparisons of recorded actions, including repeated work. The demo does not measure elapsed time or isolate the effect of the model.

<!-- **Speaker references** — Benchmark outcomes and model usage. [Jimenez et al., 2024](https://arxiv.org/abs/2310.06770) · [Li et al., 2026, Table 1](https://arxiv.org/html/2604.11641#S2.T1) -->

## Slide 2 — Same bug, same outcome, different paths

**On slide** — In the local traces for `igseq` issue #57, both runs resolved a crash.

- **SWE-agent, 7 recorded actions** — Reproduced the crash, edited the relevant file, and reran the same command successfully.
- **OpenHands, 38 recorded actions** — Ran into missing tools while testing, fixed the crash, and ran additional checks.

**Say** — “Both agents fixed the same bug. One took seven recorded actions and the other took thirty-eight. The logs show what some of those extra actions were for. OpenHands ran into missing tools and also checked more cases after its edit. Which path would you prefer if you wanted a quick fix? What if you wanted more confidence in the patch?”

**Local evidence** — `ShawHahnLab__igseq-57`. Counts are recorded actions. Show a static side-by-side summary on the slide. [SWE-agent run](../workbench/corpus.xmi#L12) · [OpenHands run](../workbench/corpus.xmi#L996)

**Backup example** — In OpenHands’ DVC run, the same check failed twice for different reasons. The first run reported that DVC could not be imported. After installation, the check ran far enough to show that a folder was missing from `.gitignore`. The check passed after a code edit. [DVC run](../workbench/corpus.xmi#L1857)

**Speaker references** — Failure categories, error locations, earlier signs of failure, and recurring workflow patterns. [Cemri et al., 2025](https://proceedings.neurips.cc/paper_files/paper/2025/hash/b1041e52d3be19f0a9bc491657488e4a-Abstract-Datasets_and_Benchmarks_Track.html) · [Deshpande et al., 2025](https://arxiv.org/abs/2505.08638) · [Li et al., 2026](https://arxiv.org/abs/2604.11641) · [Liu et al., 2026](https://doi.org/10.1145/3798271)

## Slide 3 — How did two agents tackle the same bug?

**On slide** — Two agents → one shared timeline format → click a step to see what the agent did.

**Say** — “Different agents record their work in different ways. My project puts their actions into a common format so we can compare how they approached the same bug. We can look for a pattern, like retrying a failed test, and open the original log to see exactly what happened.”

## Rest of the talk

4. **Modeling approach** — Show one action and observation from each log format and how both map into the same model.
5. **What the tool produces** — Show a static screenshot of a timeline and its evidence panel. Point out the commands and outputs behind one detected pattern.
6. **Coverage and limits** — Show which Graphectory analyses the two DSLs express on the demo corpus. Explain that missing SWE-agent exit codes limit comparisons of failed checks. [Demo results](graphectory-demo.md)
7. **Takeaway** — Two agents can reach the same outcome by different paths. A shared model makes those paths comparable and keeps the original evidence within reach.

## Live demo after the presentation

Apply a phase mapping with the behavioral DSL, then open the OpenHands timeline for `iterative__dvc-3729` and follow the failed retry back to its commands and outputs. [Demo walkthrough](tool-demo-walkthrough.md) · [Demo evidence](graphectory-demo.md#6-findings-paper-claim-vs-this-corpus)
