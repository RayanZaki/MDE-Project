import { spawnSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import { delimiter, join } from 'node:path';
import { dependencyJars, generated, project } from './java-toolchain.mjs';

async function main() {
    const workflow = 'src/mde/trajectory/behavior/GenerateBehavior.mwe2';
    const antlr = join(project, '.antlr-generator-3.2.0-patch.jar');
    const java = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, 'bin', 'java') : 'java';
    const jars = await dependencyJars();
    const classpath = [join(project, 'src'), antlr, ...jars].join(delimiter);
    const result = spawnSync(java, [
        '-cp', classpath, 'org.eclipse.emf.mwe2.launch.runtime.Mwe2Launcher', workflow,
    ], { cwd: project, stdio: 'inherit' });

    if (result.error) throw result.error;
    if (result.status !== 0) throw new Error('The MWE2 parser generation failed.');
    const parser = join(generated, 'mde/trajectory/behavior/BehaviorStandaloneSetupGenerated.java');
    if (!existsSync(parser)) throw new Error('MWE2 completed without producing the expected parser.');
    console.log('DSL parser generated. Run npm run demo to open the workbench.');
}

main().catch(error => {
    console.error(error.message);
    process.exitCode = 1;
});
