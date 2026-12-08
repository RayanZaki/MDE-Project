package mde.trajectory.behavior;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import mde.trajectory.behavior.SequenceCompiler.Sequence;
import mde.trajectory.behavior.PointChartCompiler.PointChart;
import mde.trajectory.behavior.TransitionCompiler.Graph;
import mde.trajectory.behavior.VisualizationCompiler.Chart;
import mde.trajectory.behavior.VisualizationCompiler.Evidence;
import mde.trajectory.behavior.VisualizationCompiler.Group;
import mde.trajectory.behavior.VisualizationCompiler.Row;

/** Serializes a compiled view as the versioned visualization intermediate representation. */
public final class VisualizationSerializer {
    public static final String SCHEMA_VERSION = "1.0";
    public static final String SCHEMA = "https://mde-project/visualization/1.0/visualization.schema.json";
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().serializeNulls().create();

    private VisualizationSerializer() {}

    public static JsonObject document(VisualizationRunner.Compiled compiled, Path outputFile) {
        Path output = outputFile.toAbsolutePath().normalize();
        String uri = relative(compiled.input(), output);
        JsonObject document = new JsonObject();
        document.addProperty("schemaVersion", SCHEMA_VERSION);
        document.addProperty("schema", SCHEMA);

        JsonObject declaration = new JsonObject();
        declaration.addProperty("name", compiled.declaration().getName());
        declaration.addProperty("source", compiled.declaration().getSource().getLiteral());
        if (compiled.declaration().getInputFile() != null) {
            declaration.addProperty("input", compiled.declaration().getInputFile());
        }
        document.add("declaration", declaration);
        document.addProperty("title", compiled.declaration().getName());

        JsonArray sources = new JsonArray();
        for (var model : compiled.sources()) {
            JsonObject source = new JsonObject();
            source.addProperty("role", model.role());
            source.addProperty("uri", relative(model.path(), output));
            source.addProperty("root", model.root());
            source.addProperty("fingerprint", model.fingerprint());
            sources.add(source);
        }
        document.add("sources", sources);

        JsonArray views = new JsonArray();
        if (!compiled.sequences().isEmpty()) {
            for (Sequence lane : compiled.sequences()) {
                JsonObject view = sequence(lane, uri, output);
                if (compiled.sequences().size() > 1) view.addProperty("id", lane.title() + ":" + lane.trajectory());
                views.add(view);
            }
        } else {
            views.add(switch (compiled.declaration().getChart()) {
                case TRANSITIONS -> graph(compiled.graph(), uri);
                case LINE, SCATTER -> pointView(compiled.pointChart(), uri);
                default -> view(compiled.chart(), uri);
            });
        }
        document.add("views", views);
        return document;
    }

    public static String json(VisualizationRunner.Compiled compiled, Path outputFile) {
        return JSON.toJson(document(compiled, outputFile)) + "\n";
    }

    public static void write(VisualizationRunner.Compiled compiled, Path outputFile) throws IOException {
        Path target = outputFile.toAbsolutePath().normalize();
        Files.createDirectories(target.getParent());
        Path pending = Files.createTempFile(target.getParent(), ".vir-", ".tmp");
        try {
            Files.writeString(pending, json(compiled, outputFile), StandardCharsets.UTF_8);
            Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    /** True when every input model still matches the fingerprint saved with the artifact. */
    public static boolean isCurrent(Path documentFile) throws IOException {
        JsonObject document = JsonParser.parseString(Files.readString(documentFile)).getAsJsonObject();
        return isCurrent(document, documentFile);
    }

    public static boolean isCurrent(JsonObject document, Path documentFile) throws IOException {
        if (!document.has("sources") || !document.get("sources").isJsonArray()) return false;
        Path base = documentFile.toAbsolutePath().normalize().getParent();
        try {
            for (var element : document.getAsJsonArray("sources")) {
                JsonObject source = element.getAsJsonObject();
                if (!source.has("uri") || !source.has("fingerprint")) return false;
                String uri = source.get("uri").getAsString();
                Path model = uri.contains("://") ? Path.of(URI.create(uri)) : base.resolve(uri).normalize();
                if (!Files.isRegularFile(model)) return false;
                if (!source.get("fingerprint").getAsString().equals(VisualizationRunner.fingerprint(model))) {
                    return false;
                }
            }
        } catch (RuntimeException malformed) {
            return false;
        }
        return true;
    }

    private static JsonObject view(Chart chart, String uri) {
        JsonObject view = new JsonObject();
        view.addProperty("id", chart.title());
        view.addProperty("type", "chart");
        view.addProperty("chart", chart.chartType());
        view.addProperty("title", chart.title());
        view.addProperty("scope", chart.scope());
        view.addProperty("unit", chart.unit());
        view.addProperty("aggregation", chart.aggregation());
        JsonObject axes = new JsonObject();
        axes.add("x", label(chart.xLabel()));
        axes.add("y", label(chart.yLabel()));
        view.add("axes", axes);

        JsonArray groups = new JsonArray();
        for (Group group : chart.groups()) groups.add(group(group));
        view.add("groups", groups);

        JsonArray rows = new JsonArray();
        for (Row row : chart.rows()) rows.add(row(row, uri));
        view.add("rows", rows);
        return view;
    }

    private static JsonObject sequence(Sequence sequence, String uri, Path output) {
        JsonObject view = new JsonObject();
        view.addProperty("id", sequence.title());
        view.addProperty("title", sequence.title());
        view.addProperty("type", "sequence");
        view.addProperty("scope", "trajectory");
        view.addProperty("trajectory", sequence.trajectory());
        if (sequence.agent() != null) view.addProperty("agent", sequence.agent());
        if (sequence.task() != null) view.addProperty("task", sequence.task());
        JsonObject layout = new JsonObject();
        layout.addProperty("direction", "horizontal");
        view.add("layout", layout);

        JsonArray nodes = new JsonArray();
        for (var node : sequence.nodes()) {
            JsonObject row = item(node.id(), node.kind(), node.label(), node.outcome());
            row.addProperty("position", node.position());
            row.add("evidence", evidence(node.evidence(), uri));
            nodes.add(row);
        }
        view.add("nodes", nodes);
        view.add("edges", JSON.toJsonTree(sequence.edges()));
        JsonArray groups = new JsonArray();
        for (var group : sequence.groups()) {
            JsonObject row = item(group.id(), group.kind(), group.label(), group.outcome());
            row.add("members", JSON.toJsonTree(group.members()));
            row.add("children", JSON.toJsonTree(group.children()));
            row.add("evidence", evidence(group.evidence(), relative(group.model(), output)));
            groups.add(row);
        }
        view.add("groups", groups);
        return view;
    }

    private static JsonObject item(String id, String kind, String label, String outcome) {
        JsonObject row = new JsonObject();
        row.addProperty("id", id);
        row.addProperty("kind", kind);
        row.addProperty("label", label);
        row.addProperty("outcome", outcome);
        return row;
    }

    private static JsonObject pointView(PointChart chart, String uri) {
        JsonObject view = new JsonObject();
        view.addProperty("id", chart.title());
        view.addProperty("title", chart.title());
        view.addProperty("type", "points");
        view.addProperty("chart", chart.chart());
        view.addProperty("scope", chart.scope());
        view.addProperty("unit", "step");
        JsonObject axes = new JsonObject();
        axes.add("x", label(chart.xLabel()));
        axes.add("y", label(chart.yLabel()));
        view.add("axes", axes);
        JsonArray groups = new JsonArray();
        for (Group series : chart.groups()) groups.add(group(series));
        view.add("groups", groups);

        JsonArray points = new JsonArray();
        for (var point : chart.points()) {
            JsonObject row = new JsonObject();
            row.addProperty("id", point.id());
            row.addProperty("group", point.group());
            row.addProperty("order", point.order());
            row.addProperty("x", point.x());
            row.addProperty("y", point.y());
            row.add("evidence", evidence(point.evidence(), uri));
            points.add(row);
        }
        view.add("points", points);
        return view;
    }

    private static JsonObject graph(Graph graph, String uri) {
        JsonObject view = new JsonObject();
        view.addProperty("id", graph.title());
        view.addProperty("title", graph.title());
        view.addProperty("type", "graph");
        view.addProperty("key", graph.key());
        view.addProperty("scope", graph.scope());
        view.addProperty("trajectory", graph.trajectory());
        view.addProperty("trajectories", graph.trajectories());
        view.addProperty("tasks", graph.tasks());
        view.addProperty("missing", graph.missing());
        JsonObject layout = new JsonObject();
        layout.addProperty("direction", "directed");
        view.add("layout", layout);

        JsonArray nodes = new JsonArray();
        for (var node : graph.nodes()) {
            JsonObject row = new JsonObject();
            row.addProperty("id", node.id());
            row.addProperty("label", node.label());
            row.addProperty("count", node.count());
            JsonArray refs = new JsonArray();
            for (Evidence reference : node.evidence()) refs.add(evidence(reference, uri));
            row.add("evidence", refs);
            nodes.add(row);
        }
        view.add("nodes", nodes);

        JsonArray edges = new JsonArray();
        for (var edge : graph.edges()) {
            JsonObject row = new JsonObject();
            row.addProperty("id", edge.id());
            row.addProperty("from", edge.from());
            row.addProperty("to", edge.to());
            row.addProperty("count", edge.count());
            row.addProperty("outgoing", edge.outgoing());
            row.addProperty("probability", edge.probability());
            JsonArray occurrences = new JsonArray();
            for (var occurrence : edge.occurrences()) {
                JsonObject pair = new JsonObject();
                pair.add("from", evidence(occurrence.from(), uri));
                pair.add("to", evidence(occurrence.to(), uri));
                occurrences.add(pair);
            }
            row.add("occurrences", occurrences);
            edges.add(row);
        }
        view.add("edges", edges);
        return view;
    }

    private static JsonObject group(Group group) {
        JsonObject object = new JsonObject();
        object.addProperty("name", group.name());
        object.addProperty("trajectories", group.trajectories());
        object.addProperty("tasks", group.tasks());
        object.addProperty("missing", group.missing());
        return object;
    }

    private static JsonObject row(Row row, String uri) {
        JsonObject object = new JsonObject();
        object.addProperty("id", row.id());
        object.addProperty("group", row.group());
        if (row.category() != null) object.addProperty("category", row.category());
        else object.add("category", JsonNull.INSTANCE);
        if (row.start() != null) object.addProperty("start", row.start());
        else object.add("start", JsonNull.INSTANCE);
        if (row.end() != null) object.addProperty("end", row.end());
        else object.add("end", JsonNull.INSTANCE);
        if (row.value() != null) object.addProperty("value", row.value());
        else object.add("value", JsonNull.INSTANCE);
        object.addProperty("count", row.count());
        object.addProperty("denominator", row.denominator());
        JsonArray evidence = new JsonArray();
        for (Evidence reference : row.evidence()) evidence.add(evidence(reference, uri));
        object.add("evidence", evidence);
        return object;
    }

    private static JsonObject evidence(Evidence reference, String uri) {
        JsonObject object = new JsonObject();
        object.addProperty("uri", uri);
        if (reference.fragment() != null) object.addProperty("fragment", reference.fragment());
        else object.add("fragment", JsonNull.INSTANCE);
        object.addProperty("trajectory", reference.trajectory());
        return object;
    }

    private static JsonObject label(String value) {
        JsonObject object = new JsonObject();
        object.addProperty("label", value);
        return object;
    }

    private static String relative(Path input, Path output) {
        Path target = input.toAbsolutePath().normalize();
        Path base = output.getParent();
        if (base == null) return target.toUri().toString();
        try {
            Path existing = base;
            while (!Files.exists(existing)) existing = existing.getParent();
            Path realBase = existing.toRealPath().resolve(existing.relativize(base));
            return realBase.relativize(target).toString().replace('\\', '/');
        } catch (IOException unavailable) {
            return base.relativize(target).toString().replace('\\', '/');
        } catch (IllegalArgumentException differentRoots) {
            return target.toUri().toString();
        }
    }
}
