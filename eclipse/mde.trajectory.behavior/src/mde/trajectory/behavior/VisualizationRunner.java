package mde.trajectory.behavior;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import mde.trajectory.behavior.SequenceCompiler.OverlayInput;
import mde.trajectory.behavior.SequenceCompiler.Sequence;
import mde.trajectory.behavior.TransitionCompiler.Graph;
import mde.trajectory.behavior.VisualizationCompiler.Chart;
import mde.trajectory.behavior.VisualizationCompiler.Options;
import mde.trajectory.behavior.behavior.Source;
import mde.trajectory.behavior.behavior.ChartKind;
import mde.trajectory.behavior.behavior.Transformation;
import mde.trajectory.behavior.behavior.Visualization;
import org.eclipse.emf.ecore.EObject;

/** Compiles a visualization declaration against a read-only input model. */
public final class VisualizationRunner {
    public record ModelSource(Path path, String role, String root, String fingerprint) {}
    public record Compiled(Path specification, Path input, Visualization declaration, Chart chart,
            Sequence sequence, Graph graph, List<ModelSource> sources) {}

    private VisualizationRunner() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            throw new IllegalArgumentException("Usage: VisualizationRunner <spec.viz> <input.xmi> "
                    + "<output.vir.json> [scope=... trajectory=... aggregation=... bins=... width=...] "
                    + "(working directory: eclipse/)");
        }
        Options options = options(args);
        Compiled compiled = compile(Path.of(args[0]), Path.of(args[1]), options);
        VisualizationSerializer.write(compiled, Path.of(args[2]));
        String result = switch (compiled.declaration().getChart()) {
            case TRANSITIONS -> compiled.graph().edges().size() + " transitions";
            case SEQUENCE -> compiled.sequence().nodes().size() + " steps";
            default -> compiled.chart().rows().size() + " rows";
        };
        System.out.println("Wrote " + args[2] + " (" + result + ")");
    }

    public static Compiled compile(Path specFile, Path inputFile, Options options) throws Exception {
        Path input = inputFile.toRealPath();
        EObject root = BehaviorRunner.readDeclaration(specFile);
        if (!(root instanceof Visualization declaration)) {
            throw new IllegalArgumentException("Expected a visualization declaration.");
        }
        if (declaration.getSource() == Source.UNIFIED && declaration.getInputFile() != null) {
            throw new IllegalArgumentException("A unified source does not take a behavior file name.");
        }
        EObject corpus = declaration.getSource() == Source.UNIFIED
                ? BehaviorRunner.loadUnified(input)
                : BehaviorRunner.loadBehavioral(input);
        Set<String> declared = declaration.getSource() == Source.BEHAVIORAL
                ? producerKinds(inputFile, text(BehaviorRunner.get(corpus, "transformation")),
                        specFile.toAbsolutePath().normalize().getParent())
                : Set.of();
        Path specDirectory = specFile.toAbsolutePath().normalize().getParent();
        return compileLoaded(declaration, specFile, input, corpus, options, declared,
                name -> cliOverlay(input, name),
                (path, model) -> producerKinds(path, text(BehaviorRunner.get(model, "transformation")), specDirectory));
    }

    @FunctionalInterface
    interface ProducerKinds {
        Set<String> find(Path path, EObject corpus);
    }

    static Compiled compileLoaded(Visualization declaration, Path specFile, Path inputFile, EObject corpus,
            Options options, Set<String> declared, Function<String, Path> resolveOverlay,
            ProducerKinds producer) throws IOException {
        Path input = inputFile.toRealPath();
        Map<Path, ModelSource> sources = new LinkedHashMap<>();
        sources.put(input, source(input, "input", corpus.eClass().getName()));
        if (declaration.getChart() == ChartKind.TRANSITIONS) {
            Graph graph = TransitionCompiler.compile(declaration, corpus, options, declared);
            addDependencies(sources, corpus, graph.dependencies());
            return new Compiled(specFile, input, declaration, null, null, graph, List.copyOf(sources.values()));
        }
        if (declaration.getChart() != ChartKind.SEQUENCE) {
            Chart chart = VisualizationCompiler.compile(declaration, corpus, options, declared);
            return new Compiled(specFile, input, declaration, chart, null, null, List.copyOf(sources.values()));
        }
        List<OverlayInput> overlays = new ArrayList<>();
        for (var spec : declaration.getOverlays()) {
            Path path = resolveOverlay.apply(spec.getInputFile()).toRealPath();
            if (path.equals(input)) throw new IllegalArgumentException("An overlay must use a derived model.");
            EObject model = BehaviorRunner.loadBehavioral(path, corpus.eResource().getResourceSet());
            if (!sources.containsKey(path)) sources.put(path, source(path, "overlay", "BehaviorCorpus"));
            overlays.add(new OverlayInput(spec, path, model, producer.find(path, model)));
        }
        Sequence sequence = SequenceCompiler.compile(declaration, corpus, options, declared, overlays);
        addDependencies(sources, corpus, sequence.dependencies());
        return new Compiled(specFile, input, declaration, null, sequence, null, List.copyOf(sources.values()));
    }

    private static void addDependencies(Map<Path, ModelSource> sources, EObject corpus, Set<Path> dependencies)
            throws IOException {
        for (Path path : dependencies) {
            if (sources.containsKey(path)) continue;
            var resource = corpus.eResource().getResourceSet().getResource(
                    org.eclipse.emf.common.util.URI.createFileURI(path.toString()), true);
            sources.put(path, source(path, "dependency", resource.getContents().get(0).eClass().getName()));
        }
    }

    private static ModelSource source(Path path, String role, String root) throws IOException {
        return new ModelSource(path, role, root, fingerprint(path));
    }

    private static Path cliOverlay(Path input, String name) {
        if (!name.matches("[a-zA-Z0-9_-][a-zA-Z0-9_.-]{0,79}")) {
            throw new IllegalArgumentException("Name a saved behavioral overlay model.");
        }
        String filename = name.toLowerCase(java.util.Locale.ROOT).endsWith(".xmi") ? name : name + ".xmi";
        for (Path directory : List.of(input.getParent(), input.getParent().resolve("models"))) {
            Path overlay = directory.resolve(filename);
            if (Files.isRegularFile(overlay)) return overlay;
        }
        throw new IllegalArgumentException("Saved overlay " + filename + " does not exist beside the timeline input.");
    }

    public static String fingerprint(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (var input = Files.newInputStream(file)) {
                byte[] buffer = new byte[8192];
                for (int read; (read = input.read(buffer)) >= 0; ) digest.update(buffer, 0, read);
            }
            return "sha256:" + HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 is not available.", failure);
        }
    }

    /**
     * Finds the kinds declared by the transformation that produced a behavioral model. A declared
     * kind with no instances remains a valid, empty selection. Best effort: an unreadable producer
     * simply leaves the observed kinds as the only valid selectors.
     */
    private static Set<String> producerKinds(Path model, String transformation, Path specificationDirectory) {
        if (transformation == null || transformation.isBlank()) return Set.of();
        String filename = model.getFileName().toString();
        int dot = filename.lastIndexOf('.');
        String stem = dot < 0 ? filename : filename.substring(0, dot);
        String unnumbered = stem.replaceFirst("-[0-9]+$", "");
        for (Path directory : directories(specificationDirectory)) {
            if (!Files.isDirectory(directory)) continue;
            List<Path> candidates;
            try (var files = Files.list(directory)) {
                candidates = files.filter(Files::isRegularFile).sorted().toList();
            } catch (IOException ignored) {
                continue;
            }
            for (Path file : candidates) {
                String name = file.getFileName().toString();
                if (!(name.endsWith(".behavior") || name.endsWith(".behaviour"))) continue;
                String candidate = name.substring(0, name.lastIndexOf('.'));
                if (!candidate.equalsIgnoreCase(stem) && !candidate.equalsIgnoreCase(unnumbered)) continue;
                try {
                    Transformation rules = BehaviorRunner.readSpecification(file);
                    if (!transformation.equals(rules.getName())) continue;
                    for (Path mappingDirectory : directories(directory)) {
                        try {
                            return new LinkedHashSet<>(
                                    BehaviorRunner.declaredFields(rules, mappingDirectory, null).keySet());
                        } catch (Exception ignored) {
                            // Try the next directory for imported mapping files.
                        }
                    }
                } catch (Exception ignored) {
                    // The producer is unavailable; the compiler falls back to observed kinds.
                }
            }
        }
        return Set.of();
    }

    private static List<Path> directories(Path preferred) {
        List<Path> directories = new ArrayList<>();
        if (preferred != null) directories.add(preferred);
        for (String name : List.of("../examples/behavior", "examples/behavior",
                "../workbench/files", "workbench/files")) {
            Path directory = Path.of(name).toAbsolutePath().normalize();
            if (!directories.contains(directory)) directories.add(directory);
        }
        return directories;
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    private static Options options(String[] args) {
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 3; i < args.length; i++) {
            String argument = args[i];
            int equals = argument.indexOf('=');
            if (equals < 1) {
                throw new IllegalArgumentException("Use key=value options after the output path: " + argument);
            }
            String key = argument.substring(0, equals);
            if (!Set.of("scope", "trajectory", "aggregation", "bins", "width").contains(key)) {
                throw new IllegalArgumentException("Unknown visualization option: " + key);
            }
            values.put(key, argument.substring(equals + 1));
        }
        return new Options(values.get("scope"), values.get("trajectory"), values.get("aggregation"),
                integer(values.get("bins")), number(values.get("width")));
    }

    private static Integer integer(String value) {
        return value == null || value.isBlank() ? null : Integer.valueOf(value);
    }

    private static Double number(String value) {
        return value == null || value.isBlank() ? null : Double.valueOf(value);
    }
}
