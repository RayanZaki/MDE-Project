package mde.trajectory.behavior;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;

/** Loopback-only workbench for behavioral transformations. */
public final class BehaviorDemo {
    private static final Gson JSON = new Gson();
    private static final Path EXAMPLES = Path.of("../examples/behavior");
    private static final Path WORKBENCH = Path.of("output/workbench");
    private static final Path FILES = Path.of("..").resolve(WORKBENCH).resolve("files");
    private static final Path RUNS = Path.of("..").resolve(WORKBENCH).resolve("runs");
    private static final Set<String> MAPPINGS = Set.of("action-labels.json", "test-outcomes.json");
    private static final Pattern FILE_NAME = Pattern.compile("[a-z0-9_-][a-z0-9_.-]{0,79}\\.behaviou?r",
            Pattern.CASE_INSENSITIVE);
    private static final int MAX_REQUEST_BYTES = 128 * 1024;

    private BehaviorDemo() {}

    public static void main(String[] args) throws IOException {
        if (args.length > 2) throw new IllegalArgumentException("Usage: BehaviorDemo [corpus.xmi] [port]");
        Path corpus = Path.of(args.length > 0 ? args[0] : "../output/corpus.xmi").toRealPath();
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 8765;
        byte[] page = Files.readAllBytes(Path.of("../viewer/templates/behavior-demo.html"));
        Map<String, String> defaults = Map.of(
                "classify", Files.readString(EXAMPLES.resolve("classify.behavior")),
                "repair", Files.readString(EXAMPLES.resolve("repair.behavior")));
        EObject unified = BehaviorRunner.loadUnified(corpus);
        List<Map<String, String>> runs = children(unified, "trajectories").stream().map(BehaviorDemo::describe).toList();
        Map<String, Object> inputs = Map.of("runs", runs, "unifiedFields", unifiedFields(unified.eClass()));
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        String address = "127.0.0.1:" + server.getAddress().getPort();
        server.createContext("/", exchange -> handle(exchange, corpus, page, defaults, inputs, runs, address));
        server.start();
        System.out.println("Behavior demo: http://" + address + "/");
    }

    private static void handle(HttpExchange exchange, Path corpus, byte[] page,
            Map<String, String> defaults, Map<String, Object> inputs, List<Map<String, String>> trajectories,
            String address) throws IOException {
        try {
            if (!address.equals(exchange.getRequestHeaders().getFirst("Host"))) {
                respond(exchange, 403, Map.of("error", "Open the demo using http://" + address + "/"));
                return;
            }
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();
            if ("/".equals(path) && "GET".equals(method)) {
                send(exchange, 200, "text/html; charset=utf-8", page);
            } else if ("/api/examples".equals(path) && "GET".equals(method)) {
                respond(exchange, 200, defaults);
            } else if ("/api/trajectories".equals(path) && "GET".equals(method)) {
                respond(exchange, 200, inputs);
            } else if ("/api/files".equals(path) && "GET".equals(method)) {
                respond(exchange, 200, savedFiles());
            } else if (("/api/run".equals(path) || "/api/files".equals(path)) && "POST".equals(method)) {
                String origin = exchange.getRequestHeaders().getFirst("Origin");
                String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
                if ((origin != null && !origin.equals("http://" + address)) || !"application/json".equals(contentType)) {
                    respond(exchange, 403, Map.of("error", "Use the local workbench to submit this request."));
                    return;
                }
                byte[] body = exchange.getRequestBody().readNBytes(MAX_REQUEST_BYTES + 1);
                if (body.length > MAX_REQUEST_BYTES) {
                    respond(exchange, 413, Map.of("error", "The workbench request exceeds 128 KiB."));
                    return;
                }
                try {
                    JsonObject request = JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
                    if ("/api/files".equals(path)) {
                        respond(exchange, 200, Map.of("path", saveFile(readSource(request))));
                        return;
                    }
                    int trajectory = request.get("trajectory").getAsInt();
                    if (trajectory < 0 || trajectory >= trajectories.size()) {
                        throw new IllegalArgumentException("Choose an input trajectory.");
                    }
                    JsonArray pipeline = request.getAsJsonArray("pipeline");
                    if (pipeline.size() < 1 || pipeline.size() > 16) {
                        throw new IllegalArgumentException("Run between one and sixteen transformations.");
                    }
                    respond(exchange, 200, run(corpus, trajectory, trajectories.get(trajectory), pipeline));
                } catch (Exception failure) {
                    String message = failure.getMessage();
                    respond(exchange, 400, Map.of("error", message == null ? "The workbench request failed." : message));
                }
            } else {
                respond(exchange, 404, Map.of("error", "Page not found."));
            }
        } finally {
            exchange.close();
        }
    }

    private record SourceFile(String name, String text) {}

    private static SourceFile readSource(JsonObject file) {
        var name = file.get("name");
        var text = file.get("text");
        if (name == null || !name.isJsonPrimitive() || !name.getAsJsonPrimitive().isString()
                || !FILE_NAME.matcher(name.getAsString()).matches()
                || text == null || !text.isJsonPrimitive() || !text.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Expected a .behavior file name and its source text.");
        }
        return new SourceFile(name.getAsString(), text.getAsString());
    }

    private static Map<String, String> savedFiles() throws IOException {
        Map<String, String> saved = new LinkedHashMap<>();
        if (!Files.isDirectory(FILES)) return saved;
        try (var files = Files.list(FILES)) {
            for (Path file : files.sorted().toList()) {
                String name = file.getFileName().toString();
                if (FILE_NAME.matcher(name).matches() && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    saved.put(name, Files.readString(file));
                }
            }
        }
        return saved;
    }

    private static String saveFile(SourceFile source) throws IOException {
        Files.createDirectories(FILES);
        Path pending = Files.createTempFile(FILES, ".pending-", ".tmp");
        try {
            Files.writeString(pending, source.text());
            Files.move(pending, FILES.resolve(source.name()), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
        }
        return WORKBENCH.resolve("files").resolve(source.name()).toString();
    }

    private static Map<String, Object> run(Path corpus, int trajectory, Map<String, String> trajectoryDetails,
            JsonArray pipeline) throws Exception {
        List<SourceFile> stages = new ArrayList<>();
        for (var entry : pipeline) stages.add(readSource(entry.getAsJsonObject()));
        Files.createDirectories(RUNS);
        Path pending = Files.createTempDirectory(RUNS, ".pending-");
        String name = pending.getFileName().toString().replace(".pending-", "run-");
        try {
            Path sources = Files.createDirectory(pending.resolve("sources"));
            for (String mapping : MAPPINGS) Files.copy(EXAMPLES.resolve(mapping), sources.resolve(mapping));
            Path input = Files.copy(corpus, pending.resolve("corpus.xmi"));
            EObject result = null;
            for (int index = 0; index < stages.size(); index++) {
                SourceFile stage = stages.get(index);
                Path source = sources.resolve(stage.name());
                Files.writeString(source, stage.text(), java.nio.file.StandardOpenOption.CREATE_NEW);
                String base = stage.name().substring(0, stage.name().lastIndexOf('.'));
                Path output = pending.resolve("%02d-%s.xmi".formatted(index + 1, base));
                Path specification = source;
                if (!stage.name().endsWith(".behavior")) {
                    specification = Files.createTempFile(sources, ".parse-", ".behavior");
                    Files.writeString(specification, stage.text());
                }
                try {
                    result = apply(stage.name(), specification, input, output, index == 0 ? trajectory : null);
                } finally {
                    if (!specification.equals(source)) Files.deleteIfExists(specification);
                }
                input = output;
            }
            var snapshot = Map.of("format", "trajectory-workbench-run-v1", "trajectory", trajectoryDetails,
                    "pipeline", stages);
            Files.writeString(pending.resolve("run.json"), JSON.toJson(snapshot));
            Map<String, Object> response = new LinkedHashMap<>(
                    new Presentation().result(children(result, "trajectories").get(0)));
            response.put("savedRun", WORKBENCH.resolve("runs").resolve(name).toString());
            Files.move(pending, RUNS.resolve(name), StandardCopyOption.ATOMIC_MOVE);
            return response;
        } finally {
            if (Files.exists(pending)) {
                try (var remaining = Files.walk(pending)) {
                    for (Path file : remaining.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
                }
            }
        }
    }

    private static EObject apply(String stage, Path specification, Path input, Path output, Integer trajectory) {
        try {
            return BehaviorRunner.transform(specification, input, output, MAPPINGS, trajectory);
        } catch (Exception failure) {
            throw new IllegalArgumentException(stage + ": " + failure.getMessage(), failure);
        }
    }

    private static void respond(HttpExchange exchange, int status, Map<String, ?> payload) throws IOException {
        send(exchange, status, "application/json; charset=utf-8", JSON.toJson(payload).getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange exchange, int status, String type, byte[] bytes) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static final class Presentation {
        private final Map<EObject, String> ids = new IdentityHashMap<>();
        private final Map<String, Object> steps = new LinkedHashMap<>();

        Map<String, Object> result(EObject trajectory) {
            List<List<String>> models = new ArrayList<>();
            for (EObject source = trajectory; source != null; source = (EObject) property(source, "origin")) {
                models.add(0, sequence(source));
            }
            return Map.of("models", models, "steps", steps);
        }

        private List<String> sequence(EObject trajectory) {
            List<String> sequence = new ArrayList<>();
            for (EObject element : children(trajectory, "steps")) sequence.add(step(element));
            return sequence;
        }

        private String step(EObject object) {
            String existing = ids.get(object);
            if (existing != null) return existing;
            String id = Integer.toString(ids.size() + 1);
            ids.put(object, id);

            boolean behavioral = "BehaviorStep".equals(object.eClass().getName());
            Map<String, String> fields = new LinkedHashMap<>();
            List<String> origins = new ArrayList<>();
            if (behavioral) {
                for (EObject field : children(object, "fields")) {
                    fields.put(display(property(field, "name")), display(property(field, "value")));
                }
                for (EObject origin : children(object, "origins")) origins.add(step(origin));
            } else {
                for (EAttribute feature : object.eClass().getEAllAttributes()) {
                    Object value = object.eGet(feature);
                    if (!feature.isMany() && value != null) fields.put(feature.getName(), display(value));
                }
            }
            EObject source = (EObject) property(object, "source");
            String raw = source == null ? "" : display(property(source, "file"))
                    + " · record " + display(property(source, "itemIndex"))
                    + " · " + display(property(source, "field"));
            steps.put(id, Map.of("kind", behavioral ? display(property(object, "kind")) : object.eClass().getName(),
                    "rule", display(property(object, "rule")), "fields", fields, "origins", origins, "raw", raw));
            return id;
        }
    }

    private static Map<String, String> describe(EObject trajectory) {
        EObject task = (EObject) property(trajectory, "task");
        EObject agent = (EObject) property(trajectory, "agent");
        return Map.of("task", display(property(task, "instanceId")), "runId", display(property(trajectory, "runId")),
                "agent", display(property(agent, "family")));
    }

    private static Map<String, Map<String, String>> unifiedFields(EClass root) {
        Map<String, Map<String, String>> classes = new LinkedHashMap<>();
        for (var classifier : root.getEPackage().getEClassifiers()) {
            if (!(classifier instanceof EClass type)) continue;
            Map<String, String> fields = new LinkedHashMap<>();
            for (EStructuralFeature field : type.getEAllStructuralFeatures()) {
                if (field.isMany()) continue;
                if (field instanceof EReference) fields.put(field.getName(), field.getEType().getName());
                else if (!"EDate".equals(field.getEType().getName())) fields.put(field.getName(), "");
            }
            classes.put(type.getName(), fields);
        }
        return classes;
    }

    private static Object property(EObject object, String name) {
        EStructuralFeature feature = object == null ? null : object.eClass().getEStructuralFeature(name);
        return feature == null ? null : object.eGet(feature);
    }

    @SuppressWarnings("unchecked")
    private static List<EObject> children(EObject object, String name) {
        return (List<EObject>) property(object, name);
    }

    private static String display(Object value) {
        return value == null ? "" : value.toString();
    }
}
