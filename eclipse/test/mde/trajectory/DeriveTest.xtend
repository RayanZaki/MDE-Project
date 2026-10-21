package mde.trajectory

import org.junit.Test

import static org.junit.Assert.*

class DeriveTest {
	@Test
	def void controlCharactersAreEscapedForXml() {
		assertEquals("a\\u001B[4mb\\u0000c", Derive.xmlSafe("a\u001b[4mb\u0000c"))
		assertEquals("tab\tnl\ncr\r keep é 😀", Derive.xmlSafe("tab\tnl\ncr\r keep é 😀"))
		assertEquals("\\uFFFE", Derive.xmlSafe("\uFFFE"))
		assertNull(Derive.xmlSafe(null))
	}

	@Test
	def void sweFooterIsSplitOff() {
		val f = Derive.sweFooter(
			"ZeroDivisionError: division by zero\n\n(Open file: /igseq/igseq/tree.py)\n(Current directory: /igseq)\nbash-$")
		assertEquals("ZeroDivisionError: division by zero", f.content)
		assertEquals("/igseq/igseq/tree.py", f.openFile)
		assertEquals("/igseq", f.workingDirectory)
	}

	@Test
	def void sweFooterNaMeansNoOpenFile() {
		val f = Derive.sweFooter("hello\n(Open file: n/a)\n(Current directory: /igseq)\nbash-$")
		assertEquals("hello", f.content)
		assertNull(f.openFile)
	}

	@Test
	def void textWithoutFooterIsNotAnObservationOfThisKind() {
		assertNull(Derive.sweFooter("just some text"))
		assertNull(Derive.sweFooter(null))
	}

	@Test
	def void sweIsErrorIsInferredFromText() {
		assertEquals(Boolean.TRUE, Derive.sweIsError("Traceback (most recent call last):\n  File x"))
		assertEquals(Boolean.TRUE, Derive.sweIsError("ok\nValueError: bad"))
		assertEquals(Boolean.TRUE, Derive.sweIsError("bash: foo: command not found"))
		assertEquals(Boolean.TRUE, Derive.sweIsError("== 2 failed, 11 passed in 0.60s =="))
		assertEquals(Boolean.FALSE, Derive.sweIsError("Your command ran successfully and did not produce any output."))
		assertNull(Derive.sweIsError("[File: /igseq/tree.py (342 lines total)]"))
	}

	@Test
	def void ohExitCodeAndDirectory() {
		val r = "out\n[The command completed with exit code 1.]\n[Current working directory: /workspace/r]\n[Python interpreter: /p]\n[Command finished with exit code 1]"
		assertEquals(Integer.valueOf(1), Derive.ohExitCode(r))
		assertEquals("/workspace/r", Derive.ohWorkingDirectory(r))
		assertEquals(Integer.valueOf(-1), Derive.ohExitCode("[Command finished with exit code -1]"))
		assertNull(Derive.ohExitCode("Your thought has been logged."))
		assertNull(Derive.ohWorkingDirectory("Your thought has been logged."))
	}

	@Test
	def void normalizePathStripsTheWorkingDirectory() {
		assertEquals("igseq/tree.py", Derive.normalizePath("/igseq/igseq/tree.py", "/igseq"))
		assertEquals("igseq/tree.py", Derive.normalizePath("igseq/tree.py", "/igseq"))
		assertEquals("a.py", Derive.normalizePath("./a.py", "/igseq"))
		assertEquals("/other/a.py", Derive.normalizePath("/other/a.py", "/igseq"))
		assertNull(Derive.normalizePath("n/a", "/igseq"))
		assertNull(Derive.normalizePath(null, "/igseq"))
	}

	@Test
	def void pytestSummary() {
		val s = Derive.pytestSummary("=== 2 failed, 11 passed in 0.60s ===")
		assertEquals(Integer.valueOf(11), s.passed)
		assertEquals(Integer.valueOf(2), s.failed)
		val only = Derive.pytestSummary("== 3 passed in 0.1s ==")
		assertEquals(Integer.valueOf(3), only.passed)
		assertNull(only.failed)
		assertNull(Derive.pytestSummary("no summary here"))
		assertEquals(Integer.valueOf(5), Derive.pytestSummary("1 passed\n5 passed in 1s").passed)
	}

	@Test
	def void patchFilesAreSplitWithCounts() {
		val diff = "\ndiff --git a/igseq/tree.py b/igseq/tree.py\nindex 87f626c..f4aba39 100644\n--- a/igseq/tree.py\n+++ b/igseq/tree.py\n" +
			"@@ -314,7 +314,11 @@ def f():\n         num = 1\n-        subset = [1]\n+        if x:\n+            subset = [0]\n+        else:\n+            subset = [2]\n" +
			"diff --git a/issue.md b/issue.md\nnew file mode 100644\nindex 0000000..a1dd2a5\n--- /dev/null\n+++ b/issue.md\n@@ -0,0 +1,2 @@\n+### title\n+body\n" +
			"diff --git a/old.txt b/old.txt\ndeleted file mode 100644\n--- a/old.txt\n+++ /dev/null\n@@ -1,2 +0,0 @@\n-a\n--- sql comment\n"
		val files = Derive.parsePatch(diff)
		assertEquals(3, files.size)
		assertEquals(new FileDiff("igseq/tree.py", "MODIFIED", 4, 1), files.get(0))
		assertEquals(new FileDiff("issue.md", "ADDED", 2, 0), files.get(1))
		assertEquals(new FileDiff("old.txt", "DELETED", 0, 2), files.get(2))
	}

	@Test
	def void terminationTable() {
		assertEquals("SUBMITTED", Derive.termination("submitted").name)
		assertEquals("SUBMITTED", Derive.termination("submit").name)
		assertTrue(Derive.termination("submitted_no_patch").noPatch)
		assertEquals("CONTEXT_EXHAUSTED", Derive.termination("submitted (exit_context)").name)
		assertEquals("CONTEXT_EXHAUSTED", Derive.termination("exit_context").name)
		assertEquals("STEP_LIMIT",
			Derive.termination("RuntimeError: Agent reached maximum iteration. Current iteration: 100, max iteration: 100").name)
		assertEquals("ERROR", Derive.termination("RuntimeError: something else").name)
		assertFalse(Derive.termination("early_exit").known)
		assertEquals("OTHER", Derive.termination("early_exit").name)
		assertFalse(Derive.termination(null).known)
	}

	@Test
	def void evaluationLog() {
		val log = "Applied patch\n___TESTS_SECTION___\ncollected 3 items\nPASSED t/a.py::A::one\nFAILED t/a.py::A::two - Err\nSKIPPED t/a.py::A::three\n" +
			"2 failed\n___TESTS_SECTION_END___\nPASSED outside::ignored\nAll tests passed.\n"
		val e = Derive.parseEval(log)
		assertTrue(e.hasSection)
		assertEquals(3, e.results.size)
		assertEquals(new EvalResult("t/a.py::A::one", "PASSED"), e.results.get(0))
		assertEquals(new EvalResult("t/a.py::A::two", "FAILED"), e.results.get(1))
		assertEquals("All tests passed.", e.verdict)
		val none = Derive.parseEval("nothing special\nlast line")
		assertFalse(none.hasSection)
		assertTrue(none.results.empty)
		assertEquals("last line", none.verdict)
	}
}
