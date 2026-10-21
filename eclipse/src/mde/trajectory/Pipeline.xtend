package mde.trajectory

import java.io.File
import java.util.Arrays
import java.util.List

/** Loads every fixture of both agents, transforms it, and returns the shared canonical corpus. */
class Pipeline {
	static def Context run(File fixtures, File modelDir) {
		val ctx = new Context(new Meta(modelDir))
		val loader = new RawLoader(ctx.meta)
		val swe = new SweAgentTransform(ctx)
		val oh = new OpenHandsTransform(ctx)
		for (f : jsonFiles(new File(fixtures, "swe_agent"))) {
			swe.transform(loader.loadSweAgent(f), f.name)
		}
		for (f : jsonFiles(new File(fixtures, "openhands"))) {
			oh.transform(loader.loadOpenHands(f), f.name)
		}
		ctx
	}

	private static def List<File> jsonFiles(File dir) {
		val files = dir.listFiles[it.name.endsWith(".json")]
		if (files === null)
			return newArrayList
		Arrays.sort(files)
		files.toList
	}
}
