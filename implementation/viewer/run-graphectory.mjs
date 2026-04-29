import { mkdir, readFile } from 'node:fs/promises';
import { join } from 'node:path';

import { root, runMain, workbench } from './java-toolchain.mjs';

// The Graphectory reproduction pipeline: five transformations and eleven views.
// Models land in workbench/models so the workbench can preview them; the
// compiled views land in output/graphectory, which stays out of Git because the
// VIR records absolute paths and source fingerprints.
const models = join(workbench, 'models');
const views = join(root, 'output/graphectory');

const transforms = [
    ['tool-phases.behavior', join(workbench, 'corpus.xmi'), join(models, 'tool-phases.xmi')],
    ['command-phases.behavior', join(models, 'tool-phases.xmi'), join(models, 'command-phases.xmi')],
    ['phases.behavior', join(models, 'command-phases.xmi'), join(models, 'phases.xmi')],
    ['detectors.behavior', join(models, 'phases.xmi'), join(models, 'detectors.xmi')],
    ['failures.behavior', join(workbench, 'corpus.xmi'), join(models, 'failures.xmi')],
];

// Charts that group by a per-trajectory fact need every run, not only the tasks
// both agents completed, so they override the shared-task default.
const charts = [
    ['phase-distribution', 'phases', []],
    ['phase-by-model', 'phases', ['scope=all']],
    ['phase-by-outcome', 'phases', ['scope=all']],
    ['phase-effort', 'phases', []],
    ['phase-share', 'phases', []],
    ['phase-flow', 'phases', []],
    ['tool-flow', 'phases', []],
    ['inefficiencies', 'detectors', []],
    ['failure-backtracks', 'detectors', []],
    ['failures', 'failures', []],
];

function step(command, args) {
    console.log(`\n$ ${command} ${args.map(argument => argument.replace(root, '')).join(' ')}`);
}

async function visualize(name, model, options, output, trajectory) {
    const settings = trajectory ? [`trajectory=${trajectory}`, ...options] : options;
    step('VisualizationRunner', [`${name}.viz`, model, output, ...settings]);
    return runMain('mde.trajectory.behavior.VisualizationRunner',
        [join(workbench, 'visualizations', `${name}.viz`), join(models, `${model}.xmi`), output, ...settings]);
}

async function runIds() {
    const corpus = await readFile(join(workbench, 'corpus.xmi'), 'utf8');
    return [...corpus.matchAll(/<trajectories runId="([^"]+)"/g)].map(match => match[1]);
}

async function main() {
    await mkdir(views, { recursive: true });
    for (const [specification, input, output] of transforms) {
        step('BehaviorRunner', [specification, input, output]);
        const code = await runMain('mde.trajectory.behavior.BehaviorRunner',
            [join(workbench, 'files', specification), input, output]);
        if (code !== 0) return code;
    }
    for (const [name, model, options] of charts) {
        const code = await visualize(name, model, options, join(views, `${name}.vir.json`));
        if (code !== 0) return code;
    }
    // A timeline holds one trajectory, so export one per run.
    for (const id of await runIds()) {
        const code = await visualize('phase-timeline', 'phases', [], join(views, `phase-timeline-${id}.vir.json`), id);
        if (code !== 0) return code;
    }
    console.log('\nModels: workbench/models. Views: output/graphectory. Preview them with npm run demo.');
    return 0;
}

try {
    process.exitCode = await main();
} catch (error) {
    console.error(error.message);
    process.exitCode = 1;
}
