package mde.trajectory

import java.io.File
import java.util.TreeMap
import org.eclipse.emf.common.util.URI

import static extension mde.trajectory.Dyn.*

/**
 * Raw traces -> canonical corpus (docs/transformation-definition.md).
 *
 *   --fixtures DIR   folder with swe_agent/ and openhands/ JSON files   (default ../trajectory_sampling/data/samples_tiny)
 *   --models DIR     folder with the three .ecore files                 (default model)
 *   --out DIR        where corpus.xmi is written                        (default ../trajectory_sampling/data/models)
 *
 * Defaults assume the working directory is the eclipse/ project folder, which is Eclipse's default for a Java run.
 * Exit code 1 if the canonical model violates a multiplicity or constraint of section 8.
 */
class Main {
	def static void main(String[] args) {
		var fixtures = "../trajectory_sampling/data/samples_tiny"
		var models = "model"
		var out = "../trajectory_sampling/data/models"
		var i = 0
		while (i + 1 < args.length) {
			switch args.get(i) {
				case "--fixtures": fixtures = args.get(i + 1)
				case "--models": models = args.get(i + 1)
				case "--out": out = args.get(i + 1)
				default: throw new IllegalArgumentException("Unknown option " + args.get(i))
			}
			i = i + 2
		}
		val ctx = Pipeline.run(new File(fixtures), new File(models))
		val problems = Validation.validate(ctx)
		val xmi = write(ctx, new File(out))
		report(ctx, problems, xmi)
		if (!problems.empty)
			System.exit(1)
	}

	static def File write(Context ctx, File outDir) {
		outDir.mkdirs
		val f = new File(outDir, "corpus.xmi")
		val res = ctx.meta.resourceSet.createResource(URI.createFileURI(f.absolutePath))
		res.contents.add(ctx.corpus)
		res.save(null)
		f
	}

	static def void report(Context ctx, Iterable<String> problems, File xmi) {
		for (t : ctx.corpus.list("trajectories")) {
			val steps = t.list("steps")
			val kinds = new TreeMap<String, Integer>
			steps.filter[eClass.name == "Action"].forEach[kinds.merge(enumName("kind"), 1, [a, b|a + b])]
			val origins = new TreeMap<String, Integer>
			t.list("testRuns").forEach[origins.merge(enumName("origin"), 1, [a, b|a + b])]
			val patch = t.obj("patch")
			val o = t.obj("outcome")
			println('''«t.str("runId")»  «t.obj("task").str("instanceId")»  «t.obj("agent").enumName("family")»  steps=«steps.size»''')
			println('''    actions «kinds»  tests «origins»  patch files=«IF patch === null»0«ELSE»«patch.list("files").size»«ENDIF»  «o.enumName("termination")» resolved=«o.get("resolved")»''')
		}
		println('''

			«ctx.corpus.list("trajectories").size» trajectories, «ctx.corpus.list("agents").size» agents, «ctx.corpus.list("tasks").size» tasks -> «xmi»''')
		val counts = ctx.warnings.counts
		println('''warnings: «IF counts.empty»none«ELSE»«counts»«ENDIF»''')
		ctx.warnings.all.take(25).forEach[println(it)]
		if (ctx.warnings.all.size > 25)
			println('''... «ctx.warnings.all.size - 25» more''')
		println('''validation problems: «problems.size»''')
		problems.take(25).forEach[println("  " + it)]
	}
}
