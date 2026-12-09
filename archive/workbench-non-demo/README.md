# Non-demo workbench artifacts

These are archived copies of earlier workbench artifacts. The current demo
includes its own classification and repair rules and model previews.

Moved here:

- `files/classify.behavior`
- `files/repair.behavior`
- `models/classify.xmi`
- `models/repair.xmi`
- `visualizations/action-flow.vir.json`

The reusable copies under `examples/behavior/` and `examples/visualization/`
were not moved; the tests and command-line examples still use them.
`workbench/demo.txt` hides those examples from the demo Explorer.

## Restore the archived visualization

Copy the archived export into the workbench:

```bash
cp archive/workbench-non-demo/visualizations/action-flow.vir.json workbench/visualizations/
```

Then either add the export to `workbench/demo.txt` or remove `workbench/demo.txt` to
return to the unfiltered Explorer. Restart `npm run demo` afterwards.
