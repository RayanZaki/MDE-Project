package mde.trajectory.behavior;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class BehaviorRunnerTest {
    private static final Path EXAMPLES = Path.of("../examples/behavior");

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void copiesOutcomesAndResolvesEvidenceAfterReload() throws Exception {
        Path input = fixture("read,edit,test=1,edit,test=0,edit");
        Path actions = output("actions.xmi");
        Path repairs = output("repairs.xmi");
        BehaviorRunner.run(EXAMPLES.resolve("classify.behavior"), input, actions);
        BehaviorRunner.run(EXAMPLES.resolve("repair.behavior"), actions, repairs);

        ResourceSet resources = models();
        List<EObject> result = steps(resources, repairs);
        List<EObject> source = steps(resources, input);
        assertEquals(List.of("READ", "RepairAttempt", "RepairAttempt", "EDIT"), kinds(result));
        assertEquals("failed", field(result.get(1), "outcome"));
        assertEquals("passed", field(result.get(2), "outcome"));
        assertSame(source.get(0), list(list(result.get(0), "origins").get(0), "origins").get(0));
        EObject classifiedTest = list(result.get(1), "origins").get(1);
        assertEquals(List.of(source.get(2), source.get(3)), list(classifiedTest, "origins"));
        assertEquals("trace.json", get((EObject) get(source.get(3), "source"), "file"));
        assertThrows(IllegalArgumentException.class,
                () -> BehaviorRunner.run(EXAMPLES.resolve("repair.behavior"), actions, input));
    }

    @Test
    public void readsLegacyXmiAndWritesModelsWithoutAProducerName() throws Exception {
        Path input = fixture("edit,test=1");
        Path actions = output("classify.xmi");
        Path repair = output("repair.xmi");
        BehaviorRunner.run(EXAMPLES.resolve("classify.behavior"), input, actions);
        String content = Files.readString(actions);
        assertFalse(content.contains(" transformation="));
        Files.writeString(actions, content.replace("xmlns:behaviorSequence=",
                "transformation=\"OldProducer\" xmlns:behaviorSequence="));

        BehaviorRunner.run(EXAMPLES.resolve("repair.behavior"), actions, repair);
        assertFalse(Files.readString(repair).contains(" transformation="));
        EObject result = BehaviorRunner.loadBehavioral(repair);
        List<EObject> steps = list(list(result, "trajectories").get(0), "steps");
        assertEquals(List.of("RepairAttempt"), kinds(steps));
        assertEquals(2, list(steps.get(0), "matched").size());
        assertEquals("EDIT", get(list(steps.get(0), "matched").get(0), "kind"));
    }

    @Test
    public void replacesOutputAndPreservesItWhenAnInputWouldBeOverwritten() throws Exception {
        Path input = fixture("test=1");
        Path rule = output("tag.behavior");
        Path tagged = output("tag.xmi");
        String text = "transform from unified { rule tag { match Action as step; emit \"%s\"; } }";
        Files.writeString(rule, text.formatted("First"));
        BehaviorRunner.run(rule, input, tagged);
        assertEquals(List.of("First", "Observation"), kinds(steps(models(), tagged)));

        Files.writeString(rule, text.formatted("Second"));
        BehaviorRunner.run(rule, input, tagged);
        ResourceSet resources = models();
        EObject derived = steps(resources, tagged).get(0);
        assertEquals("Second", get(derived, "kind"));
        assertSame(steps(resources, input).get(0), list(derived, "origins").get(0));

        Path downstream = output("downstream.xmi");
        BehaviorRunner.run(EXAMPLES.resolve("repair.behavior"), tagged, downstream);
        String saved = Files.readString(tagged);
        assertThrows(IllegalArgumentException.class,
                () -> BehaviorRunner.run(EXAMPLES.resolve("repair.behavior"), downstream, tagged));
        assertEquals(saved, Files.readString(tagged));
    }

    @Test
    public void overlappingMatchesOmitIgnoredStepsOnlyInsideAnEmittedReplacement() throws Exception {
        Path input = fixture("message,edit,test=1,edit,message,test=1,edit,message,test=0,edit,message");
        Path actions = output("actions.xmi");
        Path specs = output("classify.behavior");
        Files.writeString(specs, Files.readString(EXAMPLES.resolve("classify.behavior"))
                .replace("select Action;", "select Action, Message;"));
        Files.copy(EXAMPLES.resolve("action-labels.yaml"), output("action-labels.yaml"));
        Files.copy(EXAMPLES.resolve("test-outcomes.yaml"), output("test-outcomes.yaml"));
        BehaviorRunner.run(specs, input, actions);

        Path rule = output("overlap.behavior");
        String pattern = "rule loop { match EDIT as a -> TEST as b -> EDIT as c;";
        String tail = " where b.outcome == \"failed\"; emit \"Loop\"; } }";
        Files.writeString(rule, "transform from behavioral { " + pattern + tail);
        Path strict = output("strict.xmi");
        BehaviorRunner.run(rule, actions, strict);
        assertEquals(List.of("Message", "Loop", "Message", "TEST", "EDIT", "Message", "TEST", "EDIT", "Message"),
                kinds(steps(models(), strict)));

        Files.writeString(rule, "transform from behavioral { " + pattern + " ignore Message;" + tail);
        Path ignored = output("ignored.xmi");
        BehaviorRunner.run(rule, actions, ignored);
        List<EObject> result = steps(models(), ignored);
        assertEquals(List.of("Message", "Loop", "Loop", "Message", "TEST", "EDIT", "Message"), kinds(result));
        assertEquals(List.of("EDIT", "TEST", "EDIT"), kinds(list(result.get(2), "matched")));
        assertSame(list(result.get(1), "origins").get(2), list(result.get(2), "origins").get(0));
    }

    @Test
    public void importsOrderedTupleKeysFromYaml() throws Exception {
        Path input = fixture("test=1,test=0");
        Path spec = output("tuple.behavior");
        Files.writeString(output("labels.yaml"), """
                entries:
                  ? [pytest, 1]
                  : FailedCheck
                  ? [0, pytest]
                  : WrongOrder
                default: OtherCheck
                """);
        Files.writeString(spec, """
                transform from unified {
                    import labels from "labels.yaml";
                    rule testResult {
                        match Action as a -> Observation as o;
                        emit lookup labels[a.tool, o.exitCode];
                    }
                }
                """);
        Path derived = output("yaml-checks.xmi");
        BehaviorRunner.run(spec, input, derived);
        ResourceSet resources = models();
        List<EObject> result = steps(resources, derived);
        assertEquals(List.of("FailedCheck", "OtherCheck"), kinds(result));
        assertEquals(steps(resources, input).subList(0, 2), list(result.get(0), "origins"));
    }

    @Test
    public void yamlDistinguishesNullFromTextAndAppliesDefaultsOnlyOnMiss() {
        LookupTable table = LookupTable.read("outcomes.yml", """
                entries:
                  null: unknown
                  "null": literal
                  0: passed
                  skip: null
                default: failed
                """);
        assertEquals("unknown", table.get(Collections.singletonList(null)));
        assertEquals("literal", table.get(List.of("null")));
        assertEquals("passed", table.get(List.of("0")));
        assertEquals("failed", table.get(List.of("1")));
        assertNull(table.get(List.of("skip")));
    }

    @Test
    public void rejectsDuplicateAndInvalidYamlEntries() {
        var duplicate = assertThrows(IllegalArgumentException.class,
                () -> LookupTable.read("duplicate.yaml", "entries: {0: passed, \"0\": duplicate}"));
        assertEquals("Duplicate mapping key in duplicate.yaml entry 2.", duplicate.getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> LookupTable.read("duplicate-field.yaml", "entries: {}\nentries: {}"));
        assertThrows(IllegalArgumentException.class,
                () -> LookupTable.read("invalid-value.yaml", "entries: {read: [READ]}"));
    }

    @Test
    public void repairLoopRequiresAnExplicitTestOfTheFirstFile() throws Exception {
        Path input = fixture("edit,test=1,edit");
        String template = Files.readString(input).replace("tool=\"edit\"", "tool=\"edit\" targetPath=\"src/a.py\"");
        Path classified = output("classify.xmi");
        Path loops = output("loops.xmi");
        for (String command : List.of("pytest --doctest-modules src/a.py", "pytest src/b.py",
                "pytest", "pytest src/a.py src/b.py", "cd src &amp;&amp; python -m pytest a.py::test_x")) {
            String tool = command.startsWith("cd") ? "execute_bash" : "pytest";
            Files.writeString(input, template.replace("tool=\"pytest\"",
                    "tool=\"" + tool + "\" rawCommand=\"" + command + "\""));
            BehaviorRunner.run(EXAMPLES.resolve("classify.behavior"), input, classified);
            BehaviorRunner.run(EXAMPLES.resolve("repair-loops.behavior"), classified, loops);
            List<EObject> result = steps(models(), loops);
            if (command.startsWith("cd") || command.contains("doctest")) {
                assertEquals("src/a.py", field(steps(models(), classified).get(1), "file"));
                assertEquals(List.of("FailedLoop", "SameFileLoop"), kinds(result));
                assertEquals("src/a.py", field(result.get(0), "testFile"));
            } else {
                assertEquals(List.of("EDIT", "TEST", "EDIT"), kinds(result));
            }
        }
    }

    private Path fixture(String sequence) throws Exception {
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\"?>\n"
                + "<trajectory:Corpus xmlns:xmi=\"http://www.omg.org/XMI\" xmi:version=\"2.0\" "
                + "xmlns:trajectory=\"http://mde-project/trajectory/0.1\" "
                + "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"><trajectories runId=\"run\">");
        int i = 0;
        for (String token : sequence.split(",")) {
            if (token.startsWith("test=")) {
                xml.append("<steps xsi:type=\"trajectory:Action\" index=\"").append(i)
                        .append("\" tool=\"pytest\" observation=\"//@trajectories.0/@steps.").append(i + 1)
                        .append("\"><source file=\"trace.json\"/></steps>");
                xml.append("<steps xsi:type=\"trajectory:Observation\" index=\"").append(i + 1)
                        .append("\" action=\"//@trajectories.0/@steps.").append(i)
                        .append("\" exitCode=\"").append(token.substring(5))
                        .append("\"><source file=\"trace.json\"/></steps>");
                i += 2;
            } else {
                xml.append("<steps index=\"").append(i++).append("\" xsi:type=\"trajectory:");
                if ("message".equals(token)) xml.append("Message\" text=\"status");
                else xml.append("Action\" tool=\"").append("read".equals(token) ? "open" : token);
                xml.append("\"><source file=\"trace.json\"/></steps>");
            }
        }
        Path path = output("unified.xmi");
        Files.writeString(path, xml.append("</trajectories></trajectory:Corpus>"));
        return path;
    }

    private Path output(String name) { return tmp.getRoot().toPath().resolve(name); }

    private static ResourceSet models() {
        ResourceSet rs = new ResourceSetImpl();
        rs.getResourceFactoryRegistry().getExtensionToFactoryMap().put("ecore", new EcoreResourceFactoryImpl());
        rs.getResourceFactoryRegistry().getExtensionToFactoryMap().put("xmi", new XMIResourceFactoryImpl());
        for (String file : List.of("trajectory.ecore", "behavior.ecore")) {
            EPackage model = (EPackage) rs.getResource(uri(Path.of("model", file)), true).getContents().get(0);
            rs.getPackageRegistry().put(model.getNsURI(), model);
        }
        return rs;
    }

    private static URI uri(Path path) {
        return URI.createFileURI(path.toAbsolutePath().toString());
    }

    private static List<EObject> steps(ResourceSet rs, Path file) throws Exception {
        EObject root = rs.getResource(uri(file.toRealPath()), true).getContents().get(0);
        return list(list(root, "trajectories").get(0), "steps");
    }

    private static List<String> kinds(List<EObject> steps) {
        return steps.stream().map(step -> (String) get(step, "kind")).collect(Collectors.toList());
    }

    private static String field(EObject step, String name) {
        return list(step, "fields").stream().filter(field -> name.equals(get(field, "name")))
                .map(field -> (String) get(field, "value")).findFirst().orElseThrow();
    }

    private static Object get(EObject o, String feature) { return o.eGet(o.eClass().getEStructuralFeature(feature)); }

    @SuppressWarnings("unchecked")
    private static List<EObject> list(EObject o, String feature) { return (List<EObject>) get(o, feature); }
}
