package mde.trajectory.behavior;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import mde.trajectory.behavior.VisualizationCompiler.Options;
import mde.trajectory.behavior.behavior.Source;
import mde.trajectory.behavior.behavior.Transformation;
import mde.trajectory.behavior.behavior.Visualization;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;

/** Loopback-only workbench for behavioral transformations. */
public final class BehaviorDemo {
    private static final Gson JSON = new Gson();
    private static final Path EXAMPLES = Path.of("../examples/behavior");
    private static final Path CHART_EXAMPLES = Path.of("../examples/visualization");
    private static final Path WORKBENCH = Path.of("workbench");
    private static final Path DEMO_PROFILE = Path.of("../workbench/demo.txt");
    private static final Path FILES = Path.of("..").resolve(WORKBENCH).resolve("files");
    private static final Path MODELS = Path.of("..").resolve(WORKBENCH).resolve("models");
    private static final Path VISUALIZATIONS = Path.of("..").resolve(WORKBENCH).resolve("visualizations");
    private static final Set<String> EXAMPLE_MAPPINGS = Set.of("action-labels.yaml", "test-outcomes.yaml");
    private static final Pattern FILE_NAME = Pattern.compile("[a-z0-9_-][a-z0-9_.-]{0,79}\\.behaviou?r",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MAPPING_NAME = Pattern.compile("[a-z0-9_-][a-z0-9_.-]{0,79}\\.ya?ml",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CHART_NAME = Pattern.compile("[a-z0-9_-][a-z0-9_.-]{0,79}\\.viz",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MODEL_NAME = Pattern.compile("[a-z0-9_-][a-z0-9_.-]{0,99}\\.xmi",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MODEL_ORIGIN = Pattern.compile("<origin href=\"([^\"#]+)#");
    private static final Pattern EXPORT_NAME = Pattern.compile("[a-z0-9_-][a-z0-9_.-]{0,79}\\.vir\\.json",
            Pattern.CASE_INSENSITIVE);
    private static final int MAX_REQUEST_BYTES = 128 * 1024;

    private BehaviorDemo() {}

    public static void main(String[] args) throws IOException {
        if (args.length > 2) throw new IllegalArgumentException("Usage: BehaviorDemo [corpus.xmi] [port]");
        Path corpus = Path.of(args.length > 0 ? args[0] : "../workbench/corpus.xmi").toRealPath();
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 8765;
        byte[] page = Files.readAllBytes(Path.of("../viewer/templates/behavior-demo.html"));
        Map<String, String> defaults = Map.of(
                "classify", Files.readString(EXAMPLES.resolve("classify.behavior")),
                "repair", Files.readString(EXAMPLES.resolve("repair.behavior")));
        DemoProfile profile = demoProfile();
        EObject unified = BehaviorRunner.loadUnified(corpus);
        List<JsonObject> runs = children(unified, "trajectories").stream().map(BehaviorDemo::describe).toList();
        Map<String, Object> inputs = Map.of("runs", runs, "unifiedFields", unifiedFields(unified.eClass()));
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        String address = "127.0.0.1:" + server.getAddress().getPort();
        server.createContext("/", exchange -> handle(exchange, corpus, page, defaults, profile, inputs, address));
        server.start();
        System.out.println("Behavior demo: http://" + address + "/");
    }

    private static void handle(HttpExchange exchange, Path corpus, byte[] page,
            Map<String, String> defaults, DemoProfile profile, Map<String, Object> inputs, String address)
            throws IOException {
        try {
            if (!address.equals(exchange.getRequestHeaders().getFirst("Host"))) {
                respond(exchange, 403, Map.of("error", "Open the demo using http://" + address + "/"));
                return;
            }
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();
            if ("/".equals(path) && "GET".equals(method)) {
                send(exchange, 200, "text/html; charset=utf-8", page);
            } else if ("/visualization.js".equals(path) && "GET".equals(method)) {
                send(exchange, 200, "text/javascript; charset=utf-8",
                        Files.readAllBytes(Path.of("../viewer/visualization.js")));
            } else if ("/api/examples".equals(path) && "GET".equals(method)) {
                respond(exchange, 200, profile == null ? defaults : Map.of());
            } else if ("/api/trajectories".equals(path) && "GET".equals(method)) {
                respond(exchange, 200, inputs);
            } else if ("/api/files".equals(path) && "GET".equals(method)) {
                Map<String, String> files = new LinkedHashMap<>();
                if (profile == null) {
                    addFiles(files, FILES, FILE_NAME);
                    for (String name : EXAMPLE_MAPPINGS) files.put(name, Files.readString(mappingFile(name)));
                    addFiles(files, FILES, MAPPING_NAME);
                    addFiles(files, CHART_EXAMPLES, CHART_NAME);
                    addFiles(files, VISUALIZATIONS, CHART_NAME);
                } else {
                    addListed(files, FILES, profile.rules(), FILE_NAME);
                    addListed(files, FILES, profile.mappings(), MAPPING_NAME);
                    addListed(files, VISUALIZATIONS, profile.visualizations(), CHART_NAME);
                }
                respond(exchange, 200, files);
            } else if ("/api/models".equals(path) && "GET".equals(method)) {
                List<String> models = profile == null
                        ? savedNames(MODELS, MODEL_NAME)
                        : listedNames(MODELS, profile.models(), MODEL_NAME);
                List<String> exports = profile == null
                        ? savedNames(VISUALIZATIONS, EXPORT_NAME)
                        : listedNames(VISUALIZATIONS, profile.exports(), EXPORT_NAME);
                List<String> rules = profile == null
                        ? savedNames(FILES, FILE_NAME)
                        : listedNames(FILES, profile.rules(), FILE_NAME);
                List<String> visualizations = profile == null
                        ? savedNames(VISUALIZATIONS, CHART_NAME)
                        : listedNames(VISUALIZATIONS, profile.visualizations(), CHART_NAME);
                List<String> mappings = profile == null
                        ? savedNames(FILES, MAPPING_NAME)
                        : listedNames(FILES, profile.mappings(), MAPPING_NAME);
                List<String> deletableModels = new ArrayList<>();
                for (String name : models) {
                    if (!Files.isSameFile(corpus, MODELS.resolve(name))) deletableModels.add(name);
                }
                Map<String, Object> artifacts = new LinkedHashMap<>();
                artifacts.put("corpus", corpus.getFileName().toString());
                artifacts.put("models", models);
                artifacts.put("modelParents", savedModelParents(models));
                artifacts.put("deletableModels", deletableModels);
                artifacts.put("exports", exports);
                artifacts.put("savedRules", rules);
                artifacts.put("savedVisualizations", visualizations);
                artifacts.put("savedMappings", mappings);
                artifacts.put("exampleMappings", profile == null ? EXAMPLE_MAPPINGS : Set.of());
                artifacts.put("exampleVisualizations",
                        profile == null ? savedNames(CHART_EXAMPLES, CHART_NAME) : List.of());
                if (profile != null) {
                    artifacts.put("demo", true);
                    artifacts.put("startFile", profile.startFile());
                }
                respond(exchange, 200, artifacts);
            } else if ("/api/model".equals(path) && "GET".equals(method)) {
                try {
                    String name = queryParameter(exchange, "name");
                    Path model = name == null ? corpus : savedModel(name);
                    EObject input = name == null ? BehaviorRunner.loadUnified(model) : BehaviorRunner.loadBehavioral(model);
                    Map<String, Object> response = new LinkedHashMap<>(
                            present(input, queryParameter(exchange, "trajectory")));
                    if (name != null) {
                        response.put("filename", model.getFileName().toString());
                        response.put("declaredFields", declaredFields(model));
                    }
                    respond(exchange, 200, response);
                } catch (Exception failure) {
                    respond(exchange, 400, Map.of("error", errorMessage(failure)));
                }
            } else if (Set.of("/api/transform", "/api/files", "/api/visualize", "/api/delete").contains(path)
                    && "POST".equals(method)) {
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
                boolean sourceSaved = false;
                try {
                    JsonObject request = JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
                    if ("/api/delete".equals(path)) {
                        respond(exchange, 200, deleteFile(corpus, defaults, request));
                        return;
                    }
                    SourceFile source = readSource(request);
                    if ("/api/visualize".equals(path)) {
                        respond(exchange, 200, visualize(corpus, source, request));
                        return;
                    }
                    if ("/api/transform".equals(path) && !FILE_NAME.matcher(source.name()).matches()) {
                        throw new IllegalArgumentException("Open a .behavior file to run a transformation.");
                    }
                    if (MAPPING_NAME.matcher(source.name()).matches()) LookupTable.read(source.name(), source.text());
                    String savedPath = saveFile(source);
                    sourceSaved = true;
                    if ("/api/files".equals(path)) {
                        respond(exchange, 200, Map.of("path", savedPath));
                        return;
                    }
                    respond(exchange, 200, transform(corpus, source.name()));
                } catch (Exception failure) {
                    respond(exchange, 400, Map.of("error", errorMessage(failure), "sourceSaved", sourceSaved));
                }
            } else {
                respond(exchange, 404, Map.of("error", "Page not found."));
            }
        } finally {
            exchange.close();
        }
    }

    private record SourceFile(String name, String text) {}

    private static String queryParameter(HttpExchange exchange, String name) {
        String query = exchange.getRequestURI().getRawQuery();
        if (query == null) return null;
        for (String entry : query.split("&")) {
            if (entry.startsWith(name + "=")) {
                return URLDecoder.decode(entry.substring(name.length() + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static SourceFile readSource(JsonObject file) {
        var name = file.get("name");
        var text = file.get("text");
        if (name == null || !name.isJsonPrimitive() || !name.getAsJsonPrimitive().isString()
                || !(FILE_NAME.matcher(name.getAsString()).matches() || CHART_NAME.matcher(name.getAsString()).matches()
                        || MAPPING_NAME.matcher(name.getAsString()).matches())
                || text == null || !text.isJsonPrimitive() || !text.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Expected a .behavior, .viz, .yaml, or .yml file name and its source text.");
        }
        return new SourceFile(name.getAsString(), text.getAsString());
    }

    private static Path mappingFile(String name) {
        if (!MAPPING_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Use a mapping filename ending in .yaml or .yml without a directory path.");
        }
        Path saved = FILES.resolve(name);
        if (Files.isDirectory(FILES.getParent(), LinkOption.NOFOLLOW_LINKS)
                && Files.isDirectory(FILES, LinkOption.NOFOLLOW_LINKS)
                && Files.isRegularFile(saved, LinkOption.NOFOLLOW_LINKS)) return saved;
        if (EXAMPLE_MAPPINGS.contains(name)) return EXAMPLES.resolve(name);
        throw new IllegalArgumentException("Mapping " + name + " was not found. Save it in the workbench first.");
    }

    private record DemoProfile(Set<String> rules, Set<String> mappings, Set<String> visualizations,
            Set<String> models, Set<String> exports, String startFile) {}

    private static DemoProfile demoProfile() throws IOException {
        if (!Files.isRegularFile(DEMO_PROFILE, LinkOption.NOFOLLOW_LINKS)) return null;
        Set<String> rules = new LinkedHashSet<>();
        Set<String> mappings = new LinkedHashSet<>();
        Set<String> visualizations = new LinkedHashSet<>();
        Set<String> models = new LinkedHashSet<>();
        Set<String> exports = new LinkedHashSet<>();
        String start = null;
        for (String raw : Files.readAllLines(DEMO_PROFILE)) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.startsWith("open:")) {
                start = Path.of(line.substring("open:".length()).strip()).getFileName().toString();
                continue;
            }
            Path entry = Path.of(line);
            if (entry.isAbsolute() || entry.getNameCount() != 2) {
                throw new IllegalArgumentException("Demo profile paths must be workbench/<folder>/<file>: " + line);
            }
            String folder = entry.getName(0).toString();
            String name = entry.getFileName().toString();
            switch (folder) {
                case "files" -> {
                    if (FILE_NAME.matcher(name).matches()) rules.add(name);
                    else if (MAPPING_NAME.matcher(name).matches()) mappings.add(name);
                    else throw new IllegalArgumentException("Unsupported demo rule or mapping: " + line);
                }
                case "models" -> {
                    if (!MODEL_NAME.matcher(name).matches()) throw new IllegalArgumentException("Invalid demo model: " + line);
                    models.add(name);
                }
                case "visualizations" -> {
                    if (CHART_NAME.matcher(name).matches()) visualizations.add(name);
                    else if (EXPORT_NAME.matcher(name).matches()) exports.add(name);
                    else throw new IllegalArgumentException("Invalid demo visualization: " + line);
                }
                default -> throw new IllegalArgumentException("Unknown demo folder: " + line);
            }
        }
        if (start == null && !rules.isEmpty()) start = rules.iterator().next();
        if (start == null || !rules.contains(start)) {
            throw new IllegalArgumentException("Demo profile must open a listed .behavior file.");
        }
        return new DemoProfile(rules, mappings, visualizations, models, exports, start);
    }

    private static void addListed(Map<String, String> saved, Path directory, Set<String> names, Pattern pattern)
            throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) return;
        for (String name : names) {
            if (!pattern.matcher(name).matches()) continue;
            Path file = directory.resolve(name);
            if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) saved.put(name, Files.readString(file));
        }
    }

    private static List<String> listedNames(Path directory, Set<String> names, Pattern pattern) throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) return List.of();
        return names.stream()
                .filter(name -> pattern.matcher(name).matches())
                .filter(name -> Files.isRegularFile(directory.resolve(name), LinkOption.NOFOLLOW_LINKS))
                .sorted().toList();
    }

    private static void addFiles(Map<String, String> saved, Path directory, Pattern pattern) throws IOException {
        if (!Files.isDirectory(directory.getParent(), LinkOption.NOFOLLOW_LINKS)
                || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) return;
        try (var files = Files.list(directory)) {
            for (Path file : files.sorted().toList()) {
                String name = file.getFileName().toString();
                if (pattern.matcher(name).matches() && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    saved.put(name, Files.readString(file));
                }
            }
        }
    }

    private static List<String> savedNames(Path directory, Pattern pattern) throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) return List.of();
        try (var files = Files.list(directory)) {
            return files.filter(file -> Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
                    .map(file -> file.getFileName().toString())
                    .filter(name -> pattern.matcher(name).matches())
                    .sorted().toList();
        }
    }

    /** Immediate model parent per saved model, read from the XMI's first origin reference. */
    private static Map<String, String> savedModelParents(List<String> models) {
        Map<String, String> parents = new LinkedHashMap<>();
        for (String name : models) {
            try {
                Matcher origin = MODEL_ORIGIN.matcher(Files.readString(MODELS.resolve(name)));
                if (origin.find()) parents.put(name, origin.group(1));
            } catch (IOException ignored) {
                // A model that cannot be read is already unreachable from the preview.
            }
        }
        return parents;
    }

    private static Map<String, Object> deleteFile(Path corpus, Map<String, String> defaults, JsonObject request)
            throws IOException {
        String name = option(request, "name");
        String kind = option(request, "kind");
        if (name == null || kind == null) throw new IllegalArgumentException("Choose a workbench file to delete.");
        Path directory;
        Pattern pattern;
        switch (kind) {
            case "rule" -> { directory = FILES; pattern = FILE_NAME; }
            case "mapping" -> { directory = FILES; pattern = MAPPING_NAME; }
            case "visualization" -> { directory = VISUALIZATIONS; pattern = CHART_NAME; }
            case "model" -> { directory = MODELS; pattern = MODEL_NAME; }
            case "export" -> { directory = VISUALIZATIONS; pattern = EXPORT_NAME; }
            default -> throw new IllegalArgumentException("Choose a rule, mapping, visualization, or saved output.");
        }
        if (!pattern.matcher(name).matches()) throw new IllegalArgumentException("Invalid workbench filename.");
        Path file = directory.resolve(name);
        if (!Files.isDirectory(directory.getParent(), LinkOption.NOFOLLOW_LINKS)
                || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("This file is no longer saved in the workbench.");
        }
        if (Files.isSameFile(corpus, file)) throw new IllegalArgumentException("The active corpus is in use.");

        String example = null;
        if (kind.equals("rule") && (name.equals("classify.behavior") || name.equals("repair.behavior"))) {
            example = defaults.get(name.substring(0, name.lastIndexOf('.')));
        } else if (kind.equals("mapping") && EXAMPLE_MAPPINGS.contains(name)) {
            example = Files.readString(EXAMPLES.resolve(name));
        } else if (kind.equals("visualization")) {
            Path bundled = CHART_EXAMPLES.resolve(name);
            if (Files.isRegularFile(bundled, LinkOption.NOFOLLOW_LINKS)) example = Files.readString(bundled);
        }
        Files.delete(file);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("path", WORKBENCH.resolve(directory.getFileName()).resolve(name).toString());
        if (example != null) result.put("example", example);
        return result;
    }

    private static String saveFile(SourceFile source) throws IOException {
        String folder = CHART_NAME.matcher(source.name()).matches() ? "visualizations" : "files";
        Path directory = folder.equals("files") ? FILES : VISUALIZATIONS;
        Files.createDirectories(directory);
        if (!Files.isDirectory(directory.getParent(), LinkOption.NOFOLLOW_LINKS)
                || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("The workbench folder must be a local directory.");
        }
        Path pending = Files.createTempFile(directory, ".pending-", ".tmp");
        try {
            Files.writeString(pending, source.text());
            Files.move(pending, directory.resolve(source.name()), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
        }
        return WORKBENCH.resolve(folder).resolve(source.name()).toString();
    }

    private static Path savedModel(String name) {
        String filename = name == null || name.toLowerCase(Locale.ROOT).endsWith(".xmi") ? name : name + ".xmi";
        if (filename == null || !MODEL_NAME.matcher(filename).matches()) {
            throw new IllegalArgumentException("Name a saved model, for example: from behavioral \"classify\".");
        }
        Path model = MODELS.resolve(filename);
        if (!Files.isRegularFile(model, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("Saved model " + filename + " does not exist.");
        }
        return model;
    }

    private static Map<String, Set<String>> declaredFields(Path model) {
        String filename = model.getFileName().toString();
        String stem = filename.substring(0, filename.lastIndexOf('.'));
        String unnumbered = stem.replaceFirst("-[0-9]+$", "");
        for (String candidate : new LinkedHashSet<>(List.of(stem, unnumbered))) {
            for (Path directory : List.of(FILES, EXAMPLES)) {
                if (!Files.isDirectory(directory)) continue;
                try (var files = Files.list(directory)) {
                    var candidates = files.filter(file -> FILE_NAME.matcher(file.getFileName().toString()).matches()
                            && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
                    for (Path file : candidates) {
                        String name = file.getFileName().toString();
                        if (!name.substring(0, name.lastIndexOf('.')).equalsIgnoreCase(candidate)) continue;
                        Transformation rules = BehaviorRunner.readSpecification(file);
                        return BehaviorRunner.declaredFields(rules, BehaviorDemo::mappingFile);
                    }
                } catch (Exception ignored) {
                    // Observed XMI fields still work if the corresponding rule file is unavailable.
                }
            }
        }
        return Map.of();
    }

    private static Map<String, Object> transform(Path corpus, String name) throws Exception {
        Transformation rules = BehaviorRunner.readSpecification(FILES.resolve(name));
        Path input = rules.getSource() == Source.UNIFIED ? corpus : savedModel(rules.getInputFile());
        String filename = name.substring(0, name.lastIndexOf('.')).toLowerCase(Locale.ROOT) + ".xmi";
        EObject result = BehaviorRunner.transform(rules, input, MODELS.resolve(filename), BehaviorDemo::mappingFile);
        return Map.of("filename", filename, "path", WORKBENCH.resolve("models").resolve(filename).toString(),
                "trajectoryCount", children(result, "trajectories").size());
    }

    private static Map<String, Object> visualize(Path corpus, SourceFile source, JsonObject request) throws Exception {
        if (!CHART_NAME.matcher(source.name()).matches()) {
            throw new IllegalArgumentException("Save the visualization as a .viz file.");
        }
        Path specification = VISUALIZATIONS.resolve(source.name());
        if (!(BehaviorRunner.readDeclaration(specification, source.text()) instanceof Visualization declaration)) {
            throw new IllegalArgumentException("Expected a visualize declaration.");
        }
        boolean isUnified = declaration.getSource() == Source.UNIFIED;
        if (isUnified && declaration.getInputFile() != null) {
            throw new IllegalArgumentException("A unified source does not take a model name.");
        }
        Path input = (isUnified ? corpus : savedModel(declaration.getInputFile())).toRealPath();
        EObject model = isUnified ? BehaviorRunner.loadUnified(input) : BehaviorRunner.loadBehavioral(input);
        Set<String> kinds = isUnified ? Set.of() : declaredFields(input).keySet();
        String bins = option(request, "bins");
        String width = option(request, "width");
        Options options = new Options(option(request, "scope"), option(request, "trajectory"),
                option(request, "aggregation"), bins == null ? null : Integer.valueOf(bins),
                width == null ? null : Double.valueOf(width));
        var compiled = VisualizationRunner.compileLoaded(declaration, specification, input, model, options,
                timelineTrajectories(request), kinds,
                BehaviorDemo::savedModel, path -> declaredFields(path).keySet());
        String filename = source.name().substring(0, source.name().length() - 4) + ".vir.json";
        Path artifact = VISUALIZATIONS.resolve(filename);
        if (request.has("export") && request.get("export").getAsBoolean()) {
            VisualizationSerializer.write(compiled, artifact);
        }
        return Map.of("document", VisualizationSerializer.document(compiled, artifact), "filename", filename,
                "path", WORKBENCH.resolve("visualizations").resolve(filename).toString());
    }

    private static String option(JsonObject request, String name) {
        return request.has(name) && !request.get(name).isJsonNull() ? request.get(name).getAsString() : null;
    }

    private static List<String> timelineTrajectories(JsonObject request) {
        if (!request.has("trajectories")) return List.of();
        var selection = request.get("trajectories");
        if (!selection.isJsonArray() || selection.getAsJsonArray().isEmpty()) {
            throw new IllegalArgumentException("Select at least one agent trajectory.");
        }
        List<String> ids = new ArrayList<>();
        for (var entry : selection.getAsJsonArray()) {
            if (!entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isString() || entry.getAsString().isBlank()) {
                throw new IllegalArgumentException("Each selected trajectory must have a run ID.");
            }
            ids.add(entry.getAsString());
        }
        return ids;
    }

    private static Map<String, Object> present(EObject corpus, String runId) {
        for (EObject trajectory : children(corpus, "trajectories")) {
            if (runId == null || runId.equals(unifiedRunId(trajectory))) {
                return new Presentation().result(trajectory);
            }
        }
        return Map.of("models", List.of(), "steps", Map.of());
    }

    private static String unifiedRunId(EObject trajectory) {
        for (EObject step = trajectory; step != null && !step.eIsProxy(); step = (EObject) property(step, "origin")) {
            if ("Trajectory".equals(step.eClass().getName())) return display(property(step, "runId"));
        }
        return "";
    }

    private static String errorMessage(Exception failure) {
        return failure.getMessage() == null ? "The workbench request failed." : failure.getMessage();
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
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("models", models);
            result.put("steps", steps);
            EObject origin = (EObject) property(trajectory, "origin");
            if (origin != null && origin.eResource() != null) {
                result.put("parent", origin.eResource().getURI().lastSegment());
            }
            return result;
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
                    "rule", display(property(object, "rule")), "fields", fields, "origins", origins, "raw", raw,
                    "fragment", object.eResource().getURIFragment(object)));
            return id;
        }
    }

    private static JsonObject describe(EObject trajectory) {
        EObject task = (EObject) property(trajectory, "task");
        EObject agent = (EObject) property(trajectory, "agent");
        EObject outcome = (EObject) property(trajectory, "outcome");
        List<EObject> steps = children(trajectory, "steps");
        JsonObject run = new JsonObject();
        run.addProperty("task", display(property(task, "instanceId")));
        run.addProperty("runId", display(property(trajectory, "runId")));
        run.addProperty("agent", display(property(agent, "family")));
        run.addProperty("model", display(property(agent, "modelName")));
        run.addProperty("steps", steps.size());
        run.addProperty("actions", steps.stream()
                .filter(step -> "Action".equals(step.eClass().getName())).count());
        if (property(outcome, "resolved") instanceof Boolean resolved) {
            run.addProperty("resolved", resolved);
        }
        return run;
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
