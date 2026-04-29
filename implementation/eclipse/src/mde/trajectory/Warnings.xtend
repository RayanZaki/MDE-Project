package mde.trajectory

import java.util.List
import java.util.Map
import java.util.TreeMap
import org.eclipse.xtend.lib.annotations.Data

/** Collects the warnings of section 7 of docs/internal/transformation-definition.md. The transformation never aborts on odd input. */
class Warnings {
	@Data
	static class Entry {
		String code
		String file
		Integer index
		String detail

		override toString() {
			'''WARN «file»#«IF index === null»-«ELSE»«index»«ENDIF» «code»: «detail»'''
		}
	}

	val List<Entry> entries = newArrayList

	def void add(String code, String file, Integer index, String detail) {
		entries.add(new Entry(code, file, index, detail))
	}

	def List<Entry> all() {
		entries
	}

	def int count(String code) {
		entries.filter[it.code == code].size
	}

	def Map<String, Integer> counts() {
		val m = new TreeMap<String, Integer>
		entries.forEach[m.merge(code, 1, [a, b|a + b])]
		m
	}
}
