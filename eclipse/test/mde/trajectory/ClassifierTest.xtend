package mde.trajectory

import java.util.Set
import org.junit.Test

import static org.junit.Assert.*

class ClassifierTest {
	static val Set<String> NONE = newHashSet
	static val Set<String> REPRO = newHashSet("reproduce.py")

	private def void assertShell(String command, Kind kind, Origin origin, Set<String> created) {
		val c = Classifier.shell(command, created)
		assertEquals(command, kind, c.kind)
		assertEquals(command, origin, c.origin)
		assertEquals(command, Prov.INFERRED, c.provenance)
	}

	private def void assertShell(String command, Kind kind, Origin origin) {
		assertShell(command, kind, origin, NONE)
	}

	// ---- SWE-agent tool commands are OBSERVED
	@Test
	def void sweToolCommands() {
		#{"open igseq/tree.py 317" -> Kind.READ, "goto 40" -> Kind.NAVIGATE, "scroll_down" -> Kind.NAVIGATE,
			"search_file \"x\"" -> Kind.SEARCH, "search_dir foo" -> Kind.SEARCH, "find_file \"tree.py\"" -> Kind.SEARCH,
			"edit 317:317\n  x = 1\nend_of_edit" -> Kind.EDIT, "create reproduce.py" -> Kind.CREATE,
			"submit" -> Kind.SUBMIT}.forEach [ cmd, kind |
			val c = Classifier.swe(cmd, NONE)
			assertEquals(cmd, kind, c.kind)
			assertEquals(cmd, Prov.OBSERVED, c.provenance)
		]
	}

	@Test
	def void sweFallsBackToShell() {
		assertEquals(Kind.TEST, Classifier.swe("pytest tests/", NONE).kind)
		assertEquals(Prov.INFERRED, Classifier.swe("pytest tests/", NONE).provenance)
		assertEquals(Kind.RUN, Classifier.swe("rm out.nex", NONE).kind)
		assertEquals(Kind.NAVIGATE, Classifier.swe("ls -F", NONE).kind)
		assertEquals(Kind.OTHER, Classifier.swe("", NONE).kind)
	}

	// ---- test runners and the origin of a test
	@Test
	def void runnersAreRepoTestSuite() {
		assertShell("pytest -x tests/test_a.py", Kind.TEST, Origin.REPO_TEST_SUITE)
		assertShell("python -m pytest tests/test_a.py", Kind.TEST, Origin.REPO_TEST_SUITE)
		assertShell("python3 -m unittest discover", Kind.TEST, Origin.REPO_TEST_SUITE)
		assertShell("cd /workspace/repo && python -m pytest t.py 2>&1 | tail -5", Kind.TEST, Origin.REPO_TEST_SUITE)
		assertShell("tox", Kind.TEST, Origin.REPO_TEST_SUITE)
		assertShell("make test", Kind.TEST, Origin.REPO_TEST_SUITE)
		assertShell("./scripts/test", Kind.TEST, Origin.REPO_TEST_SUITE)
		assertShell("python manage.py test app", Kind.TEST, Origin.REPO_TEST_SUITE)
		assertShell("timeout 60 pytest -q", Kind.TEST, Origin.REPO_TEST_SUITE)
	}

	@Test
	def void agentCreatedScriptIsAgentScript() {
		assertShell("python reproduce.py", Kind.TEST, Origin.AGENT_SCRIPT, REPRO)
		assertShell("cd /workspace/repo && python /workspace/repo/reproduce.py", Kind.TEST, Origin.AGENT_SCRIPT, REPRO)
		assertShell("PYTHONPATH=. python -u reproduce.py", Kind.TEST, Origin.AGENT_SCRIPT, REPRO)
	}

	@Test
	def void otherScriptIsPlainRun() {
		assertShell("python reproduce.py", Kind.RUN, null, NONE)
		assertShell("python -m pip install -e .", Kind.RUN, null)
		assertShell("python --version", Kind.RUN, null)
	}

	@Test
	def void adHocPython() {
		assertShell("python -c \"import a; print(a.x)\"", Kind.TEST, Origin.AD_HOC)
		assertShell("python - <<'EOF'\nprint(1)\nEOF", Kind.TEST, Origin.AD_HOC)
		assertShell("cd /w && python <<EOF\nprint(1)\nEOF", Kind.TEST, Origin.AD_HOC)
	}

	@Test
	def void testBeatsEverythingElseInACompoundCommand() {
		assertShell("grep -n foo f.py && python reproduce.py | head", Kind.TEST, Origin.AGENT_SCRIPT, REPRO)
		assertShell("python -c \"print(1)\" && pytest -q", Kind.TEST, Origin.REPO_TEST_SUITE)
	}

	// ---- everything else
	@Test
	def void searchReadNavigateRun() {
		assertShell("grep -rn \"make_seq\" --include=*.py . | head -20", Kind.SEARCH, null)
		assertShell("find . -name \"*.py\" | grep tree", Kind.SEARCH, null)
		assertShell("head -50 setup.py", Kind.READ, null)
		assertShell("sed -n '1,10p' f.py", Kind.READ, null)
		assertShell("sed -i 's/a/b/' f.py", Kind.RUN, null)
		assertShell("cd /workspace/repo && pwd", Kind.NAVIGATE, null)
		assertShell("ls -la", Kind.NAVIGATE, null)
		assertShell("git diff", Kind.RUN, null)
		assertShell("rm -f reproduce.py", Kind.RUN, null)
		assertShell("export A=1", Kind.RUN, null)
	}

	@Test
	def void writingAFileWithCatIsCreate() {
		assertShell("cat > reproduce.py << 'EOF'\nprint(1)\nEOF", Kind.CREATE, null)
		assertShell("cat f.py", Kind.READ, null)
	}

	@Test
	def void emptyIsOtherAndCdAloneIsNavigation() {
		assertShell("", Kind.OTHER, null)
		assertShell("cd /workspace/repo", Kind.NAVIGATE, null)
		assertShell("cd /workspace/repo && cd src", Kind.NAVIGATE, null)
	}

	// ---- OpenHands tools
	@Test
	def void openHandsTools() {
		assertEquals(Kind.THINK, Classifier.openHands("think", null, false, NONE).kind)
		assertEquals(Kind.PLAN, Classifier.openHands("task_tracker", null, false, NONE).kind)
		assertEquals(Kind.SUBMIT, Classifier.openHands("finish", null, false, NONE).kind)
		assertEquals(Kind.CREATE, Classifier.openHands("str_replace_editor.create", null, false, NONE).kind)
		assertEquals(Kind.EDIT, Classifier.openHands("str_replace_editor.str_replace", null, false, NONE).kind)
		assertEquals(Kind.EDIT, Classifier.openHands("str_replace_editor.insert", null, false, NONE).kind)
		assertEquals(Prov.OBSERVED, Classifier.openHands("think", null, false, NONE).provenance)
		assertEquals(Kind.TEST, Classifier.openHands("execute_bash", "pytest", false, NONE).kind)
		assertEquals(Kind.RUN, Classifier.openHands("execute_bash", "pytest", true, NONE).kind)
		assertEquals(Kind.OTHER, Classifier.openHands("browser", null, false, NONE).kind)
	}

	@Test
	def void viewDecidedByTheReply() {
		val dir = Classifier.view("Here's the files and directories up to 2 levels deep in /w", false, "/w/pkg__repo__0.3")
		assertEquals(Kind.NAVIGATE, dir.kind)
		assertEquals(Prov.OBSERVED, dir.provenance)
		assertNull(dir.note)
		val file = Classifier.view("Here's the result of running `cat -n` on /w/a.py:\n 1 x", false, "/w/a.py")
		assertEquals(Kind.READ, file.kind)
		assertEquals(Prov.OBSERVED, file.provenance)
	}

	@Test
	def void viewErrorWithRangeIsRead() {
		val c = Classifier.view("ERROR:\nInvalid `view_range` parameter: [1, 50].", true, "/w/a.py")
		assertEquals(Kind.READ, c.kind)
		assertEquals(Prov.INFERRED, c.provenance)
		assertNull(c.note)
	}

	@Test
	def void viewFallsBackToThePathAndSaysSo() {
		val none = Classifier.view(null, false, "/w/src/")
		assertEquals(Kind.NAVIGATE, none.kind)
		assertEquals("VIEW_FALLBACK", none.note)
		assertEquals(Kind.READ, Classifier.view("something else", false, "/w/a.py").kind)
		assertEquals("VIEW_FALLBACK", Classifier.view("ERROR: other", false, "/w/a.py").note)
	}

	// ---- shell scanning
	@Test
	def void segmentsRespectQuotesAndHeredocs() {
		assertEquals(#["a", "b", "c", "d"], Classifier.splitSegments("a && b; c | d").segments)
		assertEquals(#["python -c \"a; b && c\""], Classifier.splitSegments("python -c \"a; b && c\"").segments)
		val h = Classifier.splitSegments("python - <<'EOF'\nx = 1; y = 2\nEOF")
		assertEquals(#["python -"], h.segments)
		assertTrue(h.heredoc)
		assertFalse(Classifier.splitSegments("ls").heredoc)
	}

	@Test
	def void tokensRemoveQuotes() {
		assertEquals(#["python", "-c", "print(1)", "x y"], Classifier.tokens("python -c 'print(1)' \"x y\""))
	}

	@Test
	def void shellCreatedFindsRedirectedScripts() {
		assertEquals(newHashSet("repro.py"), Classifier.shellCreated("cat > /w/repro.py << 'EOF'\nprint(1)\nEOF"))
		assertEquals(newHashSet("x.py"), Classifier.shellCreated("tee -a /tmp/x.py"))
		assertEquals(newHashSet, Classifier.shellCreated("python x.py > out.txt"))
		assertEquals(newHashSet, Classifier.shellCreated("python - <<EOF\nprint(1) > a.py\nEOF"))
	}
}
