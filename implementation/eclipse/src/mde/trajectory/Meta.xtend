package mde.trajectory

import java.io.File
import org.eclipse.emf.common.util.URI
import org.eclipse.emf.ecore.EPackage
import org.eclipse.emf.ecore.resource.ResourceSet
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl

/** The three metamodels, loaded from the .ecore files in the model folder. */
class Meta {
	public val ResourceSet resourceSet = new ResourceSetImpl
	public val EPackage sweAgent
	public val EPackage openHands
	public val EPackage canonical

	new(File modelDir) {
		resourceSet.resourceFactoryRegistry.extensionToFactoryMap.put("ecore", new EcoreResourceFactoryImpl)
		resourceSet.resourceFactoryRegistry.extensionToFactoryMap.put("xmi", new XMIResourceFactoryImpl)
		sweAgent = load(new File(modelDir, "swe_agent_raw.ecore"))
		openHands = load(new File(modelDir, "openhands_raw.ecore"))
		canonical = load(new File(modelDir, "trajectory.ecore"))
	}

	private def EPackage load(File f) {
		if (!f.isFile)
			throw new IllegalArgumentException('''Metamodel not found: «f.absolutePath»''')
		val pkg = resourceSet.getResource(URI.createFileURI(f.absolutePath), true).contents.get(0) as EPackage
		resourceSet.packageRegistry.put(pkg.nsURI, pkg)
		pkg
	}
}
