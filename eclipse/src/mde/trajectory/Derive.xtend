package mde.trajectory

import java.util.List
import java.util.regex.Pattern
import org.eclipse.xtend.lib.annotations.Data

/** SWE-agent observation text without its state footer. openFile is null when the footer says n/a. */
@Data
class Footer {
	String content
	String openFile
	String workingDirectory
}

@Data
class Summary {
	Integer passed
	Integer failed
}

/** changeType is a ChangeType literal name: MODIFIED, ADDED or DELETED. */
@Data
class FileDiff {
	String path
	String changeType
	int added
	int removed
}

/** name is a Termination literal name. known is false when the raw status is not in the table of section 6.3. */
@Data
class Term {
	String name
	boolean known
	boolean noPatch
}

@Data
class EvalResult {
	String id
	String status
}

@Data
class EvalLog {
	String verdict
	List<EvalResult> results
	boolean hasSection
}

/** Pure parsing and mapping rules of sections 3, 5 and 6 of docs/transformation-definition.md. */
class Derive {
	static val SWE_FOOTER = Pattern.compile(
		"(?s)^(.*?)\\s*\\(Open file: (.*?)\\)\\s*\\(Current directory: (.*?)\\)\\s*bash-\\$\\s*$")
	static val SWE_ERROR = Pattern.compile(
		"(?m)Traceback \\(most recent call last\\)|^[A-Za-z_.]*(Error|Exception): |command not found|No such file|EXECUTION FAILED|\\d+ failed")
	static val OH_EXIT_A = Pattern.compile("\\[The command completed with exit code (-?\\d+)\\.\\]")
	static val OH_EXIT_B = Pattern.compile("\\[Command finished with exit code (-?\\d+)\\]")
	static val OH_CWD = Pattern.compile("\\[Current working directory: ([^\\]]*)\\]")
	static val PASSED = Pattern.compile("(\\d+) passed")
	static val FAILED = Pattern.compile("(\\d+) failed")
	static val DIFF_HEADER = Pattern.compile("^diff --git a/(.*) b/(.*)$")
	static val EVAL_RESULT = Pattern.compile("^(PASSED|FAILED|ERROR|SKIPPED) (\\S+)")

	/**
	 * XML 1.0 cannot carry control characters other than tab, LF and CR (terminal output has ANSI escapes, 0x1b).
	 * Canonical text shows them as \\uXXXX; the raw model keeps the original and every SourceRef points back to it.
	 */
	static def String xmlSafe(String s) {
		if (s === null)
			return null
		val sb = new StringBuilder
		var i = 0
		while (i < s.length) {
			val cp = s.codePointAt(i)
			if ((cp < 32 && cp != 9 && cp != 10 && cp != 13) || cp == 0xFFFE || cp == 0xFFFF ||
				(cp >= 0xD800 && cp <= 0xDFFF))
				sb.append(String.format("\\u%04X", cp))
			else
				sb.appendCodePoint(cp)
			i = i + Character.charCount(cp)
		}
		sb.toString
	}

	// ---- observations (section 5)

	static def Footer sweFooter(String text) {
		if (text === null)
			return null
		val m = SWE_FOOTER.matcher(text)
		if (!m.matches)
			return null
		val open = m.group(2).trim
		new Footer(m.group(1), if (open == "n/a" || open.empty) null else open, m.group(3).trim)
	}

	/** true/false are INFERRED from the text; null means no evidence either way (MISSING). */
	static def Boolean sweIsError(String text) {
		if (text === null)
			return null
		if (SWE_ERROR.matcher(text).find)
			return Boolean.TRUE
		if (text.startsWith("Your command ran successfully"))
			return Boolean.FALSE
		null
	}

	static def Integer ohExitCode(String reply) {
		if (reply === null)
			return null
		var m = OH_EXIT_A.matcher(reply)
		if (m.find)
			return Integer.valueOf(m.group(1))
		m = OH_EXIT_B.matcher(reply)
		if (m.find) Integer.valueOf(m.group(1)) else null
	}

	static def String ohWorkingDirectory(String reply) {
		if (reply === null)
			return null
		val m = OH_CWD.matcher(reply)
		if (m.find) m.group(1).trim else null
	}

	/** Strips the working directory prefix so a footer path and a command path can be compared. */
	static def String normalizePath(String path, String cwd) {
		if (path === null || path.empty || path == "n/a")
			return null
		var p = path.replaceFirst("^\\./", "")
		if (cwd !== null && !cwd.empty) {
			val prefix = if (cwd.endsWith("/")) cwd else cwd + "/"
			if (p.startsWith(prefix))
				p = p.substring(prefix.length)
		}
		p
	}

	// ---- test runs (section 6.1)

	/** The last "N passed" / "N failed" in the text, i.e. the pytest summary line. null when neither occurs. */
	static def Summary pytestSummary(String text) {
		if (text === null)
			return null
		val passed = lastCount(PASSED, text)
		val failed = lastCount(FAILED, text)
		if (passed === null && failed === null) null else new Summary(passed, failed)
	}

	private static def Integer lastCount(Pattern p, String text) {
		val m = p.matcher(text)
		var Integer last = null
		while (m.find) {
			last = Integer.valueOf(m.group(1))
		}
		last
	}

	// ---- patch (section 6.2)

	static def List<FileDiff> parsePatch(String diff) {
		val out = <FileDiff>newArrayList
		var String path = null
		var type = "MODIFIED"
		var added = 0
		var removed = 0
		var inHunk = false
		for (line : diff.split("\n")) {
			val h = DIFF_HEADER.matcher(line)
			if (h.matches) {
				if (path !== null)
					out.add(new FileDiff(path, type, added, removed))
				path = h.group(2)
				type = "MODIFIED"
				added = 0
				removed = 0
				inHunk = false
			} else if (path !== null) {
				if (line.startsWith("@@")) {
					inHunk = true
				} else if (!inHunk && line.startsWith("new file mode")) {
					type = "ADDED"
				} else if (!inHunk && line.startsWith("deleted file mode")) {
					type = "DELETED"
				} else if (inHunk && line.startsWith("+")) {
					added = added + 1
				} else if (inHunk && line.startsWith("-")) {
					removed = removed + 1
				}
			}
		}
		if (path !== null)
			out.add(new FileDiff(path, type, added, removed))
		out
	}

	// ---- outcome (section 6.3)

	static def Term termination(String raw) {
		if (raw === null)
			return new Term("OTHER", false, false)
		switch raw {
			case "submitted",
			case "submit": new Term("SUBMITTED", true, false)
			case "submitted_no_patch": new Term("SUBMITTED", true, true)
			case "submitted (exit_context)",
			case "exit_context": new Term("CONTEXT_EXHAUSTED", true, false)
			default:
				if (raw.startsWith("RuntimeError: Agent reached maximum iteration"))
					new Term("STEP_LIMIT", true, false)
				else if (raw.startsWith("RuntimeError"))
					new Term("ERROR", true, false)
				else
					new Term("OTHER", false, false)
		}
	}

	// ---- evaluation (section 6.4)

	static def EvalLog parseEval(String log) {
		val lines = log.split("\n")
		var start = -1
		var end = lines.length
		for (i : 0 ..< lines.length) {
			val t = lines.get(i).trim
			if (t == "___TESTS_SECTION___" && start < 0)
				start = i
			else if (t == "___TESTS_SECTION_END___" && start >= 0 && end == lines.length)
				end = i
		}
		val results = <EvalResult>newArrayList
		if (start >= 0) {
			for (i : (start + 1) ..< end) {
				val m = EVAL_RESULT.matcher(lines.get(i))
				if (m.find)
					results.add(new EvalResult(m.group(2), m.group(1)))
			}
		}
		var String verdict = null
		for (l : lines) {
			if (!l.trim.empty)
				verdict = l.trim
		}
		new EvalLog(verdict, results, start >= 0)
	}
}
