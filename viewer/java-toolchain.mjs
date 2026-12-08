import { spawn } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync } from 'node:fs';
import { mkdir, mkdtemp, readFile, readdir, rename, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { delimiter, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

// Shared javac/JVM plumbing for the scripts that run the modeling pipeline
// outside Eclipse. The Eclipse plugins folder supplies Xtext, EMF and Guice.
export const root = fileURLToPath(new URL('../', import.meta.url));
export const eclipse = join(root, 'eclipse');
export const project = join(eclipse, 'mde.trajectory.behavior');
export const generated = join(project, 'src-gen');
export const workbench = join(root, 'workbench');
export const plugins = resolve(process.env.ECLIPSE_PLUGINS ?? '/Applications/Eclipse.app/Contents/Eclipse/plugins');

const yamlVersion = '3.2';
const yamlJarName = `snakeyaml-engine-${yamlVersion}.jar`;
const yamlChecksum = '88d816316a19c6e7c48b04dc7374522ad436fa51ab105407e95b991f86d21167';

export async function prepareYamlParser() {
    const folder = join(project, 'lib');
    const jar = join(folder, yamlJarName);
    const checksum = bytes => createHash('sha256').update(bytes).digest('hex');
    if (existsSync(jar) && checksum(await readFile(jar)) === yamlChecksum) return jar;

    const url = `https://repo.maven.apache.org/maven2/org/snakeyaml/snakeyaml-engine/${yamlVersion}/${yamlJarName}`;
    let bytes;
    try {
        const response = await fetch(url, { signal: AbortSignal.timeout(20000) });
        if (!response.ok) throw new Error(`HTTP ${response.status}`);
        bytes = Buffer.from(await response.arrayBuffer());
    } catch (error) {
        throw new Error(`Could not download the YAML parser from ${url}: ${error.message}`);
    }
    if (checksum(bytes) !== yamlChecksum) throw new Error(`Checksum mismatch for ${yamlJarName}.`);

    await mkdir(folder, { recursive: true });
    const temporary = await mkdtemp(join(folder, '.yaml-'));
    try {
        const pending = join(temporary, yamlJarName);
        await writeFile(pending, bytes);
        await rename(pending, jar);
    } finally {
        await rm(temporary, { recursive: true, force: true });
    }
    return jar;
}

export async function dependencyJars() {
    if (!existsSync(plugins)) throw new Error(`Eclipse plugins folder missing at ${plugins}. Set ECLIPSE_PLUGINS to its path.`);
    const jars = (await readdir(plugins)).sort()
        .filter(name => name.endsWith('.jar') && !name.includes('.source_')
            && !name.startsWith('org.gradle.toolingapi_') && !name.startsWith('org.antlr.runtime_4'))
        .map(name => join(plugins, name));
    jars.unshift(await prepareYamlParser());
    return jars;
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

export async function run(command, args, options = {}) {
    const executable = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, 'bin', command) : command;
    const child = spawn(executable, args, { cwd: eclipse, stdio: options.stdio ?? 'inherit' });
    const interrupt = () => child.kill('SIGINT');
    const terminate = () => child.kill('SIGTERM');
    process.on('SIGINT', interrupt);
    process.on('SIGTERM', terminate);
    try {
        return await new Promise((resolvePromise, reject) => {
            child.once('error', reject);
            child.once('close', (code, signal) => resolvePromise(code ?? (signal === 'SIGINT' ? 130 : 1)));
        });
    } finally {
        process.off('SIGINT', interrupt);
        process.off('SIGTERM', terminate);
    }
}

/** Compiles the behavior project once per process and returns the classpath. */
export async function compile(sources = []) {
    const jars = await dependencyJars();
    const files = [
        ...(await javaSources(join(project, 'src'))),
        ...(await javaSources(generated)),
        ...sources,
    ];
    const classes = await mkdtemp(join(tmpdir(), 'mde-java-'));
    process.once('exit', () => rm(classes, { recursive: true, force: true }));
    const compiled = await run('javac', ['-cp', jars.join(delimiter), '-d', classes, ...files]);
    if (compiled !== 0) throw new Error('Compilation failed.');
    return [classes, generated, ...jars].join(delimiter);
}

const classpaths = new Map();
export function classpathFor(...sources) {
    const key = sources.join('\0');
    if (!classpaths.has(key)) classpaths.set(key, compile(sources));
    return classpaths.get(key);
}

export async function runMain(mainClass, args, sources = []) {
    return run('java', ['-cp', await classpathFor(...sources), mainClass, ...args]);
}
