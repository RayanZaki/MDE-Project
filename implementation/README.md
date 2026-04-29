# Trajectory Workbench

IFT 6253

## 1. Install the tools

Install a Java 17 JDK, Node.js 18 or later with npm, Python 3.10 or later,
and Eclipse Modeling Tools with Xtext, Xtend and MWE2 support. Set
ECLIPSE_PLUGINS to Eclipse's plugins directory if it differs from
/Applications/Eclipse.app/Contents/Eclipse/plugins. Set JAVA_HOME if the
default java and javac do not point to your JDK.

## 2. Generate the DSL parser

From `implementation/`, run:

```sh
npm run setup
```

This command uses the installed Eclipse plugins to generate the parser and downloads the pinned SnakeYAML JAR if needed. You can run it without opening Eclipse. Run it on a fresh checkout and after changing the DSL grammar. No npm install is required.

If you prefer the Eclipse UI, run `npm run demo -- --prepare` to install SnakeYAML. Import `eclipse/` and `eclipse/mde.trajectory.behavior/` as Existing Projects into Workspace, run `src/mde/trajectory/behavior/GenerateBehavior.mwe2` as an MWE2 Workflow from the behavioral project, and build both projects.

## 3. Open the workbench

From implementation/, run:


```sh
npm run demo
```

Open [the local workbench](http://127.0.0.1:8765/). The tool loads workbench/corpus.xmi.
In Explorer, choose a trajectory to inspect the unified steps.
Open a bundled .behavior rule and choose Run transformation. Open
a .viz file and choose Preview visualization. Select a displayed
step or match to inspect the supporting records.

To regenerate the demo corpus, run mde.trajectory.Main in Eclipse
as a Java Application with eclipse/ as its working directory. The
defaults read raw JSON from trajectory_sampling/data/samples_tiny/
and write workbench/corpus.xmi. The source and unified metamodels are
in eclipse/model/, the loaders and mappings in eclipse/src/, and
the behavioral metamodel and DSLs in eclipse/mde.trajectory.behavior/.

## 4. Reproduce the report's held-out experiments

From implementation/, run:


```sh
node evaluation/run-studies.mjs --held-out
python3 evaluation/score-studies.py --held-out
```

These commands verify the frozen inputs and write results to
output/evaluation/evaluation/. See the [evaluation guide](evaluation/README.md) for
the datasets, rules, annotations and saved scores.

## 5. Run implementation tests

Run the tests under eclipse/test/ and eclipse/mde.trajectory.behavior/test/
as JUnit tests in Eclipse. Use eclipse/ as the working directory,
so the tests can find the project-relative models and fixtures.
From implementation/, run the Python range tests with:


```sh
python3 evaluation/test_read_ranges.py
```
