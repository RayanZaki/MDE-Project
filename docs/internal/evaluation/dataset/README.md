# Paired trajectory sample

Use the [annotation protocol](../protocol.md) with one file at a time from annotation-inputs/development. Each packet contains the original trajectory array in order, plus run, issue and agent identifiers. Keep the manifest, XMI, resolved labels, other annotations and DSL predictions outside the annotator context. Freeze definitions and transformations before using annotation-inputs/evaluation.

The 15 paired issues in trajectory_sampling/data/samples/manifest.csv were already sampled. We kept the 12 pairs with SWE-agent Llama 70B and OpenHands Qwen3-Coder-480B-A35B-Instruct (model inferred from dataset documentation). Of those, the development set uses the DVC 3729 pilot plus CherryPy and fffw from samples_tiny, covering both matching and discordant resolution outcomes. Evaluation includes all seven eligible pairs outside samples_tiny and outside the development repositories. This excludes numpy-financial (demo) and DVC 2254 (same repository). The sample is purposive. Agent family and language model vary together.

Each split contains copies of the original samples under swe_agent/ and openhands/ plus a corpus.xmi built with mde.trajectory.Main. The file field in manifest.json is relative to its split directory or the original samples directory. Every raw invocation count agrees with the unified Action count. Both models passed validation.

| Split | Issues | Runs | Actions | Resolved runs |
|---|---:|---:|---:|---:|
| Development | 3 | 6 | 267 | 4 |
| Evaluation | 7 | 14 | 503 | 3 |

Before annotation, a coarse coverage check counted adjacent open/view pairs (34 development, 38 evaluation), edit–check–edit windows (4, 8) and consecutive identical check command strings among check candidates (4, 4). The screen treats edit/create/str_replace/insert as writes and looks for common test runner names or Python test scripts in command text. It ignores failure, file identity, overlap and intervening edits for retries. These counts describe opportunities for review only. No pairs were selected based on these counts. Report rare cases separately if additional targeted examples are needed.
