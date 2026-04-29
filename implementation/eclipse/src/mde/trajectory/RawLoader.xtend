package mde.trajectory

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.eclipse.emf.ecore.EObject

import static extension mde.trajectory.Dyn.*

/**
 * JSON fixture -> raw-trace model (swe_agent_raw.ecore / openhands_raw.ecore). Values are copied 1:1;
 * nothing is parsed. The one exception: eval_logs moved to a sibling file by the sampler is read back in,
 * so the raw model holds the log text, with evalLogsFile kept for provenance.
 */
class RawLoader {
	val Dyn swe
	val Dyn oh

	new(Meta meta) {
		swe = new Dyn(meta.sweAgent)
		oh = new Dyn(meta.openHands)
	}

	def EObject loadSweAgent(File f) {
		val row = read(f)
		val run = swe.create("SweAgentRun")
		run.set("sourceFile", f.name)
		copy(run, "instanceId", str(row, "instance_id"))
		copy(run, "modelName", str(row, "model_name"))
		copy(run, "exitStatus", str(row, "exit_status"))
		copy(run, "generatedPatch", str(row, "generated_patch"))
		copy(run, "evalLogs", str(row, "eval_logs"))
		copy(run, "evalLogsFile", str(row, "eval_logs_file"))
		if (row.has("target") && !row.get("target").jsonNull)
			run.set("target", row.get("target").asBoolean)
		val side = run.str("evalLogsFile")
		if (run.str("evalLogs") === null && side !== null) {
			val sibling = new File(f.parentFile, side)
			if (sibling.isFile)
				run.set("evalLogs", new String(Files.readAllBytes(sibling.toPath), StandardCharsets.UTF_8))
		}
		var i = 0
		for (e : row.getAsJsonArray("trajectory")) {
			val it = e.asJsonObject
			val role = str(it, "role")
			val item = switch role {
				case "system": swe.create("SystemItem")
				case "user": swe.create("UserItem")
				case "ai": swe.create("AiItem")
				default: throw new IllegalArgumentException('''«f.name»: item «i» has unknown role «role»''')
			}
			item.set("index", i)
			if (has(it, "mask"))
				item.set("mask", it.get("mask").asBoolean)
			copy(item, "systemPrompt", str(it, "system_prompt"))
			copy(item, "cutoffDate", str(it, "cutoff_date"))
			copy(item, "text", str(it, "text"))
			run.add("trajectory", item)
			i = i + 1
		}
		run
	}

	def EObject loadOpenHands(File f) {
		val row = read(f)
		val run = oh.create("OpenHandsRun")
		run.set("sourceFile", f.name)
		copy(run, "trajectoryId", str(row, "trajectory_id"))
		copy(run, "instanceId", str(row, "instance_id"))
		copy(run, "repo", str(row, "repo"))
		copy(run, "modelPatch", str(row, "model_patch"))
		copy(run, "exitStatus", str(row, "exit_status"))
		if (has(row, "resolved"))
			run.set("resolved", row.get("resolved").asInt)
		if (has(row, "gen_tests_correct"))
			run.set("genTestsCorrect", row.get("gen_tests_correct").asDouble)
		if (has(row, "pred_passes_gen_tests"))
			run.set("predPassesGenTests", row.get("pred_passes_gen_tests").asDouble)
		for (e : row.getAsJsonArray("tools")) {
			val t = e.asJsonObject
			val fn = if (has(t, "function")) t.getAsJsonObject("function") else new JsonObject
			val spec = oh.create("ToolSpec")
			copy(spec, "type", str(t, "type"))
			copy(spec, "name", str(fn, "name"))
			copy(spec, "description", str(fn, "description"))
			if (has(fn, "parameters"))
				spec.set("parametersJson", fn.get("parameters").toString)
			run.add("tools", spec)
		}
		var i = 0
		for (e : row.getAsJsonArray("trajectory")) {
			val m = e.asJsonObject
			val msg = oh.create("ChatMessage")
			msg.set("index", i)
			msg.set("role", oh.lit("ChatRole", str(m, "role")))
			copy(msg, "content", str(m, "content"))
			copy(msg, "name", str(m, "name"))
			copy(msg, "toolCallId", str(m, "tool_call_id"))
			if (has(m, "tool_calls"))
				for (c : m.getAsJsonArray("tool_calls")) {
					val tc = c.asJsonObject
					val fn = tc.getAsJsonObject("function")
					val call = oh.create("ToolCall")
					copy(call, "id", str(tc, "id"))
					copy(call, "type", str(tc, "type"))
					copy(call, "functionName", str(fn, "name"))
					copy(call, "arguments", str(fn, "arguments"))
					msg.add("toolCalls", call)
				}
			run.add("trajectory", msg)
			i = i + 1
		}
		run
	}

	private def JsonObject read(File f) {
		val r = Files.newBufferedReader(f.toPath, StandardCharsets.UTF_8)
		try {
			JsonParser.parseReader(r).asJsonObject
		} finally {
			r.close
		}
	}

	private static def boolean has(JsonObject o, String key) {
		o.has(key) && !o.get(key).jsonNull
	}

	static def String str(JsonObject o, String key) {
		if (has(o, key)) {
			val JsonElement e = o.get(key)
			e.asString
		} else
			null
	}

	private static def void copy(EObject o, String feature, String value) {
		if (value !== null)
			o.set(feature, value)
	}
}
