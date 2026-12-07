package mde.trajectory.behavior;

import static mde.trajectory.behavior.BehaviorRunner.elements;
import static mde.trajectory.behavior.BehaviorRunner.get;
import static mde.trajectory.behavior.BehaviorRunner.kind;
import static mde.trajectory.behavior.VisualizationCompiler.field;
import static mde.trajectory.behavior.VisualizationCompiler.text;
import static mde.trajectory.behavior.VisualizationCompiler.unified;
import static mde.trajectory.behavior.VisualizationCompiler.validateSelector;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import mde.trajectory.behavior.VisualizationCompiler.Evidence;
import mde.trajectory.behavior.VisualizationCompiler.Options;
import mde.trajectory.behavior.behavior.Operator;
import mde.trajectory.behavior.behavior.Visualization;
import org.eclipse.emf.ecore.EObject;

/** Counts ordered transitions within each selected trajectory. */
final class TransitionCompiler {
    record Node(String id, String label, int count, List<Evidence> evidence) {}
    record Occurrence(Evidence from, Evidence to) {}
    record Edge(String id, String from, String to, int count, int outgoing, double probability,
            List<Occurrence> occurrences) {}
    record Graph(String title, String key, String scope, String trajectory, int trajectories, int tasks,
            int missing, List<Node> nodes, List<Edge> edges, Set<Path> dependencies) {}
    private record Run(EObject input, EObject unified, String id, String task, String family) {}
    private record Visit(String key, Evidence evidence) {}
    private record Direction(String from, String to) {}

    private TransitionCompiler() {}

    static Graph compile(Visualization spec, EObject corpus, Options options, Set<String> declared) throws IOException {
        if (!spec.getAxes().isEmpty() || spec.getUnit() != null || spec.getColor() != null
                || spec.getLabel() != null || !spec.getOverlays().isEmpty()
                || options != null && (options.aggregation() != null || options.bins() != null || options.width() != null)) {
            throw new IllegalArgumentException("Transitions take a by field, an optional where filter, and a scope.");
        }
        var key = spec.getGraphKey();
        if (key == null) throw new IllegalArgumentException("Choose a node field, for example transitions * by kind.");
        String scope = options == null || options.scope() == null ? "all" : options.scope();
        String id = options == null ? null : options.trajectory();
        validateSelector(spec.isAll(), spec.getSelector(), corpus, declared);

        Set<Path> dependencies = new LinkedHashSet<>();
        List<Run> runs = new ArrayList<>();
        for (EObject trajectory : elements(corpus, "trajectories")) {
            EObject unified = unified(trajectory);
            EObject task = (EObject) get(unified, "task");
            EObject agent = (EObject) get(unified, "agent");
            runs.add(new Run(trajectory, unified, text(get(unified, "runId")),
                    task == null ? null : text(get(task, "instanceId")),
                    agent == null ? null : text(get(agent, "family"))));
            for (EObject origin = (EObject) get(trajectory, "origin"); origin != null;
                    origin = (EObject) get(origin, "origin")) {
                dependencies.add(Path.of(origin.eResource().getURI().toFileString()).toRealPath());
            }
        }
        List<Run> eligible = eligible(runs, scope, id);
        Map<String, List<Evidence>> visits = new LinkedHashMap<>();
        Map<Direction, List<Occurrence>> transitions = new LinkedHashMap<>();
        Map<String, Integer> outgoing = new LinkedHashMap<>();
        var filter = spec.getFilter();
        Pattern pattern = filter != null && filter.getOperator() == Operator.MATCHES
                ? Pattern.compile(filter.getValue()) : null;
        int missing = 0;
        for (Run run : eligible) {
            Visit previous = null;
            for (EObject step : elements(run.input(), "steps")) {
                if (!spec.isAll() && !spec.getSelector().equals(kind(step))) continue;
                if (filter != null) {
                    String value = text(field(run.unified(), step, filter.getPath()));
                    if (value == null || !(pattern == null ? value.equals(filter.getValue()) : pattern.matcher(value).matches())) {
                        previous = null;
                        continue;
                    }
                }
                Object value = field(run.unified(), step, key);
                if (value instanceof List<?>) {
                    throw new IllegalArgumentException("Choose a single-valued field after by.");
                }
                String label = text(value);
                if (label == null || label.isBlank()) {
                    missing++;
                    previous = null;
                    continue;
                }
                Visit current = new Visit(label, new Evidence(run.id(), step.eResource().getURIFragment(step)));
                visits.computeIfAbsent(label, ignored -> new ArrayList<>()).add(current.evidence());
                if (previous != null) {
                    Direction direction = new Direction(previous.key(), current.key());
                    transitions.computeIfAbsent(direction, ignored -> new ArrayList<>())
                            .add(new Occurrence(previous.evidence(), current.evidence()));
                    outgoing.merge(direction.from(), 1, Integer::sum);
                }
                previous = current;
            }
        }
        String prefix = spec.getName();
        List<Node> nodes = visits.entrySet().stream().map(entry -> new Node(
                nodeId(prefix, entry.getKey()), entry.getKey(), entry.getValue().size(), entry.getValue())).toList();
        List<Edge> edges = new ArrayList<>();
        for (var entry : transitions.entrySet()) {
            Direction direction = entry.getKey();
            int count = entry.getValue().size();
            int total = outgoing.get(direction.from());
            edges.add(new Edge(prefix + ":edge:" + encode(direction.from()) + ":" + encode(direction.to()),
                    nodeId(prefix, direction.from()), nodeId(prefix, direction.to()), count, total,
                    (double) count / total, entry.getValue()));
        }
        int tasks = (int) eligible.stream().map(Run::task).filter(Objects::nonNull).distinct().count();
        return new Graph(prefix, String.join(".", key.getParts()), scope, scope.equals("trajectory") ? id : null,
                eligible.size(), tasks, missing, nodes, edges, dependencies);
    }

    private static List<Run> eligible(List<Run> runs, String scope, String id) {
        return switch (scope) {
            case "all" -> runs;
            case "trajectory" -> {
                List<Run> selected = runs.stream().filter(run -> Objects.equals(run.id(), id)).toList();
                if (selected.isEmpty()) throw new IllegalArgumentException("Unknown trajectory: " + id);
                yield selected;
            }
            case "shared" -> {
                Set<String> families = new LinkedHashSet<>();
                Map<String, Set<String>> taskFamilies = new LinkedHashMap<>();
                for (Run run : runs) {
                    if (run.family() == null) continue;
                    families.add(run.family());
                    if (run.task() != null) taskFamilies.computeIfAbsent(run.task(), ignored -> new LinkedHashSet<>())
                            .add(run.family());
                }
                if (families.size() < 2) yield List.of();
                yield runs.stream().filter(run -> run.family() != null && run.task() != null
                        && taskFamilies.get(run.task()).equals(families)).toList();
            }
            default -> throw new IllegalArgumentException("Unknown graph scope: " + scope);
        };
    }

    private static String nodeId(String prefix, String key) {
        return prefix + ":node:" + encode(key);
    }

    private static String encode(String key) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(key.getBytes(StandardCharsets.UTF_8));
    }
}
