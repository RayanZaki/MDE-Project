package mde.trajectory.behavior;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import mde.trajectory.behavior.SequenceCompiler.Group;
import mde.trajectory.behavior.SequenceCompiler.Node;
import mde.trajectory.behavior.VisualizationCompiler.Options;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class SequenceCompilerTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void compilesReferenceTimelineAndExactRepairGroups() throws Exception {
        Path base = classify("SEARCH", "READ", "EDIT", "FAIL", "EDIT", "PASS", "SUBMIT");
        Path repair = repair(base);
        Path spec = write("timeline.viz", """
                visualize Timeline from behavioral "base" {
                    sequence *;
                    overlay RepairAttempt from behavioral "repair" { color by outcome; }
                }
                """);
        var compiled = VisualizationRunner.compile(spec, base, null);
        var view = compiled.sequence();
        List<Node> nodes = view.nodes();
        assertEquals(List.of("SEARCH", "READ", "EDIT", "TEST", "EDIT", "TEST", "SUBMIT"),
                nodes.stream().map(Node::kind).toList());
        assertEquals(6, view.edges().size());
        assertEquals("failed", nodes.get(3).outcome());
        assertEquals("passed", nodes.get(5).outcome());
        assertEquals(List.of("failed", "passed"), view.groups().stream().map(Group::outcome).toList());
        assertEquals(List.of(nodes.get(2).id(), nodes.get(3).id()), view.groups().get(0).members());
        assertEquals(List.of(nodes.get(4).id(), nodes.get(5).id()), view.groups().get(1).members());

        Path output = tmp.getRoot().toPath().resolve("exports/timeline.vir.json");
        VisualizationSerializer.write(compiled, output);
        String exported = Files.readString(output);
        assertEquals(exported, VisualizationSerializer.json(VisualizationRunner.compile(spec, base, null), output));
        assertTrue(exported.contains("../repair.xmi"));
        assertTrue(VisualizationSerializer.isCurrent(output));
        Files.writeString(repair, Files.readString(repair) + "\n");
        assertFalse(VisualizationSerializer.isCurrent(output));
    }

    @Test
    public void resolvesNestedAndOverlappingGroupsAndKeepsIgnoredContext() throws Exception {
        Path base = classify("SEARCH", "EDIT", "READ", "FAIL", "EDIT", "PASS", "SUBMIT");
        Path repair = repair(base);
        transform("nested", repair, """
                transform Nested from behavioral "repair" {
                    rule label {
                        match RepairAttempt as first -> RepairAttempt as second;
                        ignore READ;
                        emit "RepairSession";
                    }
                    rule overlap {
                        match RepairAttempt as second -> SUBMIT as submit;
                        emit "Closeout";
                    }
                }
                """);
        Path spec = write("nested.viz", """
                visualize Nested from behavioral "base" {
                    sequence *;
                    overlay RepairAttempt from behavioral "repair" {}
                    overlay RepairSession from behavioral "nested" {}
                    overlay Closeout from behavioral "nested" {}
                }
                """);
        var view = VisualizationRunner.compile(spec, base, new Options(null, "example", null, null)).sequence();
        assertEquals(4, view.groups().size());
        Group first = view.groups().get(0), second = view.groups().get(1);
        Group session = view.groups().get(2), closeout = view.groups().get(3);
        assertEquals("READ", view.nodes().get(2).kind());
        assertEquals(List.of(view.nodes().get(1).id(), view.nodes().get(3).id()), first.members());
        assertEquals(List.of(first.id(), second.id()), session.children());
        assertEquals(List.of(second.id()), closeout.children());
        assertEquals(List.of(view.nodes().get(4).id(), view.nodes().get(5).id(), view.nodes().get(6).id()),
                closeout.members());
        assertEquals(4, session.members().size());
    }

    @Test
    public void readsLegacyModelsAndRequestsRegenerationOnlyForLegacyMatches() throws Exception {
        Path base = classify("EDIT", "READ", "PASS");
        Path repair = repair(base);
        for (Path path : List.of(base, repair)) {
            Files.writeString(path, Files.readString(path).replaceAll("(?m)^ *<matched [^\\n]*\\n", ""));
        }
        Path legacy = write("legacy.viz", "visualize Legacy from behavioral \"base\" { sequence *; }");
        assertEquals(3, VisualizationRunner.compile(legacy, base, null).sequence().nodes().size());
        Path overlay = write("overlay.viz", """
                visualize WithOverlay from behavioral "base" {
                    sequence *;
                    overlay RepairAttempt from behavioral "repair" {}
                }
                """);
        var failure = assertThrows(IllegalArgumentException.class,
                () -> VisualizationRunner.compile(overlay, base, null));
        assertTrue(failure.getMessage().contains("Regenerate repair.xmi"));
        repair(base);
        assertEquals(2, VisualizationRunner.compile(overlay, base, null).sequence().groups().get(0).members().size());
    }

    private Path classify(String... tools) throws Exception {
        StringBuilder corpus = new StringBuilder("""
                <trajectory:Corpus xmlns:xmi="http://www.omg.org/XMI" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                    xmlns:trajectory="http://mde-project/trajectory/0.1">
                  <agents modelName="fixture"/>
                  <tasks instanceId="example-task"/>
                  <trajectories runId="example" agent="//@agents.0" task="example-task">
                """);
        for (String tool : tools) corpus.append("    <steps xsi:type=\"trajectory:Action\" tool=\"")
                .append(tool).append("\"/>\n");
        Path input = write("corpus.xmi", corpus.append("</trajectories></trajectory:Corpus>").toString());
        return transform("base", input, """
                transform Classify from unified {
                    rule failed {
                        match Action as action;
                        where action.tool == "FAIL";
                        emit "TEST" { outcome := "failed"; }
                    }
                    rule passed {
                        match Action as action;
                        where action.tool == "PASS";
                        emit "TEST" { outcome := "passed"; }
                    }
                    rule other {
                        match Action as action;
                        where action.tool matches "SEARCH|READ|EDIT|SUBMIT";
                        emit action.tool;
                    }
                }
                """);
    }

    private Path repair(Path input) throws Exception {
        return transform("repair", input, """
                transform Repairs from behavioral "base" {
                    rule sequence {
                        match EDIT as label -> TEST as test;
                        ignore READ;
                        emit "RepairAttempt" { outcome := test.outcome; }
                    }
                }
                """);
    }

    private Path transform(String name, Path input, String body) throws Exception {
        Path result = tmp.getRoot().toPath().resolve(name + ".xmi");
        BehaviorRunner.run(write(name + ".behavior", body), input, result);
        return result;
    }

    private Path write(String name, String text) throws Exception {
        return Files.writeString(tmp.getRoot().toPath().resolve(name), text);
    }
}
