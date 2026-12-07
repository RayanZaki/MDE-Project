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
import mde.trajectory.behavior.VisualizationCompiler.Chart;
import mde.trajectory.behavior.VisualizationCompiler.Options;
import mde.trajectory.behavior.behavior.Source;
import mde.trajectory.behavior.behavior.Transformation;
import mde.trajectory.behavior.behavior.Visualization;
import org.eclipse.emf.ecore.EObject;

/** Compiles a visualization declaration against a read-only input model. */
public final class VisualizationRunner {
    public record Compiled(Path specification, Path input, Visualization declaration, Chart chart,
            String fingerprint, String root) {}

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
        System.out.println("Wrote " + args[2] + " (" + compiled.chart().rows().size() + " rows)");
    }

    public static Compiled compile(Path specFile, Path inputFile, Options options) throws Exception {
        EObject root = BehaviorRunner.readDeclaration(specFile);
        if (!(root instanceof Visualization declaration)) {
            throw new IllegalArgumentException("Expected a visualization declaration.");
        }
        if (declaration.getSource() == Source.UNIFIED && declaration.getInputFile() != null) {
            throw new IllegalArgumentException("A unified source does not take a behavior file name.");
        }
        EObject corpus = declaration.getSource() == Source.UNIFIED
                ? BehaviorRunner.loadUnified(inputFile)
                : BehaviorRunner.loadBehavioral(inputFile);
        Set<String> declared = declaration.getSource() == Source.BEHAVIORAL
                ? producerKinds(inputFile, text(BehaviorRunner.get(corpus, "transformation")),
                        specFile.toAbsolutePath().normalize().getParent())
                : Set.of();
        return compileLoaded(declaration, specFile, inputFile, corpus, options, declared);
    }

    static Compiled compileLoaded(Visualization declaration, Path specFile, Path inputFile, EObject corpus,
            Options options, Set<String> declared) throws IOException {
        Chart chart = VisualizationCompiler.compile(declaration, corpus, options, declared);
        return new Compiled(specFile, inputFile, declaration, chart, fingerprint(inputFile),
                corpus.eClass().getName());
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
