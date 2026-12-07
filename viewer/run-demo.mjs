import { spawn } from 'node:child_process';
import { existsSync } from 'node:fs';
import { mkdtemp, readdir, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { delimiter, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../', import.meta.url));
const eclipse = join(root, 'eclipse');
const project = join(eclipse, 'mde.trajectory.behavior');
const generated = join(project, 'src-gen');
const plugins = resolve(process.env.ECLIPSE_PLUGINS ?? '/Applications/Eclipse.app/Contents/Eclipse/plugins');

async function javaSources(directory) {
    const entries = await readdir(directory, { withFileTypes: true });
    const sources = await Promise.all(entries.map(entry => {
        const path = join(directory, entry.name);
        if (entry.isDirectory()) return javaSources(path);
        return entry.name.endsWith('.java') ? [path] : [];
    }));
    return sources.flat();
}

async function run(command, args) {
    const executable = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, 'bin', command) : command;
    const child = spawn(executable, args, { cwd: eclipse, stdio: 'inherit' });
    const interrupt = () => child.kill('SIGINT');
    const terminate = () => child.kill('SIGTERM');
    process.on('SIGINT', interrupt);
    process.on('SIGTERM', terminate);
    try {
        return await new Promise((resolve, reject) => {
            child.once('error', reject);
            child.once('close', (code, signal) => resolve(code ?? (signal === 'SIGINT' ? 130 : 1)));
        });
    } finally {
        process.off('SIGINT', interrupt);
        process.off('SIGTERM', terminate);
    }
}

async function main(args) {
    if (args.length > 2) throw new Error('Usage: npm run demo -- [corpus.xmi] [port]');
    const [corpus = 'workbench/corpus.xmi', port = '8765'] = args;
    const input = resolve(root, corpus);
    if (!existsSync(input)) throw new Error(`Corpus missing at ${input}. Run mde.trajectory.Main in Eclipse first.`);
    if (!existsSync(join(generated, 'mde/trajectory/behavior/BehaviorStandaloneSetupGenerated.java'))) {
        throw new Error('Generated parser missing. Run GenerateBehavior.mwe2 in Eclipse first.');
    }
    if (!existsSync(plugins)) throw new Error(`Eclipse plugins folder missing at ${plugins}. Set ECLIPSE_PLUGINS to its path.`);

    const jars = (await readdir(plugins)).sort()
        .filter(name => name.endsWith('.jar') && !name.includes('.source_') && !name.startsWith('org.antlr.runtime_4'))
        .map(name => join(plugins, name));
    const sources = [
        ...(await javaSources(join(project, 'src'))),
        ...(await javaSources(generated)),
        join(root, 'viewer/BehaviorDemo.java'),
    ];
    const classes = await mkdtemp(join(tmpdir(), 'behavior-demo-'));
    try {
        const compiled = await run('javac', ['-cp', jars.join(delimiter), '-d', classes, ...sources]);
        if (compiled !== 0) return compiled;
        const classpath = [classes, generated, ...jars].join(delimiter);
        return await run('java', ['-cp', classpath, 'mde.trajectory.behavior.BehaviorDemo', input, port]);
    } finally {
        await rm(classes, { recursive: true, force: true });
    }
}

try {
    process.exitCode = await main(process.argv.slice(2));
} catch (error) {
    console.error(error.message);
    process.exitCode = 1;
}
