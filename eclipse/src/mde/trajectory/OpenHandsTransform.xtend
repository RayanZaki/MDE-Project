package mde.trajectory

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.HashMap
import java.util.Map
import org.eclipse.emf.ecore.EObject

import static extension mde.trajectory.Dyn.*

/** OpenHands raw model -> unified model (section 3.2 of docs/transformation-definition.md). */
class OpenHandsTransform extends TransformBase {
	/** The rows have no model column; this is the model named on the dataset card, hence INFERRED. */
	public static val MODEL_NAME = "Qwen3-Coder-480B-A35B-Instruct"

	new(Context ctx) {
		super(ctx)
	}

	def EObject transform(EObject run, String fileName) {
		file = fileName
		val agent = agent("OPENHANDS", MODEL_NAME, Prov.INFERRED)
		val task = task(run.str("instanceId"), run.str("repo"))
		val traj = trajectory(run.str("trajectoryId"), agent, task)
		val callById = new HashMap<String, EObject>
		for (msg : run.list("trajectory")) {
			val raw = msg.integer("index")
			switch msg.enumName("role") {
				case "system": message(traj, "SYSTEM", msg.str("content"), raw, "content")
				case "user": message(traj, "TASK", msg.str("content"), raw, "content")
				case "assistant": addAssistant(traj, msg, raw, callById)
				case "tool": addObservation(traj, msg, raw, callById)
			}
		}
		for (step : steps(traj))
			if (step.isKind("Observation")) analyse(step)
		val resolved = run.integer("resolved")
		finish(traj, run.str("modelPatch"), "model_patch", run.str("exitStatus"), if (resolved === null) null else Boolean.valueOf(resolved != 0), "resolved",
			null, null)
		traj
	}

	// ---- stage 2-3: steps and links by tool-call ID

	private def void addAssistant(EObject traj, EObject msg, Integer raw, Map<String, EObject> callById) {
		val calls = msg.list("toolCalls")
		if (calls.empty) {
			message(traj, "AGENT", msg.str("content"), raw, "content")
			return;
		}
		for (k : 0 ..< calls.size) {
			val call = calls.get(k)
			val id = call.str("id")
			val field = '''tool_calls[«k»]'''
			val args = parseArguments(call.str("arguments"), raw)
			val fn = call.str("functionName")
			val sub = jstr(args, "command")
			val tool = if (fn == "str_replace_editor" && sub !== null) fn + "." + sub else fn
			val rawCommand = switch fn {
				case "execute_bash": sub
				case "str_replace_editor": (sub ?: "") + " " + (jstr(args, "path") ?: "")
				default: if (args === null) call.str("arguments") else null
			}
			val a = action(traj, tool, rawCommand, if (k == 0) msg.str("content") else null, raw, field, id)
			if (args !== null) {
				for (e : args.entrySet)
					a.argument(e.key, text(e.value))
				if (fn == "str_replace_editor" && jstr(args, "path") !== null)
					a.set("targetPath", jstr(args, "path"))
			}
			if (id !== null)
				callById.put(id, a)
		}
	}

	private def void addObservation(EObject traj, EObject msg, Integer raw, Map<String, EObject> callById) {
		val id = msg.str("toolCallId")
		val obs = observation(traj, msg.str("content"), raw, "content", id)
		val a = if (id === null) null else callById.get(id)
		if (a === null)
			warn("ORPHAN_RESULT", raw, "tool result " + id + " matches no call")
		else
			link(a, obs, "BY_ID")
	}

	private def JsonObject parseArguments(String json, Integer raw) {
		try {
			JsonParser.parseString(json).asJsonObject
		} catch (Exception e) {
			warn("BAD_ARGUMENTS", raw, "tool-call arguments are not a JSON object")
			null
		}
	}

	/** Extract the recorded exit code and working directory without classifying the result. */
	private def void analyse(EObject obs) {
		val tool = obs.obj("action")?.str("tool")
		val content = obs.str("content")
		val cwd = Derive.ohWorkingDirectory(content)
		if (cwd !== null)
			obs.set("workingDirectory", cwd)
		val exit = if (tool == "execute_bash") Derive.ohExitCode(content) else null
		if (exit !== null) {
			obs.set("exitCode", exit)
			setProv(obs, "exitCodeProvenance", Prov.OBSERVED)
		}
	}

	// ---- JSON helpers

	private static def String jstr(JsonObject o, String key) {
		if (o === null || !o.has(key) || o.get(key).jsonNull) null else text(o.get(key))
	}

	private static def String text(JsonElement e) {
		if (e.jsonPrimitive) e.asString else e.toString
	}
}
