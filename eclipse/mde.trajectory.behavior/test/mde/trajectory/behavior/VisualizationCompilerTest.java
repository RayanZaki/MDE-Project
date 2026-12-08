package mde.trajectory.behavior;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import mde.trajectory.behavior.VisualizationCompiler.Chart;
import mde.trajectory.behavior.VisualizationCompiler.Group;
import mde.trajectory.behavior.VisualizationCompiler.Options;
import mde.trajectory.behavior.VisualizationCompiler.Row;
import mde.trajectory.behavior.PointChartCompiler.Point;
import mde.trajectory.behavior.VisualizationRunner.Compiled;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EEnumLiteral;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class VisualizationCompilerTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void countsCategoriesAndGroupsByAgentFamily() throws Exception {
        Fixture fixture = fixture();
        Path spec = spec("actions.viz", "visualize ActionCounts from unified {"
                + " bar Action; x := kind; y := count(); series := trajectory.agent.family; }");
        Chart chart = VisualizationRunner.compile(spec, fixture.unified(), new Options(null, null, null, null)).chart();

        assertEquals("bar", chart.chartType());
        assertEquals("shared", chart.scope());
        assertEquals(2, chart.groups().size());
        assertEquals(List.of("SWE_AGENT", "OPENHANDS"),
                chart.groups().stream().map(Group::name).toList());
        assertEquals(6, row(chart, "SWE_AGENT", "Action").count());
        assertEquals(6, row(chart, "OPENHANDS", "Action").count());
        assertEquals(6.0, row(chart, "SWE_AGENT", "Action").value(), 0.0);
        assertEquals(6, row(chart, "SWE_AGENT", "Action").denominator());
        assertEquals(7, row(chart, "SWE_AGENT", "Action").evidence().size());
        assertTrue(row(chart, "SWE_AGENT", "Action").id().startsWith("bar:SWE_AGENT:"));
    }

    @Test
    public void exportsIndependentTimelinesForSelectedTrajectories() throws Exception {
        Fixture fixture = fixture();
        Path spec = spec("compare.viz", "visualize Compare from unified { sequence *; }");
        var compiled = VisualizationRunner.compile(spec, fixture.unified(), null, List.of("swe-t2", "oh-t2"));
        var views = VisualizationSerializer.document(compiled, tmp.getRoot().toPath().resolve("compare.vir.json"))
                .getAsJsonArray("views");
        assertEquals(2, views.size());
        JsonObject first = views.get(0).getAsJsonObject(), second = views.get(1).getAsJsonObject();
        assertEquals("SWE_AGENT", first.get("agent").getAsString());
        assertEquals("OPENHANDS", second.get("agent").getAsString());
        assertEquals("t2", second.get("task").getAsString());
        assertFalse(first.get("id").equals(second.get("id")));
        assertEquals("swe-t2", first.getAsJsonArray("nodes").get(0).getAsJsonObject()
                .getAsJsonObject("evidence").get("trajectory").getAsString());
        assertEquals("oh-t2", second.getAsJsonArray("nodes").get(0).getAsJsonObject()
                .getAsJsonObject("evidence").get("trajectory").getAsString());
    }

    @Test
    public void lineCountsAndSumsResetPerTrajectory() throws Exception {
        Fixture fixture = fixture();
        Path line = spec("line.viz", "visualize Counts from unified {"
                + " line Observation; x := index; y := count(); series := trajectory.agent.family; }");
        var count = VisualizationRunner.compile(line, fixture.unified(), null).pointChart();
        assertEquals(12, count.points().size());
        assertEquals(List.of(1.0, 2.0, 3.0, 4.0, 5.0), count.points().stream()
                .filter(point -> point.evidence().trajectory().equals("swe-t2")).map(Point::y).toList());
        assertEquals(1.0, count.points().stream()
                .filter(point -> point.evidence().trajectory().equals("oh-t2")).findFirst().orElseThrow().y(), 0.0);

        Path sum = spec("sum.viz", "visualize Sums from unified {"
                + " line Observation; x := index; y := cumulative(exitCode); }");
        var totals = VisualizationRunner.compile(sum, fixture.unified(),
                new Options("trajectory", "swe-t2", null, null)).pointChart();
        assertEquals("Cumulative exitCode", totals.yLabel());
        assertEquals(List.of(0.0, 1.0, 3.0, 3.0, 4.0), totals.points().stream().map(Point::y).toList());
    }

    @Test
    public void scatterKeepsNumericPairsAndReportsMissingValues() throws Exception {
        Fixture fixture = fixture();
        Path scatter = spec("scatter.viz", "visualize ExitByStep from unified {"
                + " scatter Observation; unit step; x := index; y := exitCode; }");
        var compiled = VisualizationRunner.compile(scatter, fixture.unified(),
                new Options("trajectory", "oh-t2", null, null));
        var chart = compiled.pointChart();
        assertEquals(1, chart.groups().get(0).missing());
        assertEquals(List.of(1, 2), chart.points().stream().map(Point::order).toList());
        assertEquals(List.of(3.0, 5.0), chart.points().stream().map(Point::x).toList());
        assertEquals(List.of(1.0, 2.0), chart.points().stream().map(Point::y).toList());
        Path output = tmp.getRoot().toPath().resolve("exports/scatter.vir.json");
        JsonObject view = VisualizationSerializer.document(compiled, output).getAsJsonArray("views").get(0).getAsJsonObject();
        assertEquals("points", view.get("type").getAsString());
        assertEquals("../corpus.xmi", view.getAsJsonArray("points").get(0).getAsJsonObject()
                .getAsJsonObject("evidence").get("uri").getAsString());
        Path invalid = spec("invalid-scatter.viz", "visualize Bad from unified { scatter Action; x := kind; y := index; }");
        assertThrows(IllegalArgumentException.class, () -> VisualizationRunner.compile(invalid, fixture.unified(), null));
        assertThrows(IllegalArgumentException.class, () -> VisualizationRunner.compile(scatter, fixture.unified(),
                new Options("all", null, "count", null)));
    }

    @Test
    public void stackedBarsPreserveTheCountsAndEvidenceOfEachSeries() throws Exception {
        Fixture fixture = fixture();
        String bindings = " Action; x := kind; y := count(); series := trajectory.agent.family; }";
        Path stacked = spec("stacked.viz", "visualize StackedActions from unified { stacked" + bindings);
        Path grouped = spec("grouped.viz", "visualize GroupedActions from unified { bar" + bindings);
        var compiled = VisualizationRunner.compile(stacked, fixture.unified(), null);
        Chart stack = compiled.chart();
        Chart bars = VisualizationRunner.compile(grouped, fixture.unified(), null).chart();

        assertEquals("stacked", stack.chartType());
        assertEquals("shared", stack.scope());
        assertEquals(12.0, stack.rows().stream().mapToDouble(Row::value).sum(), 0.0);
        assertEquals(bars.groups(), stack.groups());
        for (Row segment : stack.rows()) {
            Row bar = row(bars, segment.group(), segment.category());
            assertEquals(bar.count(), segment.count());
            assertEquals(bar.evidence(), segment.evidence());
        }
        var document = VisualizationSerializer.document(compiled, tmp.getRoot().toPath().resolve("stack.vir.json"));
        assertEquals("stacked", document.getAsJsonArray("views").get(0).getAsJsonObject().get("chart").getAsString());
        assertThrows(IllegalArgumentException.class, () -> VisualizationRunner.compile(stacked, fixture.unified(),
                new Options(null, null, "share", null)));
        Path noSeries = spec("no-series.viz", "visualize NoSeries from unified { stacked Action; x := kind; }");
        assertThrows(IllegalArgumentException.class, () -> VisualizationRunner.compile(noSeries, fixture.unified(), null));
    }

    @Test
    public void computesMeanMedianAndShareWithEligibleZeroCounts() throws Exception {
        Fixture fixture = fixture();
        Path mean = spec("mean.viz", "visualize MeanActions from unified {"
                + " bar Action; x := kind; y := mean(); series := trajectory.agent.family; }");
        Chart meanChart = VisualizationRunner.compile(mean, fixture.unified(), new Options(null, null, null, null))
                .chart();
        assertEquals(2.0, row(meanChart, "SWE_AGENT", "Action").value(), 0.0);
        assertEquals(2.0, row(meanChart, "OPENHANDS", "Action").value(), 0.0);
        assertEquals(3, row(meanChart, "SWE_AGENT", "Action").denominator());

        Path median = spec("median.viz", "visualize MedianActions from unified {"
                + " bar Action; x := kind; y := median(); series := trajectory.agent.family; }");
        Chart medianChart = VisualizationRunner.compile(median, fixture.unified(),
                new Options(null, null, null, null)).chart();
        assertEquals(1.0, row(medianChart, "SWE_AGENT", "Action").value(), 0.0);
        assertEquals(2.0, row(medianChart, "OPENHANDS", "Action").value(), 0.0);

        Path share = spec("share.viz", "visualize ShareSteps from unified {"
                + " bar *; x := kind; y := share(); series := trajectory.agent.family; }");
        Chart shareChart = VisualizationRunner.compile(share, fixture.unified(),
                new Options(null, null, null, null)).chart();
        assertEquals(0.5, row(shareChart, "SWE_AGENT", "Action").value(), 1e-9);
        assertEquals(0.5, row(shareChart, "SWE_AGENT", "Observation").value(), 1e-9);
        assertEquals(12, row(shareChart, "SWE_AGENT", "Action").denominator());
    }

    @Test
    public void putsZeroEligibleTrajectoriesIntoPerTrajectoryHistogram() throws Exception {
        Fixture fixture = fixture();
        Path spec = spec("repairs.viz", "visualize RepairsPerTrajectory from behavioral \"repairs\" {"
                + " histogram RepairAttempt; x := count(); unit trajectory; series := trajectory.agent.family; }");
        Chart chart = VisualizationRunner.compile(spec, fixture.repairs(),
                new Options(null, null, null, null, 2.0)).chart();

        assertEquals("histogram", chart.chartType());
        assertEquals("trajectory", chart.unit());
        assertEquals(6, chart.rows().size());
        assertEquals(2, bin(chart, "SWE_AGENT", 0).count());
        assertEquals(0, bin(chart, "SWE_AGENT", 2).count());
        assertEquals(1, bin(chart, "SWE_AGENT", 4).count());
        assertEquals(1, bin(chart, "OPENHANDS", 0).count());
        assertEquals(2, bin(chart, "OPENHANDS", 2).count());
        assertEquals(0, bin(chart, "OPENHANDS", 4).count());
        assertEquals(0.0, bin(chart, "SWE_AGENT", 0).start(), 0.0);
        assertEquals(2.0, bin(chart, "SWE_AGENT", 0).end(), 0.0);
        assertEquals(6.0, bin(chart, "SWE_AGENT", 4).end(), 0.0);
        assertEquals(3, bin(chart, "SWE_AGENT", 0).denominator());
        assertTrue(bin(chart, "SWE_AGENT", 0).evidence().size() >= 2);
        assertEquals(3, chart.groups().get(0).trajectories());
        assertEquals(3, chart.groups().get(0).tasks());
        assertEquals(0, chart.groups().get(0).missing());

        Chart frequency = VisualizationRunner.compile(spec, fixture.repairs(),
                new Options(null, null, "frequency", null, 2.0)).chart();
        assertEquals(2.0 / 3, bin(frequency, "SWE_AGENT", 0).value(), 1e-9);
        assertEquals(0.0, bin(frequency, "SWE_AGENT", 2).value(), 0.0);
        assertEquals(1.0 / 3, bin(frequency, "SWE_AGENT", 4).value(), 1e-9);
    }

    @Test
    public void usesOneCenteredBinForAConstantSample() throws Exception {
        Fixture fixture = fixture();
        Path spec = spec("one.viz", "visualize OneRepair from behavioral \"repairs\" {"
                + " histogram RepairAttempt; x := count(); unit trajectory; }");
        Chart chart = VisualizationRunner.compile(spec, fixture.repairs(),
                new Options("trajectory", "swe-t0", null, null, 2.0)).chart();
        assertEquals(1, chart.rows().size());
        assertEquals(-0.5, chart.rows().get(0).start(), 0.0);
        assertEquals(0.5, chart.rows().get(0).end(), 0.0);
        assertEquals(1, chart.rows().get(0).count());
    }

    @Test
    public void histogramsNumericStepValuesAndReportsMissingOnes() throws Exception {
        Fixture fixture = fixture();
        Path spec = spec("exit-codes.viz", "visualize ExitCodes from unified {"
                + " histogram Observation; x := exitCode; unit step; series := trajectory.agent.family; }");
        Chart chart = VisualizationRunner.compile(spec, fixture.unified(),
                new Options(null, null, null, null, 1.0)).chart();

        assertEquals(4, chart.rows().size());
        assertEquals(3, bin(chart, "SWE_AGENT", 0).count());
        assertEquals(3, bin(chart, "SWE_AGENT", 1).count());
        assertEquals(0, chart.groups().get(0).missing());
        assertEquals(1, chart.groups().get(1).missing());
        assertEquals(5, bin(chart, "OPENHANDS", 0).denominator());
    }

    @Test
    public void excludesMissingCategoricalValuesFromBarsAndReportsThem() throws Exception {
        Fixture fixture = fixture();
        Path spec = spec("tools.viz", "visualize Tools from unified {"
                + " bar Action; x := tool; series := trajectory.agent.family; }");
        Chart chart = VisualizationRunner.compile(spec, fixture.unified(), new Options(null, null, null, null))
                .chart();
        assertEquals(1, chart.groups().get(1).missing());
        assertEquals(5, row(chart, "OPENHANDS", "read").count());
        assertEquals(6, row(chart, "SWE_AGENT", "read").count());
    }

    @Test
    public void serializesStableVersionedJsonWithRelativeEvidence() throws Exception {
        Fixture fixture = fixture();
        Path spec = spec("serialize.viz", "visualize ActionCounts from unified {"
                + " bar Action; x := kind; y := count(); series := trajectory.agent.family; }");
        Compiled compiled = VisualizationRunner.compile(spec, fixture.unified(),
                new Options(null, null, null, null));
        Path output = tmp.getRoot().toPath().resolve("output").resolve("actions.vir.json");
        VisualizationSerializer.write(compiled, output);

        String first = Files.readString(output);
        JsonObject document = JsonParser.parseString(first).getAsJsonObject();
        assertEquals("1.0", document.get("schemaVersion").getAsString());
        assertEquals("ActionCounts", document.getAsJsonObject("declaration").get("name").getAsString());
        String uri = document.getAsJsonArray("sources").get(0).getAsJsonObject().get("uri").getAsString();
        assertEquals("../corpus.xmi", uri);
        assertTrue(document.getAsJsonArray("sources").get(0).getAsJsonObject()
                .get("fingerprint").getAsString().matches("^sha256:[0-9a-f]{64}$"));
        JsonObject row = document.getAsJsonArray("views").get(0).getAsJsonObject()
                .getAsJsonArray("rows").get(0).getAsJsonObject();
        assertEquals("../corpus.xmi",
                row.getAsJsonArray("evidence").get(0).getAsJsonObject().get("uri").getAsString());
        assertNotNull(row.getAsJsonArray("evidence").get(0).getAsJsonObject().get("fragment").getAsString());

        assertEquals(first, VisualizationSerializer.json(
                VisualizationRunner.compile(spec, fixture.unified(), new Options(null, null, null, null)), output));

        assertTrue(VisualizationSerializer.isCurrent(output));
        Files.writeString(fixture.unified(), Files.readString(fixture.unified()) + "\n");
        assertFalse(VisualizationSerializer.isCurrent(output));
    }

    @Test
    public void keepsADeclaredKindWithZeroInstancesAsAnEmptySelection() throws Exception {
        Fixture fixture = fixture();
        Files.writeString(tmp.getRoot().toPath().resolve("repairs.behavior"),
                "transform from behavioral \"classify\" {"
                        + " rule ghost { match RepairAttempt as step; emit \"Ghost\"; } }");
        Path spec = spec("ghosts.viz", "visualize Ghosts from behavioral \"repairs\" {"
                + " bar Ghost; x := kind; }");
        Chart chart = VisualizationRunner.compile(spec, fixture.repairs(),
                new Options(null, null, null, null)).chart();
        assertTrue(chart.rows().isEmpty());
        assertEquals(1, chart.groups().size());
        assertEquals(6, chart.groups().get(0).trajectories());
    }

    @Test
    public void parsesShippedVisualizationExamples() throws Exception {
        Path examples = Path.of("../examples/visualization");
        try (var files = Files.list(examples)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".viz")).toList()) {
                assertTrue(file + " should be a visualization declaration",
                        BehaviorRunner.readDeclaration(file) instanceof mde.trajectory.behavior.behavior.Visualization);
            }
        }
    }

    @Test
    public void reportsUnknownSelectorsTrajectoriesAndNumericFields() throws Exception {
        Fixture fixture = fixture();
        Path unknown = spec("unknown.viz", "visualize Bad from unified { bar Nope; x := kind; }");
        assertThrows(IllegalArgumentException.class,
                () -> VisualizationRunner.compile(unknown, fixture.unified(), new Options(null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> VisualizationRunner.compile(
                spec("trajectory.viz", "visualize One from unified { bar Action; x := kind; }"),
                fixture.unified(), new Options("trajectory", "missing", null, null)));
        assertThrows(IllegalArgumentException.class, () -> VisualizationRunner.compile(
                spec("numeric.viz", "visualize BadNumber from unified {"
                        + " histogram Action; x := tool; unit step; }"),
                fixture.unified(), new Options(null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> VisualizationRunner.compile(
                spec("unit.viz", "visualize MissingUnit from unified {"
                        + " histogram Action; x := tool; }"),
                fixture.unified(), new Options(null, null, null, null)));
    }

    private record Fixture(Path unified, Path repairs) {}

    private Fixture fixture() throws Exception {
        Path root = tmp.getRoot().toPath();
        ResourceSet resources = new ResourceSetImpl();
        resources.getResourceFactoryRegistry().getExtensionToFactoryMap().put("ecore",
                new EcoreResourceFactoryImpl());
        resources.getResourceFactoryRegistry().getExtensionToFactoryMap().put("xmi",
                new XMIResourceFactoryImpl());
        EPackage trajectory = load(resources, "model/trajectory.ecore");
        EPackage behavior = load(resources, "model/behavior.ecore");

        Resource unifiedResource = resources.createResource(file(root.resolve("corpus.xmi")));
        EObject corpus = create(trajectory, "Corpus");
        unifiedResource.getContents().add(corpus);

        Map<String, EObject> tasks = new LinkedHashMap<>();
        for (int i = 0; i < 3; i++) {
            EObject task = create(trajectory, "Task");
            set(task, "instanceId", "t" + i);
            elements(corpus, "tasks").add(task);
            tasks.put("t" + i, task);
        }
        EObject swe = agent(trajectory, corpus, "SWE_AGENT");
        EObject openhands = agent(trajectory, corpus, "OPENHANDS");

        int[][] counts = {{0, 1, 5, 1, 2, 3}};
        List<EObject> trajectories = new java.util.ArrayList<>();
        int run = 0;
        for (String family : List.of("SWE_AGENT", "OPENHANDS")) {
            for (int task = 0; task < 3; task++) {
                int actions = counts[0][run++];
                EObject trajectoryObject = create(trajectory, "Trajectory");
                set(trajectoryObject, "runId", (family.equals("SWE_AGENT") ? "swe" : "oh") + "-t" + task);
                set(trajectoryObject, "task", tasks.get("t" + task));
                set(trajectoryObject, "agent", family.equals("SWE_AGENT") ? swe : openhands);
                elements(corpus, "trajectories").add(trajectoryObject);
                trajectories.add(trajectoryObject);
                for (int index = 0; index < actions; index++) {
                    EObject action = create(trajectory, "Action");
                    set(action, "index", index * 2);
                    if (!(family.equals("OPENHANDS") && task == 2 && index == 2)) set(action, "tool", "read");
                    elements(trajectoryObject, "steps").add(action);

                    EObject observation = create(trajectory, "Observation");
                    set(observation, "index", index * 2 + 1);
                    set(observation, "action", action);
                    if (!(family.equals("OPENHANDS") && task == 2 && index == 0)) {
                        set(observation, "exitCode", index % 3);
                    }
                    elements(trajectoryObject, "steps").add(observation);
                }
            }
        }
        unifiedResource.save(null);

        Resource repairsResource = resources.createResource(file(root.resolve("repairs.xmi")));
        EObject behaviorCorpus = create(behavior, "BehaviorCorpus");
        repairsResource.getContents().add(behaviorCorpus);
        for (int i = 0; i < trajectories.size(); i++) {
            EObject source = trajectories.get(i);
            EObject derived = create(behavior, "BehaviorTrajectory");
            set(derived, "origin", source);
            elements(behaviorCorpus, "trajectories").add(derived);
            int repairs = counts[0][i];
            List<EObject> steps = elements(source, "steps");
            for (int index = 0; index < repairs; index++) {
                EObject step = create(behavior, "BehaviorStep");
                set(step, "kind", "RepairAttempt");
                elements(step, "origins").add(steps.get(index * 2));
                elements(derived, "steps").add(step);
            }
        }
        repairsResource.save(null);
        return new Fixture(root.resolve("corpus.xmi"), root.resolve("repairs.xmi"));
    }

    private static EObject agent(EPackage model, EObject corpus, String family) {
        EObject agent = create(model, "Agent");
        EEnum families = (EEnum) model.getEClassifier("AgentFamily");
        EEnumLiteral literal = families.getEEnumLiteral(family);
        set(agent, "family", literal.getInstance());
        set(agent, "modelName", "test-model");
        EEnum provenance = (EEnum) model.getEClassifier("Provenance");
        set(agent, "modelNameProvenance", provenance.getEEnumLiteral("OBSERVED").getInstance());
        elements(corpus, "agents").add(agent);
        return agent;
    }

    private Path spec(String name, String text) throws Exception {
        Path path = tmp.getRoot().toPath().resolve(name);
        Files.writeString(path, text);
        return path;
    }

    private static Row row(Chart chart, String group, String category) {
        return chart.rows().stream()
                .filter(row -> row.group().equals(group) && category.equals(row.category()))
                .findFirst().orElseThrow();
    }

    private static Row bin(Chart chart, String group, double start) {
        return chart.rows().stream()
                .filter(row -> row.group().equals(group) && row.start() != null
                        && Math.abs(row.start() - start) < 1e-9)
                .findFirst().orElseThrow();
    }

    private static EPackage load(ResourceSet resources, String file) {
        EPackage model = (EPackage) resources.getResource(
                file(Path.of(file)), true).getContents().get(0);
        resources.getPackageRegistry().put(model.getNsURI(), model);
        return model;
    }

    private static URI file(Path path) {
        return URI.createFileURI(path.toAbsolutePath().normalize().toString());
    }

    private static EObject create(EPackage model, String classifier) {
        return model.getEFactoryInstance().create((org.eclipse.emf.ecore.EClass) model.getEClassifier(classifier));
    }

    private static void set(EObject object, String feature, Object value) {
        object.eSet(object.eClass().getEStructuralFeature(feature), value);
    }

    @SuppressWarnings("unchecked")
    private static List<EObject> elements(EObject object, String feature) {
        return (List<EObject>) object.eGet(object.eClass().getEStructuralFeature(feature));
    }
}
