package mde.trajectory.behavior;

import static mde.trajectory.behavior.BehaviorRunner.elements;
import static mde.trajectory.behavior.BehaviorRunner.get;
import static mde.trajectory.behavior.BehaviorRunner.kind;
import static mde.trajectory.behavior.BehaviorRunner.read;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import mde.trajectory.behavior.behavior.ChartBinding;
import mde.trajectory.behavior.behavior.ChartKind;
import mde.trajectory.behavior.behavior.ChartPath;
import mde.trajectory.behavior.behavior.Operator;
import mde.trajectory.behavior.behavior.Visualization;
import org.eclipse.emf.common.util.Enumerator;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;

/** Compiles chart declarations into plot values and model-relative evidence. */
public final class VisualizationCompiler {
    public record Options(String scope, String trajectory, String aggregation, Integer bins, Double width) {
        public Options(String scope, String trajectory, String aggregation, Integer bins) {
            this(scope, trajectory, aggregation, bins, null);
        }
    }
    public record Evidence(String trajectory, String fragment) {}
    public record Row(String id, String group, String category, Double start, Double end, Double value,
            int count, int denominator, List<Evidence> evidence) {}
    public record Group(String name, int trajectories, int tasks, int missing) {}
    public record Chart(String schemaVersion, String chartType, String title, String scope, String unit,
            String aggregation, String xLabel, String yLabel, List<Group> groups, List<Row> rows) {}

    record Run(EObject trajectory, EObject unified, String id, String task, String group) {}
    record Selection(Map<String, List<Run>> groups, Map<Run, List<EObject>> matches) {}
    private record Sample(double value, List<Evidence> evidence) {}

    private VisualizationCompiler() {}

    public static Chart compile(Visualization spec, EObject corpus, Options options, Set<String> declaredKinds) {
        if (options == null) options = new Options(null, null, null, null, null);
        if (declaredKinds == null) declaredKinds = Set.of();
        if (spec.getGraphKey() != null) {
            throw new IllegalArgumentException("A by field applies to transitions.");
        }
        if (!Set.of(ChartKind.BAR, ChartKind.STACKED, ChartKind.HISTOGRAM).contains(spec.getChart()) || !spec.getOverlays().isEmpty()
                || spec.getLabel() != null || spec.getColor() != null) {
            throw new IllegalArgumentException("Use sequence for timeline labels, colors and overlays.");
        }
        boolean histogram = spec.getChart() == ChartKind.HISTOGRAM;
        boolean stacked = spec.getChart() == ChartKind.STACKED;
        Map<String, ChartBinding> bindings = bindings(spec);
        if (bindings.values().stream().anyMatch(binding -> binding.getArgument() != null)) {
            throw new IllegalArgumentException("Bar and histogram aggregates take no argument.");
        }
        ChartBinding x = bindings.get("x"), y = bindings.get("y"), series = bindings.get("series");
        String unit = spec.getUnit() == null ? "trajectory" : spec.getUnit();
        String xName = pathName(x.getPath());
        boolean count = x.isAggregate() && xName.equals("count");
        if (histogram && (y != null || !Set.of("trajectory", "step").contains(unit)
                || (x.isAggregate() && !count) || (count && unit.equals("step")))) {
            throw new IllegalArgumentException("Use a numeric x field or count() per trajectory for a histogram.");
        }
        if (histogram && !count && spec.getUnit() == null) {
            throw new IllegalArgumentException("Add unit step or unit trajectory to a numeric histogram.");
        }
        if (!histogram && (spec.getUnit() != null || x.isAggregate() || (y != null
                && (!y.isAggregate() || !Set.of("count", "mean", "median", "share").contains(pathName(y.getPath())))))) {
            throw new IllegalArgumentException("Bars need a category on x and count(), mean(), median(), or share() on y.");
        }
        String aggregation = options.aggregation() != null ? options.aggregation()
                : histogram || y == null ? "count" : pathName(y.getPath());
        if (stacked && (series == null || !"count".equals(aggregation)
                || y != null && !"count".equals(pathName(y.getPath())))) {
            throw new IllegalArgumentException("Stacked bars need a series and count() on y.");
        }
        if (!(histogram ? Set.of("count", "frequency") : Set.of("count", "mean", "median", "share")).contains(aggregation)) {
            throw new IllegalArgumentException("Unsupported aggregation for this chart: " + aggregation);
        }
        String scope = scope(options, series);
        if (options.bins() != null && (options.bins() < 1 || options.bins() > 40)) {
            throw new IllegalArgumentException("Choose between 1 and 40 bins.");
        }
        if (options.bins() != null && options.width() != null) {
            throw new IllegalArgumentException("Choose a bin count or a bin width, not both.");
        }
        if (options.width() != null && (!(options.width() > 0) || !Double.isFinite(options.width()))) {
            throw new IllegalArgumentException("The bin width must be a positive number.");
        }
        if ((!histogram && options.width() != null) || (stacked && options.bins() != null)) {
            throw new IllegalArgumentException("Bin settings only apply to a histogram.");
        }

        Selection selection = select(spec, corpus, declaredKinds, series, scope, options.trajectory());
        Map<String, List<Run>> groups = selection.groups();
        Map<Run, List<EObject>> matches = selection.matches();
        Chart chart = histogram ? histogram(spec.getName(), x, count, unit, aggregation, scope,
                options.bins(), options.width(), groups, matches)
                : bars(spec.getChart().getLiteral(), spec.getName(), x, aggregation, scope, groups, matches);
        requireUniqueIds(chart);
        return chart;
    }

    static Map<String, ChartBinding> bindings(Visualization spec) {
        Map<String, ChartBinding> bindings = new LinkedHashMap<>();
        for (ChartBinding binding : spec.getAxes()) {
            String channel = binding.getChannel();
            if (!Set.of("x", "y", "series").contains(channel) || bindings.putIfAbsent(channel, binding) != null) {
                throw new IllegalArgumentException("Unknown or duplicate chart channel: " + channel);
            }
        }
        ChartBinding x = bindings.get("x"), series = bindings.get("series");
        if (x == null) throw new IllegalArgumentException("Add an x binding to the chart.");
        if (series != null && (series.isAggregate() || !series.getPath().getParts().get(0).equals("trajectory"))) {
            throw new IllegalArgumentException("Series must use a trajectory field such as trajectory.agent.family.");
        }
        return bindings;
    }

    static String scope(Options options, ChartBinding series) {
        String scope = options.scope() != null ? options.scope() : series == null ? "all" : "shared";
        if (!Set.of("all", "shared", "trajectory").contains(scope)) {
            throw new IllegalArgumentException("Unknown chart scope: " + scope);
        }
        return scope;
    }

    static Selection select(Visualization spec, EObject corpus, Set<String> declaredKinds, ChartBinding series,
            String scope, String trajectoryId) {
        List<Run> runs = new ArrayList<>();
        for (EObject trajectory : elements(corpus, "trajectories")) {
            EObject unified = unified(trajectory);
            EObject task = (EObject) get(unified, "task");
            String name = series == null ? "All trajectories" : text(field(unified, null, series.getPath()));
            if (name == null) throw new IllegalArgumentException("A trajectory has no value for " + pathName(series.getPath()));
            runs.add(new Run(trajectory, unified, text(get(unified, "runId")),
                    task == null ? null : text(get(task, "instanceId")), name));
        }
        validateSelector(spec.isAll(), spec.getSelector(), corpus, declaredKinds);
        List<Run> eligible = cohort(runs, scope, trajectoryId);
        Map<String, List<Run>> groups = new LinkedHashMap<>();
        Map<Run, List<EObject>> matches = new LinkedHashMap<>();
        var filter = spec.getFilter();
        Pattern pattern = filter != null && filter.getOperator() == Operator.MATCHES
                ? Pattern.compile(filter.getValue()) : null;
        for (Run run : eligible) {
            groups.computeIfAbsent(run.group(), key -> new ArrayList<>()).add(run);
            List<EObject> steps = elements(run.trajectory(), "steps").stream()
                    .filter(step -> spec.isAll() || spec.getSelector().equals(kind(step)))
                    .filter(step -> {
                        if (filter == null) return true;
                        String value = text(field(run.unified(), step, filter.getPath()));
                        return value != null && (pattern == null ? value.equals(filter.getValue()) : pattern.matcher(value).matches());
                    }).toList();
            matches.put(run, steps);
        }
        return new Selection(groups, matches);
    }

    private static void requireUniqueIds(Chart chart) {
        Set<String> ids = new LinkedHashSet<>();
        for (Row row : chart.rows()) {
            if (!ids.add(row.id())) throw new IllegalStateException("Duplicate row ID: " + row.id());
        }
    }

    private static Chart bars(String chartType, String title, ChartBinding x, String aggregation, String scope,
            Map<String, List<Run>> groups, Map<Run, List<EObject>> matches) {
        Map<Run, Map<String, List<Evidence>>> counts = new LinkedHashMap<>();
        Map<Run, Integer> missing = new LinkedHashMap<>();
        Set<String> categories = new LinkedHashSet<>();
        matches.forEach((run, steps) -> {
            Map<String, List<Evidence>> bins = new LinkedHashMap<>();
            int excluded = 0;
            for (EObject step : steps) {
                String value = text(field(run.unified(), step, x.getPath()));
                if (value == null) {
                    excluded++;
                    continue;
                }
                categories.add(value);
                bins.computeIfAbsent(value, key -> new ArrayList<>()).add(evidence(run, step));
            }
            counts.put(run, bins);
            missing.put(run, excluded);
        });
        List<Row> rows = new ArrayList<>();
        List<Group> summary = new ArrayList<>();
        groups.forEach((group, cohort) -> {
            int total = 0;
            int excluded = 0;
            for (Run run : cohort) {
                for (List<Evidence> observations : counts.get(run).values()) total += observations.size();
                excluded += missing.getOrDefault(run, 0);
            }
            summary.add(group(group, cohort, excluded));
            if (cohort.isEmpty()) return;
            for (String category : categories) {
                List<Integer> observations = new ArrayList<>();
                List<Evidence> evidence = new ArrayList<>();
                for (Run run : cohort) {
                    List<Evidence> contributing = counts.get(run).getOrDefault(category, List.of());
                    observations.add(contributing.size());
                    if (contributing.isEmpty()) evidence.add(evidence(run, run.trajectory()));
                    else evidence.addAll(contributing);
                }
                int count = observations.stream().mapToInt(Integer::intValue).sum();
                int denominator = (aggregation.equals("mean") || aggregation.equals("median"))
                        ? cohort.size() : total;
                Double value = switch (aggregation) {
                    case "mean" -> (double) count / cohort.size();
                    case "median" -> median(observations);
                    case "share" -> total == 0 ? null : (double) count / total;
                    default -> (double) count;
                };
                rows.add(new Row(rowId(chartType, group, category), group, category, null, null, value,
                        count, denominator, evidence));
            }
        });
        String label = switch (aggregation) {
            case "mean" -> "Mean steps per trajectory";
            case "median" -> "Median steps per trajectory";
            case "share" -> "Share of selected steps";
            default -> "Steps";
        };
        return new Chart("1.0", chartType, title, scope, "step", aggregation, pathName(x.getPath()), label, summary, rows);
    }

    private static Chart histogram(String title, ChartBinding x, boolean count, String unit, String aggregation,
            String scope, Integer bins, Double requestedWidth, Map<String, List<Run>> groups,
            Map<Run, List<EObject>> matches) {
        Map<String, List<Sample>> samples = new LinkedHashMap<>();
        List<Group> summary = new ArrayList<>();
        groups.forEach((group, cohort) -> {
            List<Sample> values = new ArrayList<>();
            int missing = 0;
            for (Run run : cohort) {
                List<EObject> steps = matches.get(run);
                if (count) {
                    List<Evidence> refs = steps.isEmpty() ? List.of(evidence(run, run.trajectory()))
                            : steps.stream().map(step -> evidence(run, step)).toList();
                    values.add(new Sample(steps.size(), refs));
                    continue;
                }
                List<Sample> observed = new ArrayList<>();
                for (EObject step : steps) {
                    Double value = numeric(field(run.unified(), step, x.getPath()));
                    if (value != null) observed.add(new Sample(value, List.of(evidence(run, step))));
                }
                if (unit.equals("step")) {
                    values.addAll(observed);
                    missing += steps.size() - observed.size();
                } else if (observed.isEmpty()) missing++;
                else values.add(new Sample(observed.stream().mapToDouble(Sample::value).average().orElseThrow(),
                        observed.stream().flatMap(sample -> sample.evidence().stream()).toList()));
            }
            samples.put(group, values);
            summary.add(group(group, cohort, missing));
        });
        List<Sample> pooled = samples.values().stream().flatMap(List::stream).toList();
        List<Row> rows = new ArrayList<>();
        if (!pooled.isEmpty()) {
            double min = pooled.stream().mapToDouble(Sample::value).min().orElseThrow();
            double max = pooled.stream().mapToDouble(Sample::value).max().orElseThrow();
            int size;
            double width;
            if (min == max) {
                size = 1;
                width = 1;
                min -= 0.5;
                max += 0.5;
            } else if (requestedWidth != null) {
                width = requestedWidth;
                min = Math.floor(min / width) * width;
                max = Math.ceil(max / width) * width;
                if (max <= min) max = min + width;
                size = (int) Math.round((max - min) / width);
            } else {
                size = bins != null ? bins : Math.min(12, 1 + (int) Math.ceil(Math.log(pooled.size()) / Math.log(2)));
                width = (max - min) / size;
            }
            if (size < 1 || size > 1000 || !Double.isFinite(width) || width <= 0) {
                throw new IllegalArgumentException("Numeric range cannot be binned.");
            }
            for (var series : samples.entrySet()) {
                if (series.getValue().isEmpty()) continue;
                List<List<Evidence>> refs = new ArrayList<>();
                int[] frequency = new int[size];
                for (int i = 0; i < size; i++) refs.add(new ArrayList<>());
                for (Sample sample : series.getValue()) {
                    int bin = Math.min(size - 1, (int) ((sample.value() - min) / width));
                    frequency[bin]++;
                    refs.get(bin).addAll(sample.evidence());
                }
                int n = series.getValue().size();
                for (int i = 0; i < size; i++) {
                    Double value = aggregation.equals("frequency") ? (double) frequency[i] / n
                            : (double) frequency[i];
                    rows.add(new Row(rowId("bin", series.getKey(), Integer.toString(i)), series.getKey(), null,
                            min + width * i, i == size - 1 ? max : min + width * (i + 1), value,
                            frequency[i], n, refs.get(i)));
                }
            }
        }
        String xLabel = count ? "Matching steps per trajectory" : (unit.equals("trajectory") ? "Mean " : "") + pathName(x.getPath());
        return new Chart("1.0", "histogram", title, scope, unit, aggregation, xLabel,
                aggregation.equals("frequency") ? "Relative frequency" : unit.equals("trajectory") ? "Trajectories" : "Steps",
                summary, rows);
    }

    static Group group(String name, List<Run> cohort, int missing) {
        return new Group(name, cohort.size(), (int) cohort.stream().map(Run::task).filter(java.util.Objects::nonNull).distinct().count(), missing);
    }

    private static double median(List<Integer> values) {
        List<Integer> ordered = values.stream().sorted().toList();
        return (ordered.get((ordered.size() - 1) / 2) + (double) ordered.get(ordered.size() / 2)) / 2;
    }

    private static List<Run> cohort(List<Run> runs, String scope, String id) {
        if (scope.equals("trajectory")) {
            List<Run> selected = runs.stream().filter(run -> Objects.equals(run.id(), id)).toList();
            if (selected.isEmpty()) throw new IllegalArgumentException("Unknown trajectory: " + id);
            return selected;
        }
        if (scope.equals("all")) return runs;
        long series = runs.stream().map(Run::group).distinct().count();
        Map<String, Set<String>> byTask = new LinkedHashMap<>();
        for (Run run : runs) {
            if (run.task() != null) byTask.computeIfAbsent(run.task(), key -> new LinkedHashSet<>()).add(run.group());
        }
        return runs.stream().filter(run -> run.task() != null && byTask.get(run.task()).size() == series).toList();
    }

    static void validateSelector(boolean all, String selector, EObject corpus, Set<String> declaredKinds) {
        if (all || declaredKinds.contains(selector)) return;
        if ("Corpus".equals(corpus.eClass().getName())) {
            var model = corpus.eClass().getEPackage();
            if (model.getEClassifier(selector) instanceof EClass type && !type.isAbstract()
                    && ((EClass) model.getEClassifier("Step")).isSuperTypeOf(type)) return;
        }
        if (elements(corpus, "trajectories").stream().flatMap(run -> elements(run, "steps").stream())
                .noneMatch(step -> selector.equals(kind(step)))) {
            throw new IllegalArgumentException("Unknown step selector: " + selector);
        }
    }

    static EObject unified(EObject trajectory) {
        for (EObject step = trajectory; step != null && !step.eIsProxy(); step = (EObject) get(step, "origin")) {
            if ("Trajectory".equals(step.eClass().getName())) return step;
        }
        throw new IllegalArgumentException("Cannot resolve a unified trajectory for the chart.");
    }

    static Object field(EObject trajectory, EObject step, ChartPath path) {
        var parts = path.getParts();
        if (parts.size() == 1 && parts.get(0).equals("kind")) return kind(step);
        boolean trajectoryPath = parts.get(0).equals("trajectory");
        Object value = trajectoryPath ? trajectory : step;
        for (String name : parts.subList(trajectoryPath ? 1 : 0, parts.size())) {
            if (!(value instanceof EObject object) || object.eIsProxy()) return null;
            value = read(object, name);
        }
        if (value instanceof EObject && !(value instanceof Enumerator)) {
            throw new IllegalArgumentException("Expected a scalar field: " + pathName(path));
        }
        return value;
    }

    static String pathName(ChartPath path) {
        return String.join(".", path.getParts());
    }

    private static String rowId(String view, String group, String key) {
        return view + ":" + idPart(group) + ":" + idPart(key);
    }

    private static String idPart(String value) {
        if (value == null || value.isEmpty()) return "_";
        StringBuilder id = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            id.append(Character.isLetterOrDigit(c) || c == '-' || c == '_' || c == '.' ? c : '_');
        }
        return id.toString();
    }

    static Evidence evidence(Run run, EObject element) {
        return new Evidence(run.id(), element.eResource().getURIFragment(element));
    }

    static String text(Object value) {
        return value instanceof Enumerator entry ? entry.getLiteral() : value == null ? null : value.toString();
    }

    private static Double numeric(Object value) {
        if (value == null) return null;
        try {
            double parsed = Double.parseDouble(text(value));
            if (Double.isFinite(parsed)) return parsed;
        } catch (NumberFormatException ignored) {
            // The numeric binding requires finite values.
        }
        throw new IllegalArgumentException("Histogram requires finite numeric values. Found: " + value);
    }
}
