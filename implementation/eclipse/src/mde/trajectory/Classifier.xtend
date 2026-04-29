package mde.trajectory

import java.util.HashSet
import java.util.List
import java.util.Set
import java.util.regex.Pattern
import org.eclipse.xtend.lib.annotations.Data
import org.eclipse.xtext.xbase.lib.Procedures.Procedure0

/** Literals mirror the enums of trajectory.ecore, so a value maps to its EMF literal by name. */
enum Kind {
	READ,
	SEARCH,
	NAVIGATE,
	EDIT,
	CREATE,
	RUN,
	TEST,
	THINK,
	PLAN,
	SUBMIT,
	OTHER
}

enum Origin {
	REPO_TEST_SUITE,
	AGENT_SCRIPT,
	AD_HOC
}

enum Prov {
	OBSERVED,
	INFERRED,
	MISSING
}

/** note is "VIEW_FALLBACK" when an OpenHands view was decided by the path heuristic, else null. */
@Data
class Classification {
	Kind kind
	Prov provenance
	Origin origin
	String note
}

@Data
class Split {
	List<String> segments
	boolean heredoc
}

/** Section 4 of docs/internal/transformation-definition.md: which ActionKind a tool call or shell command is. */
class Classifier {
	static val RUNNER_PROGRAMS = #{"pytest", "py.test", "tox", "nosetests", "nose2"}
	static val RUNNER_MODULES = #{"pytest", "unittest", "nose", "nose2"}
	static val SEARCH_PROGRAMS = #{"grep", "egrep", "fgrep", "rg", "ag", "ack", "find", "locate"}
	static val READ_PROGRAMS = #{"cat", "head", "tail", "less", "more", "wc", "bat"}
	static val NAVIGATE_PROGRAMS = #{"ls", "pwd", "tree"}
	static val ENV_ASSIGNMENT = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*=.*")
	static val PYTHON = Pattern.compile("^python(3(\\.\\d+)?)?$")
	static val TEST_SCRIPT = Pattern.compile("^(\\./)?scripts/test(\\.sh)?$")
	static val REDIRECT_TARGET = Pattern.compile(">>?\\s*([^\\s;&|<>\"']+\\.py)\\b")
	static val TEE_TARGET = Pattern.compile("\\btee\\s+(?:-a\\s+)?([^\\s;&|]+\\.py)\\b")

	// ---- SWE-agent: the first word is a tool command or a plain shell command (section 4.1, 4.2)

	static def Classification swe(String command, Set<String> created) {
		val first = command.trim.split("\\s+").get(0)
		switch first {
			case "open": observed(Kind.READ)
			case "goto",
			case "scroll_up",
			case "scroll_down": observed(Kind.NAVIGATE)
			case "search_file",
			case "search_dir",
			case "find_file": observed(Kind.SEARCH)
			case "edit": observed(Kind.EDIT)
			case "create": observed(Kind.CREATE)
			case "submit": observed(Kind.SUBMIT)
			default: shell(command, created)
		}
	}

	// ---- OpenHands (section 4.1, 4.2)

	/** Everything except str_replace_editor view, which needs the reply: see view(). */
	static def Classification openHands(String tool, String command, boolean isInput, Set<String> created) {
		switch tool {
			case "think": observed(Kind.THINK)
			case "task_tracker": observed(Kind.PLAN)
			case "finish": observed(Kind.SUBMIT)
			case "str_replace_editor.create": observed(Kind.CREATE)
			case "str_replace_editor.str_replace",
			case "str_replace_editor.insert",
			case "str_replace_editor.undo_edit": observed(Kind.EDIT)
			case "execute_bash":
				if (isInput) new Classification(Kind.RUN, Prov.INFERRED, null, null) else shell(command, created)
			default: new Classification(Kind.OTHER, Prov.INFERRED, null, null)
		}
	}

	/** Rules 1-3 of section 4.1: the reply decides, then view_range, then the path heuristic. */
	static def Classification view(String reply, boolean hasViewRange, String path) {
		if (reply !== null && reply.startsWith("Here's the files and directories"))
			return observed(Kind.NAVIGATE)
		if (reply !== null && reply.startsWith("Here's the result of running `cat -n`"))
			return observed(Kind.READ)
		if (reply !== null && reply.startsWith("ERROR") && hasViewRange)
			return new Classification(Kind.READ, Prov.INFERRED, null, null)
		val last = if (path === null) "" else basename(path.replaceAll("/+$", ""))
		val dir = path !== null && (path.endsWith("/") || !last.contains("."))
		new Classification(if (dir) Kind.NAVIGATE else Kind.READ, Prov.INFERRED, null, "VIEW_FALLBACK")
	}

	// ---- shell commands (section 4.2)

	/** Highest-precedence segment wins: runner test > other test > search > read > navigate > run. */
	static def Classification shell(String command, Set<String> created) {
		val split = splitSegments(command)
		var Classification best = null
		var bestRank = 0
		var onlyCd = !split.segments.empty
		for (i : 0 ..< split.segments.size) {
			val t = tokens(split.segments.get(i))
			if (stripPrefixes(t).head != "cd")
				onlyCd = false
			val c = segment(t, created, split.heredoc && i == split.segments.size - 1)
			if (c !== null && rank(c) > bestRank) {
				best = c
				bestRank = rank(c)
			}
		}
		if (best !== null)
			best
		else if (onlyCd)
			inferred(Kind.NAVIGATE)
		else
			new Classification(Kind.OTHER, Prov.INFERRED, null, null)
	}

	/** Basenames of .py files the command writes by shell redirection (cat > x.py, tee x.py). */
	static def Set<String> shellCreated(String command) {
		val cut = command.indexOf("<<")
		val prefix = if (cut >= 0) command.substring(0, cut) else command
		val out = new HashSet<String>
		for (p : #[REDIRECT_TARGET, TEE_TARGET]) {
			val m = p.matcher(prefix)
			while (m.find) {
				out.add(basename(m.group(1)))
			}
		}
		out
	}

	private static def int rank(Classification c) {
		switch c.kind {
			case TEST: if (c.origin == Origin.REPO_TEST_SUITE) 6 else 5
			case SEARCH: 4
			case READ: 3
			case NAVIGATE: 2
			default: 1
		}
	}

	private static def Classification segment(List<String> raw, Set<String> created, boolean heredoc) {
		val t = stripPrefixes(raw)
		if (t.empty || t.get(0) == "cd")
			return null
		val first = t.get(0)
		if (RUNNER_PROGRAMS.contains(first) || TEST_SCRIPT.matcher(first).matches ||
			(first == "make" && t.size > 1 && (t.get(1) == "test" || t.get(1) == "tests")))
			return test(Origin.REPO_TEST_SUITE)
		if (PYTHON.matcher(first).matches)
			return python(t, created, heredoc)
		if ((first == "cat" || first == "tee") && t.exists[it.startsWith(">")] || first == "tee")
			return inferred(Kind.CREATE)
		if (SEARCH_PROGRAMS.contains(first))
			return inferred(Kind.SEARCH)
		if (READ_PROGRAMS.contains(first) || (first == "sed" && t.contains("-n")))
			return inferred(Kind.READ)
		if (NAVIGATE_PROGRAMS.contains(first))
			return inferred(Kind.NAVIGATE)
		inferred(Kind.RUN)
	}

	private static def Classification python(List<String> t, Set<String> created, boolean heredoc) {
		var i = 1
		var String script = null
		var String module = null
		var adHoc = false
		var done = false
		while (i < t.size && !done) {
			val a = t.get(i)
			if (a == "-c" || a == "-") {
				adHoc = true
				done = true
			} else if (a == "-m") {
				module = if (i + 1 < t.size) t.get(i + 1) else null
				done = true
			} else if (a == "-W" || a == "-X") {
				i = i + 2
			} else if (a.startsWith("-")) {
				i = i + 1
			} else {
				script = a
				done = true
			}
		}
		if (adHoc)
			return test(Origin.AD_HOC)
		if (module !== null)
			return if (RUNNER_MODULES.contains(module)) test(Origin.REPO_TEST_SUITE) else inferred(Kind.RUN)
		if (script !== null) {
			val base = basename(script)
			val next = if (i + 1 < t.size) t.get(i + 1) else null
			if ((base == "manage.py" || base == "setup.py") && next == "test")
				return test(Origin.REPO_TEST_SUITE)
			return if (created.contains(base)) test(Origin.AGENT_SCRIPT) else inferred(Kind.RUN)
		}
		if (heredoc) test(Origin.AD_HOC) else inferred(Kind.RUN)
	}

	/** Drops VAR=value assignments, env/sudo/nohup and "timeout N" in front of the program. */
	private static def List<String> stripPrefixes(List<String> raw) {
		var i = 0
		var done = false
		while (i < raw.size && !done) {
			val tok = raw.get(i)
			if (ENV_ASSIGNMENT.matcher(tok).matches || tok == "env" || tok == "sudo" || tok == "nohup") {
				i = i + 1
			} else if (tok == "timeout") {
				i = i + 1
				while (i < raw.size && raw.get(i).startsWith("-")) {
					i = i + 1
				}
				if (i < raw.size && raw.get(i).matches("^\\d+[smhd]?$"))
					i = i + 1
			} else {
				done = true
			}
		}
		raw.subList(i, raw.size)
	}

	/** Splits on unquoted &&, ||, ;, | and newlines. Stops at an unquoted heredoc marker: the body is data, not commands. */
	static def Split splitSegments(String cmd) {
		val segs = <String>newArrayList
		val cur = new StringBuilder
		val Procedure0 flush = [|
			if (cur.toString.trim.length > 0)
				segs.add(cur.toString.trim)
			cur.setLength(0)
		]
		var quote = ""
		var heredoc = false
		var stop = false
		var i = 0
		while (i < cmd.length && !stop) {
			val c = cmd.substring(i, i + 1)
			if (quote != "") {
				cur.append(c)
				if (c == "\\" && quote == "\"" && i + 1 < cmd.length) {
					cur.append(cmd.substring(i + 1, i + 2))
					i = i + 1
				} else if (c == quote) {
					quote = ""
				}
				i = i + 1
			} else if (c == "\\" && i + 1 < cmd.length) {
				cur.append(c).append(cmd.substring(i + 1, i + 2))
				i = i + 2
			} else if (c == "'" || c == "\"") {
				quote = c
				cur.append(c)
				i = i + 1
			} else if (cmd.startsWith("<<", i) && !cmd.startsWith("<<<", i)) {
				heredoc = true
				stop = true
			} else if (cmd.startsWith("&&", i) || cmd.startsWith("||", i)) {
				flush.apply
				i = i + 2
			} else if (c == ";" || c == "|" || c == "\n") {
				flush.apply
				i = i + 1
			} else {
				cur.append(c)
				i = i + 1
			}
		}
		flush.apply
		new Split(segs, heredoc)
	}

	/** Whitespace split that respects quotes and removes them. */
	static def List<String> tokens(String s) {
		val out = <String>newArrayList
		val cur = new StringBuilder
		var quote = ""
		var started = false
		var i = 0
		while (i < s.length) {
			val c = s.substring(i, i + 1)
			if (quote != "") {
				if (c == quote) quote = "" else cur.append(c)
			} else if (c == "'" || c == "\"") {
				quote = c
				started = true
			} else if (c == "\\" && i + 1 < s.length) {
				cur.append(s.substring(i + 1, i + 2))
				i = i + 1
				started = true
			} else if (Character.isWhitespace(c.charAt(0))) {
				if (started) {
					out.add(cur.toString)
					cur.setLength(0)
					started = false
				}
			} else {
				cur.append(c)
				started = true
			}
			i = i + 1
		}
		if (started)
			out.add(cur.toString)
		out
	}

	static def String basename(String path) {
		path.substring(path.lastIndexOf("/") + 1)
	}

	private static def Classification observed(Kind k) {
		new Classification(k, Prov.OBSERVED, null, null)
	}

	private static def Classification inferred(Kind k) {
		new Classification(k, Prov.INFERRED, null, null)
	}

	private static def Classification test(Origin o) {
		new Classification(Kind.TEST, Prov.INFERRED, o, null)
	}
}
