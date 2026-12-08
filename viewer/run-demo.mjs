import { existsSync } from 'node:fs';
import { join, resolve } from 'node:path';

import { generated, root, runMain, prepareYamlParser } from './java-toolchain.mjs';

async function main(args) {
    if (args.length === 1 && args[0] === '--prepare') {
        console.log(await prepareYamlParser());
        return 0;
    }
    if (args.length > 2) throw new Error('Usage: npm run demo -- [corpus.xmi] [port] or npm run demo -- --prepare');
    const [corpus = 'workbench/corpus.xmi', port = '8765'] = args;
    const input = resolve(root, corpus);
    if (!existsSync(input)) throw new Error(`Corpus missing at ${input}. Run mde.trajectory.Main in Eclipse first.`);
    if (!existsSync(join(generated, 'mde/trajectory/behavior/BehaviorStandaloneSetupGenerated.java'))) {
        throw new Error('Generated parser missing. Run GenerateBehavior.mwe2 in Eclipse first.');
    }
    return runMain('mde.trajectory.behavior.BehaviorDemo', [input, port], [join(root, 'viewer/BehaviorDemo.java')]);
}

try {
    process.exitCode = await main(process.argv.slice(2));
} catch (error) {
    console.error(error.message);
    process.exitCode = 1;
}
