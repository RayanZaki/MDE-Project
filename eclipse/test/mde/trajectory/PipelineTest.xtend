package mde.trajectory

import java.io.File
import java.nio.file.Files
import com.google.gson.JsonNull
import com.google.gson.JsonParser
import org.eclipse.emf.common.util.URI
import org.eclipse.emf.ecore.EObject
import org.junit.BeforeClass
import org.junit.Test

import static org.junit.Assert.*

import static extension mde.trajectory.Dyn.*

/**
 * Runs the whole pipeline on the committed fixtures (samples_tiny). Expected values for the shared task
 * ShawHahnLab__igseq-57 come from reading the two raw files by hand, not from the transformation's own output.
 * The working directory must be the eclipse/ project folder (Eclipse and the Maven setup both do that).
 */
class PipelineTest {
	static var Context ctx
	static val SWE_IGSEQ = "6cdd8d7683"
	static val OH_IGSEQ = "chatcmpl-2d65c7d07e958659950019c91ab75278"

	@BeforeClass
	def static void run() {
		ctx = Pipeline.run(new File("../trajectory_sampling/data/samples_tiny"), new File("model"))
	}

	private def EObject traj(String runId) {
		ctx.corpus.list("trajectories").findFirst[str("runId") == runId]
	}

	private def EObject step(EObject t, int i) {
		t.list("steps").get(i)
	}

	// ---- the whole fixture set

	@Test
	def void everyFixtureBecomesATrajectoryWithoutViolations() {
		assertEquals(12, ctx.corpus.list("trajectories").size)
		assertEquals(#[], Validation.validate(ctx))
		assertEquals(#[], ctx.warnings.all)
	}

	@Test
	def void agentsAndTasksAreSharedObjects() {
		assertEquals(3, ctx.corpus.list("agents").size)
		assertEquals(6, ctx.corpus.list("tasks").size)
		for (t : ctx.corpus.list("tasks")) {
			val families = t.list("trajectories").map[obj("agent").enumName("family")].toSet
			assertEquals(t.str("instanceId"), #{"SWE_AGENT", "OPENHANDS"}, families)
		}
	}

	@Test
	def void unifiedActionsContainNoBehavioralClassification() {
		val action = traj(SWE_IGSEQ).step(8)
		assertNull(action.eClass.getEStructuralFeature("kind"))
		assertNull(action.eClass.getEStructuralFeature("kindProvenance"))
		assertNull(traj(SWE_IGSEQ).eClass.getEStructuralFeature("testRuns"))
		assertEquals("edit", action.str("tool"))
		assertNotNull(action.str("rawCommand"))
		assertNotNull(action.obj("source"))
		val oh = traj(OH_IGSEQ).step(46)
		assertTrue(oh.list("arguments").exists[str("name") == "path"])
	}

	@Test
	def void stepIndexEqualsTheRawIndexInTheFixtures() {
		for (t : ctx.corpus.list("trajectories"))
			for (s : t.list("steps"))
				assertEquals(t.str("runId"), s.integer("index"), s.obj("source").integer("itemIndex"))
	}

	@Test
	def void everyElementCarriesItsFileInTheSourceRef() {
		for (t : ctx.corpus.list("trajectories")) {
			assertNotNull(t.obj("source").str("file"))
			assertNotNull(t.obj("outcome").obj("source").str("file"))
			for (s : t.list("steps"))
				assertEquals(t.obj("source").str("file"), s.obj("source").str("file"))
		}
	}

	@Test
	def void unresolvedPairIsUnresolvedInBothAgents() {
		for (id : #["47ea3c26b3", "chatcmpl-ad859b90c563b7e26f423dc5c1026346"])
			assertEquals(false, traj(id).obj("outcome").get("resolved"))
		assertEquals(false, traj("b870550ae4").obj("outcome").get("resolved"))
		assertEquals(true, traj("chatcmpl-d991c11159f8d04d9d79abac3fe494fc").obj("outcome").get("resolved"))
	}

	@Test
	def void resolutionAndSourcesSurviveBothFormatsAndXmiReload() {
		for (family : #["SWE_AGENT", "OPENHANDS"]) {
			for (value : #[null, Boolean.FALSE, Boolean.TRUE]) {
				val local = new Context(new Meta(new File("model")))
				val loader = new RawLoader(local.meta)
				val swe = family == "SWE_AGENT"
				val file = if (swe)
					new File("../trajectory_sampling/data/samples_tiny/swe_agent/ShawHahnLab__igseq-57__6cdd8d7683.json")
				else
					new File("../trajectory_sampling/data/samples_tiny/openhands/ShawHahnLab__igseq-57__chatcmpl-2d65c7d07e958659950019c91ab75278.json")
				val raw = if (swe) loader.loadSweAgent(file) else loader.loadOpenHands(file)
				val feature = if (swe) "target" else "resolved"
				if (value === null)
					raw.eUnset(raw.eClass.getEStructuralFeature(feature))
				else if (swe)
					raw.set(feature, value)
				else
					raw.set(feature, if (value.booleanValue) 1 else 0)
				val trajectory = if (swe) new SweAgentTransform(local).transform(raw, file.name)
					else new OpenHandsTransform(local).transform(raw, file.name)
				checkResolution(trajectory, value, feature)
				val xmi = Main.write(local, Files.createTempDirectory("trajectory-outcome-test").toFile)
				val reload = new Meta(new File("model"))
				val corpus = reload.resourceSet.getResource(URI.createFileURI(xmi.absolutePath), true).contents.head
				checkResolution(corpus.list("trajectories").head, value, feature)
			}
		}
	}

	@Test
	def void rawLoadersPreserveMissingNullAndFalseResolution() {
		val loader = new RawLoader(new Meta(new File("model")))
		for (swe : #[true, false]) {
			val fixture = if (swe)
				new File("../trajectory_sampling/data/samples_tiny/swe_agent/ShawHahnLab__igseq-57__6cdd8d7683.json")
			else
				new File("../trajectory_sampling/data/samples_tiny/openhands/ShawHahnLab__igseq-57__chatcmpl-2d65c7d07e958659950019c91ab75278.json")
			val field = if (swe) "target" else "resolved"
			val raw = JsonParser.parseString(Files.readString(fixture.toPath)).asJsonObject
			val temp = Files.createTempFile("trajectory-resolution", ".json")
			raw.remove(field)
			Files.writeString(temp, raw.toString)
			assertNull((if (swe) loader.loadSweAgent(temp.toFile) else loader.loadOpenHands(temp.toFile)).get(field))
			raw.add(field, JsonNull.INSTANCE)
			Files.writeString(temp, raw.toString)
			assertNull((if (swe) loader.loadSweAgent(temp.toFile) else loader.loadOpenHands(temp.toFile)).get(field))
			if (swe) raw.addProperty(field, Boolean.FALSE) else raw.addProperty(field, Integer.valueOf(0))
			Files.writeString(temp, raw.toString)
			assertEquals(if (swe) Boolean.FALSE else Integer.valueOf(0),
				(if (swe) loader.loadSweAgent(temp.toFile) else loader.loadOpenHands(temp.toFile)).get(field))
			Files.delete(temp)
		}
	}

	private def void checkResolution(EObject trajectory, Boolean expected, String field) {
		val outcome = trajectory.obj("outcome")
		assertEquals(expected, outcome.get("resolved"))
		assertEquals("exit_status", outcome.obj("source").str("field"))
		if (expected === null)
			assertNull(outcome.obj("resolvedSource"))
		else {
			assertEquals(field, outcome.obj("resolvedSource").str("field"))
			assertEquals(outcome.obj("source").str("file"), outcome.obj("resolvedSource").str("file"))
		}
	}

	// ---- ShawHahnLab__igseq-57, SWE-agent (15 items, 7 actions)

	@Test
	def void sweIgseqSteps() {
		val t = traj(SWE_IGSEQ)
		assertEquals(15, t.list("steps").size)
		assertEquals("SYSTEM", t.step(0).enumName("role"))
		assertEquals("TASK", t.step(1).enumName("role"))
		assertEquals("igseq", t.step(2).str("tool"))
		assertEquals("edit", t.step(8).str("tool"))
		assertTrue(t.step(8).str("rawCommand").startsWith("edit 317:317"))
	}


	@Test
	def void sweIgseqLinksAndTargets() {
		val t = traj(SWE_IGSEQ)
		assertSame(t.step(3), t.step(2).obj("observation"))
		assertEquals("POSITIONAL", t.step(3).enumName("link"))
		assertNull(t.step(14).obj("observation"))
		assertEquals("igseq/tree.py", t.step(6).str("targetPath"))
		assertNull(t.step(8).str("targetPath"))
		assertEquals(#["range"], t.step(8).list("arguments").map[str("name")])
		assertEquals("317:317", t.step(8).list("arguments").head.str("value"))
		assertEquals("/igseq/igseq/tree.py", t.step(7).str("openFile"))
		assertEquals("/igseq", t.step(7).str("workingDirectory"))
	}

	@Test
	def void sweTargetsAreExplicitCommandArguments() {
		for (t : ctx.corpus.list("trajectories").filter[obj("agent").enumName("family") == "SWE_AGENT"]) {
			for (a : t.list("steps").filter[eClass.name == "Action" && str("targetPath") !== null])
				assertTrue(a.str("rawCommand").contains(a.str("targetPath")))
		}
	}

	@Test
	def void sweIgseqObservationFacts() {
		val t = traj(SWE_IGSEQ)
		assertEquals("MISSING", t.step(3).enumName("exitCodeProvenance"))
		assertNull(t.step(3).get("exitCode"))
	}

	@Test
	def void sweIgseqPatchOutcomeEvaluation() {
		val t = traj(SWE_IGSEQ)
		val files = t.obj("patch").list("files")
		assertEquals(1, files.size)
		assertEquals("igseq/tree.py", files.head.str("path"))
		assertEquals("MODIFIED", files.head.enumName("changeType"))
		assertEquals(1, files.head.integer("linesAdded"))
		assertEquals(1, files.head.integer("linesRemoved"))
		val o = t.obj("outcome")
		assertEquals("submitted", o.str("rawExitStatus"))
		assertEquals(true, o.get("resolved"))
		val e = t.obj("evaluation")
		assertEquals("All tests passed.", e.str("verdict"))
		assertEquals(13, e.list("results").size)
		assertEquals(2, e.list("results").filter[enumName("status") == "FAILED"].size)
	}

	// ---- ShawHahnLab__igseq-57, OpenHands (77 messages, 38 tool calls)

	@Test
	def void ohIgseqSteps() {
		val t = traj(OH_IGSEQ)
		assertEquals(77, t.list("steps").size)
		assertEquals(38, t.list("steps").filter[eClass.name == "Action"].size)
		assertNull(t.step(76).obj("observation"))
		assertEquals("/workspace/ShawHahnLab__igseq__0.5/igseq/tree.py", t.step(46).str("targetPath"))
	}

	@Test
	def void ohIgseqLinksAreById() {
		val t = traj(OH_IGSEQ)
		val a = t.step(16)
		val o = t.step(17)
		assertSame(o, a.obj("observation"))
		assertEquals("BY_ID", o.enumName("link"))
		assertNotNull(a.obj("source").str("rawId"))
		assertEquals(a.obj("source").str("rawId"), o.obj("source").str("rawId"))
		assertEquals("tool_calls[0]", a.obj("source").str("field"))
	}

	@Test
	def void ohIgseqExitCodesAreObserved() {
		val t = traj(OH_IGSEQ)
		val failing = t.step(17)
		assertEquals(1, failing.integer("exitCode"))
		assertEquals("OBSERVED", failing.enumName("exitCodeProvenance"))
		assertEquals("/workspace/ShawHahnLab__igseq__0.5", failing.str("workingDirectory"))
		val view = t.step(5)
		assertNull(view.get("exitCode"))
		assertEquals("MISSING", view.enumName("exitCodeProvenance"))
	}


	@Test
	def void ohIgseqPatchOutcomeAgent() {
		val t = traj(OH_IGSEQ)
		val files = t.obj("patch").list("files")
		assertEquals(#["igseq/tree.py", "issue.md"], files.map[str("path")])
		assertEquals(#["MODIFIED", "ADDED"], files.map[enumName("changeType")])
		assertNull(t.obj("evaluation"))
		val o = t.obj("outcome")
		assertEquals(true, o.get("resolved"))
		assertEquals("INFERRED", t.obj("agent").enumName("modelNameProvenance"))
		assertEquals("OBSERVED", traj(SWE_IGSEQ).obj("agent").enumName("modelNameProvenance"))
		assertEquals(OpenHandsTransform.MODEL_NAME, t.obj("agent").str("modelName"))
	}
}
