package mde.trajectory

import java.util.Map
import org.eclipse.emf.ecore.EObject

/** State shared by both transformations, so an Agent or a Task seen in several files is one object. */
class Context {
	public val Meta meta
	public val Dyn canon
	public val Warnings warnings = new Warnings
	public val EObject corpus
	public val Map<String, EObject> agents = newHashMap
	public val Map<String, EObject> tasks = newHashMap

	new(Meta meta) {
		this.meta = meta
		this.canon = new Dyn(meta.canonical)
		this.corpus = canon.create("Corpus")
	}
}
