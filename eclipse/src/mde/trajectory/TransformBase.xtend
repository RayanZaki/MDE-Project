package mde.trajectory

import java.util.IdentityHashMap
import java.util.List
import java.util.Map
import org.eclipse.emf.ecore.EObject

import static extension mde.trajectory.Dyn.*

/**
 * Everything the two raw-to-canonical transformations share: building canonical elements with a SourceRef
 * on each, and the derivations that work on the canonical model only (stages 4-6 of the pipeline).
 */
abstract class TransformBase {
	protected val Context ctx
	protected val Dyn c
	/** Test origin of each TEST action, kept until the TestRun is derived. */
	protected val Map<EObject, Origin> origins = new IdentityHashMap
	protected var String file

	new(Context ctx) {
		this.ctx = ctx
		this.c = ctx.canon
	}

	// ---- building blocks

	protected def EObject ref(Integer itemIndex, String field, String rawId) {
		val r = c.create("SourceRef")
		r.set("file", file)
		if (itemIndex !== null)
			r.set("itemIndex", itemIndex)
		if (field !== null)
			r.set("field", field)
		if (rawId !== null)
			r.set("rawId", rawId)
		r
	}

	protected def void setProv(EObject o, String feature, Prov p) {
		o.set(feature, c.lit("Provenance", p.name))
	}

	protected def void warn(String code, Integer index, String detail) {
		ctx.warnings.add(code, file, index, detail)
	}

	protected def EObject agent(String family, String modelName, Prov modelNameProvenance) {
		ctx.agents.computeIfAbsent(family + "|" + modelName, [
			val a = c.create("Agent")
			a.set("family", c.lit("AgentFamily", family))
			a.set("modelName", modelName)
			setProv(a, "modelNameProvenance", modelNameProvenance)
			ctx.corpus.add("agents", a)
			a
		])
	}

	protected def EObject task(String instanceId, String repo) {
		ctx.tasks.computeIfAbsent(instanceId, [
			val t = c.create("Task")
			t.set("instanceId", instanceId)
			if (repo !== null)
				t.set("repo", repo)
			ctx.corpus.add("tasks", t)
			t
		])
	}

	protected def EObject trajectory(String runId, EObject agent, EObject task) {
		val t = c.create("Trajectory")
		t.set("runId", runId)
		t.set("agent", agent)
		t.set("task", task)
		t.set("source", ref(null, null, null))
		ctx.corpus.add("trajectories", t)
		t
	}

	protected def List<EObject> steps(EObject traj) {
		traj.list("steps")
	}

	private def EObject addStep(EObject traj, EObject step, Integer rawIndex, String field, String rawId) {
		step.set("index", steps(traj).size)
		step.set("source", ref(rawIndex, field, rawId))
		traj.add("steps", step)
		step
	}

	protected def EObject message(EObject traj, String role, String text, Integer rawIndex, String field) {
		val m = c.create("Message")
		m.set("role", c.lit("MessageRole", role))
		if (text !== null)
			m.set("text", Derive.xmlSafe(text))
		addStep(traj, m, rawIndex, field, null)
	}

	protected def EObject action(EObject traj, String tool, String rawCommand, String thought, Integer rawIndex,
		String field, String rawId) {
		val a = c.create("Action")
		a.set("tool", tool)
		if (rawCommand !== null)
			a.set("rawCommand", Derive.xmlSafe(rawCommand))
		if (thought !== null && !thought.trim.empty)
			a.set("thought", Derive.xmlSafe(thought.trim))
		addStep(traj, a, rawIndex, field, rawId)
	}

	/** Provenance of the derived values starts as MISSING; the format-specific analysis upgrades it. */
	protected def EObject observation(EObject traj, String content, Integer rawIndex, String field, String rawId) {
		val o = c.create("Observation")
		if (content !== null)
			o.set("content", Derive.xmlSafe(content))
		setProv(o, "exitCodeProvenance", Prov.MISSING)
		setProv(o, "isErrorProvenance", Prov.MISSING)
		addStep(traj, o, rawIndex, field, rawId)
	}

	protected def void link(EObject action, EObject obs, String linkKind) {
		action.set("observation", obs)
		obs.set("link", c.lit("LinkKind", linkKind))
	}

	protected def void argument(EObject action, String name, String value) {
		if (value !== null) {
			val a = c.create("Argument")
			a.set("name", name)
			a.set("value", Derive.xmlSafe(value))
			action.add("arguments", a)
		}
	}

	protected def void setKind(EObject action, Classification cl, int stepIndex) {
		action.set("kind", c.lit("ActionKind", cl.kind.name))
		setProv(action, "kindProvenance", cl.provenance)
		if (cl.origin !== null)
			origins.put(action, cl.origin)
		if (cl.note == "VIEW_FALLBACK")
			warn("VIEW_FALLBACK", rawIndexOf(action), "kind decided by the path heuristic: " + action.str("rawCommand"))
	}

	protected def Integer rawIndexOf(EObject step) {
		step.obj("source").integer("itemIndex")
	}

	protected def boolean isKind(EObject step, String className) {
		step.eClass.name == className
	}

	// ---- derivations on the canonical model (stages 5-6)

	protected def void finish(EObject traj, String patchText, String patchField, String rawStatus, boolean resolved,
		String evalText, String evalField) {
		deriveTestRuns(traj)
		derivePatch(traj, patchText, patchField)
		deriveOutcome(traj, rawStatus, resolved, patchText)
		deriveEvaluation(traj, evalText, evalField)
		warnDanglingActions(traj)
	}

	/** An action without an observation is fine only as the last step of the run. */
	private def void warnDanglingActions(EObject traj) {
		val list = steps(traj)
		for (i : 0 ..< list.size) {
			val s = list.get(i)
			if (s.isKind("Action") && s.obj("observation") === null && i != list.size - 1)
				warn("DANGLING_CALL", rawIndexOf(s), s.str("tool") + " has no result")
		}
	}

	private def void deriveTestRuns(EObject traj) {
		for (s : steps(traj)) {
			if (s.isKind("Action") && s.enumName("kind") == "TEST") {
				val tr = c.create("TestRun")
				tr.set("action", s)
				tr.set("origin", c.lit("TestOrigin", origins.getOrDefault(s, Origin.AD_HOC).name))
				setProv(tr, "originProvenance", Prov.INFERRED)
				var String status = null
				var Prov provenance = Prov.MISSING
				val obs = s.obj("observation")
				if (obs !== null) {
					val exit = obs.integer("exitCode")
					val summary = Derive.pytestSummary(obs.str("content"))
					val isError = obs.get("isError") as Boolean
					if (exit !== null) {
						status = if (exit.intValue == 0) "PASSED" else "FAILED"
						provenance = Prov.OBSERVED
					} else if (summary !== null) {
						status = if (summary.failed !== null && summary.failed > 0) "FAILED" else "PASSED"
						provenance = Prov.OBSERVED
					} else if (isError !== null) {
						status = if (isError.booleanValue) "FAILED" else "PASSED"
						provenance = Prov.INFERRED
					}
					if (summary !== null) {
						if (summary.passed !== null)
							tr.set("passed", summary.passed)
						if (summary.failed !== null)
							tr.set("failed", summary.failed)
					}
				}
				tr.set("status", c.lit("TestStatus", status ?: "UNKNOWN"))
				setProv(tr, "statusProvenance", provenance)
				traj.add("testRuns", tr)
			}
		}
	}

	private def void derivePatch(EObject traj, String patchText, String patchField) {
		if (patchText === null || patchText.trim.empty)
			return;
		val p = c.create("Patch")
		p.set("diff", Derive.xmlSafe(patchText))
		p.set("source", ref(null, patchField, null))
		for (fd : Derive.parsePatch(patchText)) {
			val fc = c.create("FileChange")
			fc.set("path", fd.path)
			fc.set("changeType", c.lit("ChangeType", fd.changeType))
			fc.set("linesAdded", fd.added)
			fc.set("linesRemoved", fd.removed)
			p.add("files", fc)
		}
		traj.set("patch", p)
	}

	private def void deriveOutcome(EObject traj, String rawStatus, boolean resolved, String patchText) {
		val term = Derive.termination(rawStatus)
		val o = c.create("Outcome")
		if (rawStatus !== null)
			o.set("rawExitStatus", rawStatus)
		o.set("termination", c.lit("Termination", term.name))
		setProv(o, "terminationProvenance", if (rawStatus === null) Prov.MISSING else Prov.INFERRED)
		o.set("resolved", resolved)
		o.set("source", ref(null, "exit_status", null))
		traj.set("outcome", o)
		if (!term.known)
			warn("UNKNOWN_STATUS", null, '''exit_status «rawStatus»''')
		if (term.name == "SUBMITTED" && (patchText === null || patchText.trim.empty))
			warn("NO_PATCH", null, '''exit_status «rawStatus» but no patch''')
	}

	private def void deriveEvaluation(EObject traj, String evalText, String evalField) {
		if (evalText === null || evalText.trim.empty)
			return;
		val log = Derive.parseEval(evalText)
		val e = c.create("Evaluation")
		if (log.verdict !== null)
			e.set("verdict", Derive.xmlSafe(log.verdict))
		e.set("source", ref(null, evalField, null))
		for (r : log.results) {
			val tr = c.create("TestResult")
			tr.set("testId", Derive.xmlSafe(r.id))
			tr.set("status", c.lit("TestStatus", r.status))
			e.add("results", tr)
		}
		traj.set("evaluation", e)
		if (!log.hasSection)
			warn("NO_EVAL_SECTION", null, "eval_logs has no ___TESTS_SECTION___ markers")
	}
}
