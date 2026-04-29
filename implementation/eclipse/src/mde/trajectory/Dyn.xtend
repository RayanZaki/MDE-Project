package mde.trajectory

import java.util.List
import org.eclipse.emf.ecore.EClass
import org.eclipse.emf.ecore.EEnum
import org.eclipse.emf.ecore.EEnumLiteral
import org.eclipse.emf.ecore.EObject
import org.eclipse.emf.ecore.EPackage
import org.eclipse.emf.ecore.EStructuralFeature
import org.eclipse.emf.ecore.util.EcoreUtil

/**
 * Dynamic-EMF helper: creates and accesses instances by name, so the transformation runs
 * straight from the .ecore files without a genmodel or generated code.
 * A misspelled class or feature name fails immediately instead of silently doing nothing.
 */
class Dyn {
	val EPackage pkg

	new(EPackage pkg) {
		this.pkg = pkg
	}

	def EObject create(String className) {
		val c = pkg.getEClassifier(className)
		if (!(c instanceof EClass))
			throw new IllegalArgumentException('''No class «className» in «pkg.name»''')
		EcoreUtil.create(c as EClass)
	}

	def EEnumLiteral lit(String enumName, String literal) {
		val e = pkg.getEClassifier(enumName)
		if (!(e instanceof EEnum))
			throw new IllegalArgumentException('''No enum «enumName» in «pkg.name»''')
		val l = (e as EEnum).getEEnumLiteral(literal)
		if (l === null)
			throw new IllegalArgumentException('''No literal «literal» in «enumName»''')
		l
	}

	static def void set(EObject o, String feature, Object value) {
		o.eSet(feat(o, feature), value)
	}

	static def Object get(EObject o, String feature) {
		o.eGet(feat(o, feature))
	}

	@SuppressWarnings("unchecked")
	static def List<EObject> list(EObject o, String feature) {
		o.eGet(feat(o, feature)) as List<EObject>
	}

	static def void add(EObject o, String feature, EObject child) {
		list(o, feature).add(child)
	}

	static def String str(EObject o, String feature) {
		o.get(feature) as String
	}

	static def Integer integer(EObject o, String feature) {
		o.get(feature) as Integer
	}

	static def EObject obj(EObject o, String feature) {
		o.get(feature) as EObject
	}

	static def String enumName(EObject o, String feature) {
		(o.get(feature) as EEnumLiteral)?.name
	}

	static def boolean isSet(EObject o, String feature) {
		o.eIsSet(feat(o, feature))
	}

	private static def EStructuralFeature feat(EObject o, String feature) {
		val f = o.eClass.getEStructuralFeature(feature)
		if (f === null)
			throw new IllegalArgumentException('''No feature «feature» in «o.eClass.name»''')
		f
	}
}
