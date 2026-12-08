import { spawn } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync } from 'node:fs';
import { mkdir, mkdtemp, readFile, readdir, rename, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { delimiter, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../', import.meta.url));
const eclipse = join(root, 'eclipse');
const project = join(eclipse, 'mde.trajectory.behavior');
const generated = join(project, 'src-gen');
const plugins = resolve(process.env.ECLIPSE_PLUGINS ?? '/Applications/Eclipse.app/Contents/Eclipse/plugins');

const yamlVersion = '3.2';
const yamlJarName = `snakeyaml-engine-${yamlVersion}.jar`;
const yamlChecksum = '88d816316a19c6e7c48b04dc7374522ad436fa51ab105407e95b991f86d21167';

async function prepareYamlParser() {
    const folder = join(project, 'lib');
    const jar = join(folder, yamlJarName);
    const checksum = bytes => createHash('sha256').update(bytes).digest('hex');
    if (existsSync(jar) && checksum(await readFile(jar)) === yamlChecksum) return jar;

    const url = `https://repo.maven.apache.org/maven2/org/snakeyaml/snakeyaml-engine/${yamlVersion}/${yamlJarName}`;
    let bytes;
    try {
        const response = await fetch(url, {signal: AbortSignal.timeout(20000)});
        if (!response.ok) throw new Error(`HTTP ${response.status}`);
        bytes = Buffer.from(await response.arrayBuffer());
    } catch (error) {
        throw new Error(`Could not download the YAML parser from ${url}: ${error.message}`);
    }
    if (checksum(bytes) !== yamlChecksum) throw new Error(`Checksum mismatch for ${yamlJarName}.`);

    await mkdir(folder, {recursive: true});
    const temporary = await mkdtemp(join(folder, '.yaml-'));
    try {
        const pending = join(temporary, yamlJarName);
        await writeFile(pending, bytes);
        await rename(pending, jar);
    } finally {
        await rm(temporary, {recursive: true, force: true});
    }
    return jar;
}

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
    if (!existsSync(plugins)) throw new Error(`Eclipse plugins folder missing at ${plugins}. Set ECLIPSE_PLUGINS to its path.`);

    const jars = (await readdir(plugins)).sort()
        .filter(name => name.endsWith('.jar') && !name.includes('.source_') && !name.startsWith('org.antlr.runtime_4'))
        .map(name => join(plugins, name));
    jars.unshift(await prepareYamlParser());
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
