import { execFileSync } from 'node:child_process';
import { mkdir } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { root, runMain } from '../viewer/java-toolchain.mjs';

const here = fileURLToPath(new URL('.', import.meta.url));
const specs = join(here, 'studies');
const args = process.argv.slice(2);
if (args.length && (args.length !== 1 || args[0] !== '--held-out')) throw new Error('Expected --held-out or no arguments');
const split = args.length ? 'evaluation' : 'development';
process.env.TRAJECTORY_STUDY_SPLIT = split;
const corpus = join(here, 'dataset', split, 'corpus.xmi');
const output = join(root, 'output/evaluation', split);
const model = name => join(output, name + '.xmi');

async function execute(runner, args) {
    const code = await runMain('mde.trajectory.behavior.' + runner, args);
    if (code !== 0) throw new Error('Failed to run ' + args[0]);
}

const selectedRuns = JSON.parse(execFileSync('python3', [join(here, 'study_split.py')], {
    encoding: 'utf8',
}));
await mkdir(output, { recursive: true });
const studies = ['phases', 'repairs', 'reads', 'retries'];
const stages = [['base', corpus], ['operations', model('base')],
    ...[...studies, 'repairs-sequence', 'repairs-failure'].map(name => [name, model('operations')])];
for (const [name, input] of stages) {
    await execute('BehaviorRunner', [join(specs, name + '.behavior'), input, model(name)]);
}

for (const [name, parent] of [['evidence', 'operations'], ['phases-f2', 'evidence'],
    ['neighbors', 'evidence'], ['changes', 'neighbors'], ['history', 'changes'], ['phases-f3', 'history']]) {
    if (name === 'neighbors' || name === 'history') {
        execFileSync('python3', [join(here, 'phase-context.py'), name], { stdio: 'inherit' });
    } else {
        await execute('BehaviorRunner', [join(specs, name + '.behavior'), model(parent), model(name)]);
    }
}

execFileSync('python3', [join(here, 'read_ranges.py')], { stdio: 'inherit' });
await execute('BehaviorRunner', [join(specs, 'overlaps.behavior'), model('ranges'), model('overlaps')]);

// Reuse the same retry pattern and chart, changing only the test outcome evidence.
for (const [name, parent, variant] of [['tracebacks', 'operations', 'retries-f2'],
    ['completions', 'tracebacks', 'retries-f3']]) {
    await execute('BehaviorRunner', [join(specs, name + '.behavior'), model(parent), model(name)]);
    await execute('BehaviorRunner', [join(specs, 'retries.behavior'), model(name), model(variant)]);
    await execute('VisualizationRunner', [join(specs, 'retries.viz'), model(variant),
        join(output, variant + '.vir.json'), 'scope=all']);
}

for (const name of [...studies, 'phases-f2', 'phases-f3', 'overlaps']) {
    const view = join(specs, name + '.viz');
    if (name === 'repairs') {
        for (const run of selectedRuns) {
            await execute('VisualizationRunner', [view, model('operations'),
                join(output, 'repairs-' + run.run_id + '.vir.json'), 'trajectory=' + run.run_id]);
        }
    } else {
        await execute('VisualizationRunner', [view, model(name), join(output, name + '.vir.json'), 'scope=all']);
    }
}
execFileSync('python3', [join(here, 'summarize-studies.py')], { stdio: 'inherit' });
console.log(split + ' models and views written to ' + output);

if (split === 'development') {
// Synthetic rule checks live outside the development corpus and all score inputs.
const cases = join(output, '..', 'repair-cases');
const caseScript = join(here, 'repair-cases.py');
execFileSync('python3', [caseScript, 'generate'], { stdio: 'inherit' });
await execute('BehaviorRunner', [join(specs, 'repairs.behavior'),
    join(cases, 'operations.xmi'), join(cases, 'repairs.xmi')]);
execFileSync('python3', [caseScript, 'check'], { stdio: 'inherit' });

const retryCases = join(output, '..', 'retry-cases');
const retryScript = join(here, 'retry-cases.py');
execFileSync('python3', [retryScript, 'generate'], { stdio: 'inherit' });
for (const [name, parent] of [['tracebacks', 'operations'], ['completions', 'tracebacks'],
    ['retries', 'completions']]) {
    await execute('BehaviorRunner', [join(specs, name + '.behavior'),
        join(retryCases, parent + '.xmi'), join(retryCases, name + '.xmi')]);
}
execFileSync('python3', [retryScript, 'check'], { stdio: 'inherit' });
}
