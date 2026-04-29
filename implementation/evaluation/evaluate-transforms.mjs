import { execFileSync } from 'node:child_process';
import { mkdtemp, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { root, workbench, runMain } from '../viewer/java-toolchain.mjs';

const folder = await mkdtemp(join(tmpdir(), 'trajectory-eval-'));
const corpus = join(workbench, 'corpus.xmi');
const model = name => join(folder, name + '.xmi');
try {
    // A successful retry should produce no UnresolvedRetry event.
    const check = code => `<steps kind="Verify"><fields name="command" value="pytest"/>
        <fields name="outcome" value="${code}"/></steps>`;
    await writeFile(model('retry-input'), `<b:BehaviorCorpus xmlns:b="http://mde-project/behavior/sequence/1.0">
        <trajectories>${check(1)}${check(0)}</trajectories></b:BehaviorCorpus>`);
    for (const [name, parent, output = name] of [
        ['classify'], ['repair', 'classify'], ['repair-loops', 'classify'], ['tool-phases'],
        ['command-phases', 'tool-phases'], ['phases', 'command-phases'],
        ['detectors', 'phases'], ['detectors', 'retry-input', 'retry-output'],
    ]) {
        const specs = ['classify', 'repair', 'repair-loops'].includes(name)
            ? join(root, 'examples/behavior') : join(workbench, 'files');
        const status = await runMain('mde.trajectory.behavior.BehaviorRunner',
            [join(specs, name + '.behavior'), parent ? model(parent) : corpus, model(output)]);
        if (status !== 0) throw new Error('Transformation failed: ' + name);
    }
    execFileSync('python3', [join(root, 'evaluation/score-transforms.py'), corpus, folder], { stdio: 'inherit' });
} finally {
    await rm(folder, { recursive: true, force: true });
}
