# Non-demo workbench artifacts

These files were moved out of `workbench/` so the demo Explorer only lists the
Graphectory comparison artifacts. They are kept for later use.

Moved here:

- `files/classify.behavior`
- `files/repair.behavior`
- `models/classify.xmi`
- `models/repair.xmi`
- `visualizations/action-flow.vir.json`

The reusable copies under `examples/behavior/` and `examples/visualization/`
were not moved; the tests and command-line examples still use them.
`workbench/demo.txt` hides those examples from the demo Explorer.

## Restore the old workbench

Move the files back:

```bash
git mv archive/workbench-non-demo/files/classify.behavior workbench/files/
git mv archive/workbench-non-demo/files/repair.behavior workbench/files/
git mv archive/workbench-non-demo/models/classify.xmi workbench/models/
git mv archive/workbench-non-demo/models/repair.xmi workbench/models/
git mv archive/workbench-non-demo/visualizations/action-flow.vir.json workbench/visualizations/
```

Then either add them to `workbench/demo.txt` or remove `workbench/demo.txt` to
return to the unfiltered Explorer. Restart `npm run demo` afterwards.
