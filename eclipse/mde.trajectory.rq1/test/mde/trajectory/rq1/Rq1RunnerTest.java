package mde.trajectory.rq1;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.junit.Test;
import static org.junit.Assert.*;

/** Run from eclipse/: checks actual Xtext parsing, transformation and cross-resource XMI evidence. */
public class Rq1RunnerTest {
    private static final String CORPUS = "<?xml version=\"1.0\"?>\n"
        + "<trajectory:Corpus xmlns:xmi=\"http://www.omg.org/XMI\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xmlns:trajectory=\"http://mde-project/trajectory/0.1\">"
        + "<agents modelName=\"model\"/><tasks instanceId=\"sample\" trajectories=\"run1 run2\"/>"
        + "<trajectories runId=\"run1\" agent=\"//@agents.0\" task=\"sample\"><source file=\"one.json\"/>"
        + "<steps xsi:type=\"trajectory:Action\" index=\"0\" tool=\"open\" rawCommand=\"open a.py\"><source file=\"one.json\" itemIndex=\"2\"/></steps>"
        + "<steps xsi:type=\"trajectory:Action\" index=\"1\" tool=\"open\" rawCommand=\"open a.py\"><source file=\"one.json\" itemIndex=\"3\"/></steps>"
        + "<steps xsi:type=\"trajectory:Action\" index=\"2\" tool=\"open\"><source file=\"one.json\" itemIndex=\"4\"/></steps>"
        + "<outcome resolved=\"false\"><source file=\"one.json\" field=\"exit_status\"/><resolvedSource file=\"one.json\" field=\"target\"/></outcome></trajectories>"
        + "<trajectories runId=\"run2\" agent=\"//@agents.0\" task=\"sample\"><source file=\"two.json\"/><outcome><source file=\"two.json\" field=\"exit_status\"/></outcome></trajectories>"
        + "</trajectory:Corpus>";
    private static Object get(EObject o, String name) { return o.eGet(o.eClass().getEStructuralFeature(name)); }
    @SuppressWarnings("unchecked") private static List<EObject> list(EObject o, String name) { return (List<EObject>) get(o, name); }
    private static EPackage load(ResourceSet rs, String name) {
        EPackage p = (EPackage) rs.getResource(URI.createFileURI(new java.io.File(name).getAbsolutePath()), true).getContents().get(0);
        rs.getPackageRegistry().put(p.getNsURI(), p); return p;
    }
    @Test public void parsesTransformsAndReloadsEvidence() throws Exception {
        Path dir = Files.createTempDirectory("rq1-test");
        Path corpus = dir.resolve("corpus.xmi"), spec = dir.resolve("test.rq1"), result = dir.resolve("result.xmi"), report = dir.resolve("report.md");
        Files.writeString(corpus, CORPUS);
        Files.writeString(spec, "analysis Test { task = \"sample\"; metric actionCount = count(actions); metric result = outcome.resolved; metric repeats = count(repetitions(actions, [tool, rawCommand])); metric opens = count(actions[tool == \"open\"]); }");
        Rq1Runner.main(new String[]{spec.toString(), corpus.toString(), result.toString(), report.toString()});
        ResourceSet rs = new ResourceSetImpl();
        rs.getResourceFactoryRegistry().getExtensionToFactoryMap().put("ecore", new EcoreResourceFactoryImpl());
        rs.getResourceFactoryRegistry().getExtensionToFactoryMap().put("xmi", new XMIResourceFactoryImpl());
        load(rs, "model/trajectory.ecore"); load(rs, "model/rq1-result.ecore");
        EObject root = rs.getResource(URI.createFileURI(result.toString()), true).getContents().get(0);
        List<EObject> results = list(root, "trajectories"); assertEquals(2, results.size());
        List<EObject> metrics = list(results.get(0), "metrics");
        assertEquals("3", get(metrics.get(0), "value"));
        EObject action = list(metrics.get(0), "evidence").get(0); assertFalse(action.eIsProxy());
        assertEquals("open a.py", get(action, "rawCommand"));
        assertEquals("false", get(metrics.get(1), "value"));
        assertEquals("target", get(list(metrics.get(1), "sources").get(0), "field"));
        assertEquals("1", get(metrics.get(2), "value"));
        assertEquals(2, list(metrics.get(2), "evidence").size());
        assertEquals("3", get(metrics.get(3), "value"));
        EObject unknown = list(results.get(1), "metrics").get(1);
        assertNull(get(unknown, "value")); assertTrue(list(unknown, "sources").isEmpty());
        assertTrue(Files.readString(report).contains("not necessarily LLM iterations"));
    }
    @Test public void rejectsDuplicateMetrics() throws Exception {
        Path dir=Files.createTempDirectory("rq1-invalid"); Path spec=dir.resolve("invalid.rq1");
        Files.writeString(spec, "analysis Test { task = \"sample\"; metric x = count(actions); metric x = count(actions); }");
        try { Rq1Runner.main(new String[]{spec.toString(), dir.resolve("missing.xmi").toString(), dir.resolve("r.xmi").toString(), dir.resolve("r.md").toString()}); fail("duplicate should fail"); }
        catch (IllegalArgumentException e) { assertTrue(e.getMessage().contains("Duplicate metric name")); }
    }
    @Test public void rejectsInvalidDsl() throws Exception {
        Path dir=Files.createTempDirectory("rq1-invalid"); Path spec=dir.resolve("invalid.rq1");
        Files.writeString(spec, "analysis Test { task = \"sample\"; metric bad = count(made_up); }");
        try { Rq1Runner.main(new String[]{spec.toString(), dir.resolve("missing.xmi").toString(), dir.resolve("r.xmi").toString(), dir.resolve("r.md").toString()}); fail("invalid metric should fail"); }
        catch (IllegalArgumentException e) { assertTrue(e.getMessage().contains("Invalid DSL")); }
    }
    @Test public void rejectsFieldFromWrongElementType() throws Exception {
        Path dir=Files.createTempDirectory("rq1-invalid"); Path spec=dir.resolve("invalid.rq1"), corpus=dir.resolve("corpus.xmi");
        Files.writeString(spec, "analysis Test { task = \"sample\"; metric bad = count(observations[tool == \"open\"]); }");
        Files.writeString(corpus, CORPUS);
        try { Rq1Runner.main(new String[]{spec.toString(), corpus.toString(), dir.resolve("r.xmi").toString(), dir.resolve("r.md").toString()}); fail("invalid field should fail"); }
        catch (IllegalArgumentException e) { assertTrue(e.getMessage().contains("not available on Observation")); }
    }
}
