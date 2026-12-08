package mde.trajectory.behavior;

import static mde.trajectory.behavior.BehaviorRunner.elements;
import static mde.trajectory.behavior.BehaviorRunner.get;
import static mde.trajectory.behavior.BehaviorRunner.kind;
import static mde.trajectory.behavior.VisualizationCompiler.field;
import static mde.trajectory.behavior.VisualizationCompiler.text;
import static mde.trajectory.behavior.VisualizationCompiler.unified;
import static mde.trajectory.behavior.VisualizationCompiler.validateSelector;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import mde.trajectory.behavior.VisualizationCompiler.Evidence;
import mde.trajectory.behavior.VisualizationCompiler.Options;
import mde.trajectory.behavior.behavior.Overlay;
import mde.trajectory.behavior.behavior.Operator;
import mde.trajectory.behavior.behavior.Visualization;
import org.eclipse.emf.ecore.EObject;

/** Projects one ordered trajectory and resolves overlay membership through saved transformations. */
final class SequenceCompiler {
    record OverlayInput(Overlay spec, Path path, EObject corpus, Set<String> kinds) {}
    record Node(String id, int position, String kind, String label, String outcome, Evidence evidence) {}
    record Edge(String from, String to) {}
    record Group(String id, String kind, String label, String outcome, List<String> members,
            List<String> children, Path model, Evidence evidence) {}
    record Sequence(String title, String trajectory, String agent, String task, List<Node> nodes, List<Edge> edges,
            List<Group> groups, Set<Path> dependencies) {}
    private record Candidate(OverlayInput input, String id) {}
    private record Membership(Set<EObject> baseSteps, Set<EObject> descendants) {}

    private SequenceCompiler() {}

    static Sequence compile(Visualization spec, EObject corpus, Options options, Set<String> declared,
            List<OverlayInput> overlays) throws IOException {
        if (!spec.getAxes().isEmpty() || spec.getUnit() != null || spec.getGraphKey() != null || options != null
                && (options.aggregation() != null || options.bins() != null || options.width() != null
                    || options.scope() != null && !"trajectory".equals(options.scope()))) {
            throw new IllegalArgumentException("A sequence displays one trajectory and takes no chart options.");
        }
        validateSelector(spec.isAll(), spec.getSelector(), corpus, declared);
        List<EObject> trajectories = elements(corpus, "trajectories");
        String requested = options == null ? null : options.trajectory();
        EObject base = requested == null ? trajectories.stream().findFirst().orElse(null)
                : trajectories.stream().filter(run -> requested.equals(runId(run))).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Unknown trajectory: " + requested));
        for (OverlayInput overlay : overlays) {
            validateSelector(false, overlay.spec().getSelector(), overlay.corpus(), overlay.kinds());
        }
        if (base == null) return new Sequence(spec.getName(), null, null, null, List.of(), List.of(), List.of(), Set.of());
        EObject trajectory = unified(base);
        String runId = runId(base);
        List<EObject> baseSteps = elements(base, "steps");
        var filter = spec.getFilter();
        Pattern pattern = filter != null && filter.getOperator() == Operator.MATCHES
                ? Pattern.compile(filter.getValue()) : null;
        Map<EObject, Node> visible = new LinkedHashMap<>();
        List<Edge> edges = new ArrayList<>();
        Node previous = null;
        for (int i = 0; i < baseSteps.size(); i++) {
            EObject step = baseSteps.get(i);
            if (!spec.isAll() && !spec.getSelector().equals(kind(step))) continue;
            if (filter != null) {
                String value = text(field(trajectory, step, filter.getPath()));
                if (value == null || !(pattern == null ? value.equals(filter.getValue()) : pattern.matcher(value).matches())) continue;
            }
            String kind = kind(step);
            String label = spec.getLabel() == null ? kind : text(field(trajectory, step, spec.getLabel()));
            String outcome = text(spec.getColor() == null ? BehaviorRunner.read(step, "outcome")
                    : field(trajectory, step, spec.getColor()));
            Node node = new Node(spec.getName() + ":step:" + i, i + 1, kind, label == null ? kind : label,
                    outcome, evidence(runId, step));
            if (previous != null) edges.add(new Edge(previous.id(), node.id()));
            visible.put(step, node);
            previous = node;
        }

        Set<Path> dependencies = new LinkedHashSet<>();
        for (EObject origin = (EObject) get(base, "origin"); origin != null && !origin.eIsProxy();
                origin = (EObject) get(origin, "origin")) {
            dependencies.add(modelPath(origin));
        }
        Map<EObject, Candidate> candidates = new LinkedHashMap<>();
        for (int i = 0; i < overlays.size(); i++) {
            OverlayInput overlay = overlays.get(i);
            for (EObject run : elements(overlay.corpus(), "trajectories")) {
                if (!runId.equals(runId(run))) continue;
                requireDescendant(run, base, overlay.path());
                for (EObject step : elements(run, "steps")) {
                    if (overlay.spec().getSelector().equals(kind(step))) {
                        candidates.putIfAbsent(step, new Candidate(overlay,
                                spec.getName() + ":overlay:" + i + ":" + evidence(runId, step).fragment()));
                    }
                }
            }
        }
        Map<EObject, Membership> resolved = new LinkedHashMap<>();
        Map<EObject, Membership> shown = new LinkedHashMap<>();
        for (EObject step : candidates.keySet()) {
            Membership membership = membership(step, base, candidates.keySet(), resolved, new HashSet<>(), dependencies);
            if (visible.keySet().containsAll(membership.baseSteps())) shown.put(step, membership);
        }

        List<Group> groups = new ArrayList<>();
        for (var entry : shown.entrySet()) {
            EObject step = entry.getKey();
            Candidate candidate = candidates.get(step);
            Overlay overlay = candidate.input().spec();
            Membership membership = entry.getValue();
            List<String> members = visible.entrySet().stream().filter(node -> membership.baseSteps().contains(node.getKey()))
                    .map(node -> node.getValue().id()).toList();
            List<EObject> descendants = membership.descendants().stream().filter(shown::containsKey).toList();
            List<String> children = descendants.stream().filter(child -> descendants.stream()
                    .noneMatch(other -> shown.get(other).descendants().contains(child)))
                    .map(child -> candidates.get(child).id()).toList();
            String label = overlay.getLabel() == null ? kind(step) : text(field(trajectory, step, overlay.getLabel()));
            String outcome = text(overlay.getColor() == null ? BehaviorRunner.read(step, "outcome")
                    : field(trajectory, step, overlay.getColor()));
            groups.add(new Group(candidate.id(), kind(step), label == null ? kind(step) : label, outcome,
                    members, children, candidate.input().path(), evidence(runId, step)));
        }
        EObject agent = (EObject) get(trajectory, "agent");
        EObject task = (EObject) get(trajectory, "task");
        return new Sequence(spec.getName(), runId, agent == null ? null : text(get(agent, "family")),
                task == null ? null : text(get(task, "instanceId")),
                List.copyOf(visible.values()), edges, groups, dependencies);
    }

    private static Membership membership(EObject step, EObject base, Set<EObject> candidates,
            Map<EObject, Membership> resolved, Set<EObject> visiting, Set<Path> dependencies) throws IOException {
        if (step.eContainer() == base) return new Membership(Set.of(step), Set.of());
        if (resolved.containsKey(step)) return resolved.get(step);
        if (step.eIsProxy() || !visiting.add(step) || !"BehaviorStep".equals(step.eClass().getName())) {
            throw new IllegalArgumentException("Cannot trace overlay membership to the timeline input.");
        }
        Path path = modelPath(step);
        dependencies.add(path);
        List<EObject> matched = elements(step, "matched");
        if (matched.isEmpty()) {
            List<EObject> origins = elements(step, "origins");
            if (get(step, "rule") == null && origins.size() == 1) matched = origins;
            else throw new IllegalArgumentException("Regenerate " + path.getFileName()
                    + " by rerunning its transformation to record match membership.");
        }
        Set<EObject> members = new LinkedHashSet<>();
        Set<EObject> descendants = new LinkedHashSet<>();
        for (EObject member : matched) {
            Membership previous = membership(member, base, candidates, resolved, visiting, dependencies);
            members.addAll(previous.baseSteps());
            if (candidates.contains(member)) descendants.add(member);
            descendants.addAll(previous.descendants());
        }
        Membership result = new Membership(members, descendants);
        visiting.remove(step);
        resolved.put(step, result);
        return result;
    }

    private static void requireDescendant(EObject overlay, EObject base, Path file) {
        Set<EObject> ancestors = new HashSet<>();
        for (EObject origin = (EObject) get(overlay, "origin"); origin != null && !origin.eIsProxy()
                && ancestors.add(origin); origin = (EObject) get(origin, "origin")) {
            if (origin == base) return;
        }
        throw new IllegalArgumentException(file.getFileName() + " must be derived from the timeline input.");
    }

    private static String runId(EObject trajectory) {
        return text(get(unified(trajectory), "runId"));
    }

    private static Evidence evidence(String runId, EObject step) {
        return new Evidence(runId, step.eResource().getURIFragment(step));
    }

    private static Path modelPath(EObject element) throws IOException {
        return Path.of(element.eResource().getURI().toFileString()).toRealPath();
    }
}
