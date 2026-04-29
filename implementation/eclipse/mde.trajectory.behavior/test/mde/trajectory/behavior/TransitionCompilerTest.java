package mde.trajectory.behavior;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import mde.trajectory.behavior.TransitionCompiler.Edge;
import mde.trajectory.behavior.TransitionCompiler.Graph;
import mde.trajectory.behavior.TransitionCompiler.Node;
import mde.trajectory.behavior.VisualizationCompiler.Options;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class TransitionCompilerTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void countsReferenceTrajectoryAndSerializesDeterministicStepPairs() throws Exception {
        Path input = corpus();
        Path spec = spec("transitions Action by tool;");
        var options = new Options("trajectory", "swe", null, null);
        var compiled = VisualizationRunner.compile(spec, input, options);
        Graph graph = compiled.graph();
        assertEquals(List.of("SEARCH", "READ", "EDIT", "TEST", "SUBMIT"),
                graph.nodes().stream().map(Node::label).toList());
        assertEquals(5, graph.edges().size());
        Edge editTest = edge(graph, "EDIT", "TEST");
        assertEquals(2, editTest.count());
        assertEquals(2, editTest.outgoing());
        assertEquals(1.0, editTest.probability(), 0);
        assertEquals(1, edge(graph, "SEARCH", "READ").count());
        assertEquals(1, edge(graph, "READ", "EDIT").count());
        assertEquals(0.5, edge(graph, "TEST", "EDIT").probability(), 0);
        assertEquals(0.5, edge(graph, "TEST", "SUBMIT").probability(), 0);
        assertEquals(2, editTest.occurrences().size());
        assertEquals("swe", editTest.occurrences().get(0).to().trajectory());
        assertTrue(editTest.occurrences().get(0).to().fragment().endsWith("@steps.3"));

        Path output = tmp.getRoot().toPath().resolve("exports/graph.vir.json");
        VisualizationSerializer.write(compiled, output);
        String first = Files.readString(output);
        assertEquals(first, VisualizationSerializer.json(VisualizationRunner.compile(spec, input, options), output));
        var json = VisualizationSerializer.document(compiled, output);
        var serialized = json.getAsJsonArray("views").get(0).getAsJsonObject();
        assertEquals("graph", serialized.get("type").getAsString());
        var edge = serialized.getAsJsonArray("edges").get(2).getAsJsonObject();
        assertEquals("../corpus.xmi", edge.getAsJsonArray("occurrences").get(0).getAsJsonObject()
                .getAsJsonObject("to").get("uri").getAsString());
    }

    @Test
    public void keepsLoopsAndSeparatesRunsAndSharedTasks() throws Exception {
        Path input = corpus();
        Path spec = spec("transitions Action by tool;");
        Graph all = VisualizationRunner.compile(spec, input, null).graph();
        assertEquals(3, all.trajectories());
        assertEquals(2, all.tasks());
        assertEquals(1, edge(all, "READ", "READ").count());
        assertEquals(1, edge(all, "READ", "SEARCH").count());
        assertEquals(1.0 / 3, edge(all, "READ", "SEARCH").probability(), 1e-9);
        assertFalse(hasEdge(all, "SUBMIT", "READ"));
        assertFalse(hasEdge(all, "SEARCH", "SUBMIT"));
        Graph shared = VisualizationRunner.compile(spec, input, new Options("shared", null, null, null)).graph();
        assertEquals(2, shared.trajectories());
        assertEquals(1, shared.tasks());
        assertFalse(hasEdge(shared, "SUBMIT", "SUBMIT"));
    }

    @Test
    public void dropsEdgesAtFilteredAndMissingNodesWithoutBridging() throws Exception {
        Path input = corpus();
        var options = new Options("trajectory", "swe", null, null);
        Graph filtered = VisualizationRunner.compile(spec("transitions Action by tool; where tool matches \"SEARCH|EDIT\";"),
                input, options).graph();
        assertEquals(2, filtered.nodes().size());
        assertTrue(filtered.edges().isEmpty());
        Graph missing = VisualizationRunner.compile(spec("transitions Action by rawCommand;"), input, options).graph();
        assertEquals(5, missing.missing());
        assertEquals(2, missing.nodes().size());
        assertTrue(missing.edges().isEmpty());
        assertThrows(IllegalArgumentException.class,
                () -> VisualizationRunner.compile(spec("transitions Action;"), input, options));
        assertThrows(IllegalArgumentException.class,
                () -> VisualizationRunner.compile(spec("transitions Action by arguments;"), input, options));
    }

    private Edge edge(Graph graph, String from, String to) {
        return graph.edges().stream().filter(edge -> matches(graph, edge, from, to)).findFirst().orElseThrow();
    }

    private boolean hasEdge(Graph graph, String from, String to) {
        return graph.edges().stream().anyMatch(edge -> matches(graph, edge, from, to));
    }

    private boolean matches(Graph graph, Edge edge, String from, String to) {
        return graph.nodes().stream().anyMatch(n -> n.id().equals(edge.from()) && n.label().equals(from))
                && graph.nodes().stream().anyMatch(n -> n.id().equals(edge.to()) && n.label().equals(to));
    }

    private Path spec(String body) throws Exception {
        return Files.writeString(tmp.getRoot().toPath().resolve("flow.viz"),
                "visualize Flow from unified { " + body + " }");
    }

    private Path corpus() throws Exception {
        return Files.writeString(tmp.getRoot().toPath().resolve("corpus.xmi"), """
                <trajectory:Corpus xmlns:xmi="http://www.omg.org/XMI" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                    xmlns:trajectory="http://mde-project/trajectory/0.1">
                  <agents modelName="swe"/>
                  <agents family="OPENHANDS" modelName="oh"/>
                  <tasks instanceId="shared" trajectories="swe oh"/>
                  <tasks instanceId="other" trajectories="other-swe"/>
                  <trajectories runId="swe" agent="//@agents.0" task="shared">
                    <steps xsi:type="trajectory:Action" tool="SEARCH" rawCommand="a b"/>
                    <steps xsi:type="trajectory:Action" tool="READ"/>
                    <steps xsi:type="trajectory:Action" tool="EDIT" rawCommand="a_b"/>
                    <steps xsi:type="trajectory:Action" tool="TEST"/>
                    <steps xsi:type="trajectory:Action" tool="EDIT"/>
                    <steps xsi:type="trajectory:Action" tool="TEST"/>
                    <steps xsi:type="trajectory:Action" tool="SUBMIT"/>
                  </trajectories>
                  <trajectories runId="oh" agent="//@agents.1" task="shared">
                    <steps xsi:type="trajectory:Action" tool="READ"/>
                    <steps xsi:type="trajectory:Action" tool="READ"/>
                    <steps xsi:type="trajectory:Action" tool="SEARCH"/>
                  </trajectories>
                  <trajectories runId="other-swe" agent="//@agents.0" task="other">
                    <steps xsi:type="trajectory:Action" tool="SUBMIT"/>
                    <steps xsi:type="trajectory:Action" tool="SUBMIT"/>
                  </trajectories>
                </trajectory:Corpus>
                """);
    }
}
