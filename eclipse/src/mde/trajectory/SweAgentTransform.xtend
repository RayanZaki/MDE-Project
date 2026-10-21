package mde.trajectory

import java.util.List
import java.util.Set
import java.util.regex.Pattern
import org.eclipse.emf.ecore.EObject

import static extension mde.trajectory.Dyn.*

/** SWE-agent raw model -> canonical model (section 3.1 of docs/transformation-definition.md). */
class SweAgentTransform extends TransformBase {
	static val FENCE = Pattern.compile("(?s)```[^\\n]*\\n(.*?)```")

	new(Context ctx) {
		super(ctx)
	}

	def EObject transform(EObject run, String fileName) {
		file = fileName
		val agent = agent("SWE_AGENT", run.str("modelName"), Prov.OBSERVED)
		val task = task(run.str("instanceId"), null)
		val traj = trajectory(runIdOf(fileName), agent, task)
		for (item : run.list("trajectory")) {
			val raw = item.integer("index")
			switch item.eClass.name {
				case "SystemItem": message(traj, "SYSTEM", item.str("systemPrompt"), raw, "system_prompt")
				case "UserItem":
					if (raw == 1)
						message(traj, "TASK", item.str("text"), raw, "text")
					else
						addObservation(traj, item, raw)
				case "AiItem": addAction(traj, item, raw)
			}
		}
		classify(traj)
		finish(traj, run.str("generatedPatch"), "generated_patch", run.str("exitStatus"),
			Boolean.TRUE == run.get("target"), run.str("evalLogs"), "eval_logs")
		traj
	}

	/** SWE-agent rows have no run ID; the fixture name ends with a content hash: <instance_id>__<hash>.json. */
	private def String runIdOf(String fileName) {
		val stem = fileName.replaceFirst("\\.json$", "")
		stem.substring(stem.lastIndexOf("__") + 2)
	}

	// ---- stage 2-3: steps and positional links

	private def void addAction(EObject traj, EObject item, Integer raw) {
		val text = item.str("text") ?: ""
		val m = FENCE.matcher(text)
		var String command = null
		var start = -1
		while (m.find) {
			command = m.group(1).trim
			start = m.start
		}
		if (command === null || command.empty) {
			message(traj, "AGENT", text, raw, "text")
			warn("NO_COMMAND", raw, "ai item without a fenced command")
			return;
		}
		action(traj, command.split("\\s+").get(0), command, text.substring(0, start), raw, "text", null)
	}

	private def void addObservation(EObject traj, EObject item, Integer raw) {
		val text = item.str("text")
		val footer = Derive.sweFooter(text)
		val obs = observation(traj, if (footer === null) text else footer.content, raw, "text", null)
		if (footer === null) {
			warn("NO_FOOTER", raw, "user item without the bash-$ footer")
		} else {
			if (footer.openFile !== null)
				obs.set("openFile", footer.openFile)
			obs.set("workingDirectory", footer.workingDirectory)
		}
		val list = steps(traj)
		val prev = if (list.size >= 2) list.get(list.size - 2) else null
		if (prev !== null && prev.isKind("Action") && prev.obj("observation") === null)
			link(prev, obs, "POSITIONAL")
		else
			warn("ORPHAN_RESULT", raw, "observation does not follow an action")
	}

	// ---- stage 4-5: classification, arguments, observation facts

	private def void classify(EObject traj) {
		val created = <String>newHashSet
		val list = steps(traj)
		for (i : 0 ..< list.size) {
			val s = list.get(i)
			if (s.isKind("Action")) {
				val command = s.str("rawCommand")
				val cl = Classifier.swe(command, created)
				setKind(s, cl, i)
				if (cl.kind == Kind.OTHER)
					warn("UNCLASSIFIED_SHELL", rawIndexOf(s), command)
				val prev = if (i > 0) list.get(i - 1) else null
				arguments(s, command, if (prev !== null && prev.isKind("Observation")) prev else null, created)
				created.addAll(Classifier.shellCreated(command))
			} else if (s.isKind("Observation")) {
				analyse(s)
			}
		}
	}

	/** Arguments and targetPath of section 3.1. openFile and cwd come from the footer of the preceding observation. */
	private def void arguments(EObject a, String command, EObject prevObs, Set<String> created) {
		val t = Classifier.tokens(command.split("\n").get(0))
		val cwd = prevObs?.str("workingDirectory")
		val open = Derive.normalizePath(prevObs?.str("openFile"), cwd)
		val tool = a.str("tool")
		var String target = null
		switch tool {
			case "open": {
				a.argument("path", at(t, 1))
				a.argument("line", at(t, 2))
				target = Derive.normalizePath(at(t, 1), cwd)
			}
			case "create": {
				a.argument("path", at(t, 1))
				target = Derive.normalizePath(at(t, 1), cwd)
				if (t.size > 1)
					created.add(Classifier.basename(t.get(1)))
			}
			case "goto": {
				a.argument("line", at(t, 1))
				target = open
			}
			case "edit": {
				a.argument("range", at(t, 1))
				target = open
			}
			case "scroll_up",
			case "scroll_down":
				target = open
			case "search_file": {
				a.argument("term", at(t, 1))
				a.argument("file", at(t, 2))
				target = if (t.size > 2) Derive.normalizePath(t.get(2), cwd) else open
			}
			case "search_dir": {
				a.argument("term", at(t, 1))
				a.argument("dir", at(t, 2))
			}
			case "find_file": {
				a.argument("name", at(t, 1))
				a.argument("dir", at(t, 2))
			}
		}
		if (target !== null)
			a.set("targetPath", target)
	}

	private static def String at(List<String> t, int i) {
		if (i < t.size) t.get(i) else null
	}

	/** No exit codes in this format: isError is guessed from the text (section 5) or stays MISSING. */
	private def void analyse(EObject obs) {
		val err = Derive.sweIsError(obs.str("content"))
		if (err !== null) {
			obs.set("isError", err)
			setProv(obs, "isErrorProvenance", Prov.INFERRED)
		}
	}
}
