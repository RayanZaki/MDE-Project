package mde.trajectory

import java.util.List
import org.eclipse.emf.common.util.Diagnostic
import org.eclipse.emf.ecore.EObject
import org.eclipse.emf.ecore.util.Diagnostician

import static extension mde.trajectory.Dyn.*

/**
 * Section 8 of docs/transformation-definition.md. EMF validation covers the multiplicities (8.1). The OCL constraints
 * of trajectory.ecore (8.2) are evaluated by Eclipse's OCL tooling; they are mirrored here under the same names so the
 * command-line run and the tests can check them without the Eclipse OCL delegate.
 */
class Validation {
	static def List<String> validate(Context ctx) {
		val problems = <String>newArrayList
		problems.addAll(multiplicities(ctx.corpus))
		for (traj : ctx.corpus.list("trajectories")) {
			problems.addAll(constraints(traj))
		}
		problems
	}

	/** 8.1: lower bounds, containment, opposites. */
	static def List<String> multiplicities(EObject root) {
		val problems = <String>newArrayList
		val diag = Diagnostician.INSTANCE.validate(root)
		collect(diag, problems)
		problems
	}

	/** Without the Eclipse OCL delegate EMF cannot evaluate the OCL constraints and says so; constraints() covers them. */
	private static def void collect(Diagnostic d, List<String> out) {
		if (d.children.empty) {
			if (d.severity >= Diagnostic.ERROR && !d.message.startsWith("Unable to find delegate"))
				out.add("EMF: " + d.message)
		} else {
			d.children.forEach[collect(it, out)]
		}
	}

	/** 8.2: the OCL constraints, one check per name. */
	static def List<String> constraints(EObject traj) {
		val out = <String>newArrayList
		val id = traj.str("runId")
		val steps = traj.list("steps")
		for (i : 0 ..< steps.size) {
			val s = steps.get(i)
			if (i + 1 < steps.size && s.integer("index") >= steps.get(i + 1).integer("index"))
				out.add('''stepIndicesIncrease: «id» step «s.integer("index")»''')
			val isAction = s.eClass.name == "Action"
			if (isAction && i != steps.size - 1 && s.obj("observation") === null)
				out.add('''actionHasObservationUnlessLast: «id» step «s.integer("index")»''')
			if (s.eClass.name == "Observation") {
				val a = s.obj("action")
				if (a !== null && a.integer("index") >= s.integer("index"))
					out.add('''observationFollowsAction: «id» step «s.integer("index")»''')
				if ((s.enumName("exitCodeProvenance") == "MISSING") != (s.get("exitCode") === null))
					out.add('''exitCodeProvenanceConsistent: «id» step «s.integer("index")»''')
				if ((s.enumName("isErrorProvenance") == "MISSING") != (s.get("isError") === null))
					out.add('''isErrorProvenanceConsistent: «id» step «s.integer("index")»''')
			}
		}
		for (tr : traj.list("testRuns")) {
			if (tr.obj("action").enumName("kind") != "TEST")
				out.add('''actionIsTest: «id» step «tr.obj("action").integer("index")»''')
			if ((tr.enumName("statusProvenance") == "MISSING") != (tr.enumName("status") == "UNKNOWN"))
				out.add('''statusProvenanceConsistent: «id» step «tr.obj("action").integer("index")»''')
		}
		out
	}
}
