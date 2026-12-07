package mde.trajectory.behavior;

import static mde.trajectory.behavior.BehaviorRunner.elements;
import static mde.trajectory.behavior.BehaviorRunner.get;
import static mde.trajectory.behavior.VisualizationCompiler.bindings;
import static mde.trajectory.behavior.VisualizationCompiler.evidence;
import static mde.trajectory.behavior.VisualizationCompiler.field;
import static mde.trajectory.behavior.VisualizationCompiler.group;
import static mde.trajectory.behavior.VisualizationCompiler.pathName;
import static mde.trajectory.behavior.VisualizationCompiler.scope;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import mde.trajectory.behavior.VisualizationCompiler.Evidence;
import mde.trajectory.behavior.VisualizationCompiler.Group;
import mde.trajectory.behavior.VisualizationCompiler.Options;
import mde.trajectory.behavior.behavior.ChartKind;
import mde.trajectory.behavior.behavior.ChartPath;
import mde.trajectory.behavior.behavior.Visualization;
import org.eclipse.emf.ecore.EObject;

/** Compiles numeric step observations without connecting separate trajectories. */
final class PointChartCompiler {
    record Point(String id, String group, int order, double x, double y, Evidence evidence) {}
    record PointChart(String title, String chart, String scope, String xLabel, String yLabel,
            List<Group> groups, List<Point> points, Set<Path> dependencies) {}

    private PointChartCompiler() {}

    static PointChart compile(Visualization spec, EObject corpus, Options options, Set<String> declared) throws IOException {
        if (options == null) options = new Options(null, null, null, null);
        if (spec.getGraphKey() != null || spec.getColor() != null || spec.getLabel() != null
                || !spec.getOverlays().isEmpty() || spec.getUnit() != null && !"step".equals(spec.getUnit())
                || options.aggregation() != null || options.bins() != null || options.width() != null) {
            throw new IllegalArgumentException("Line and scatter charts take step values and no chart aggregation or bins.");
        }
        var axes = bindings(spec);
        var x = axes.get("x");
        var y = axes.get("y");
        var series = axes.get("series");
        if (x.isAggregate() || y == null) {
            throw new IllegalArgumentException("Bind a numeric x field and a y value for line and scatter charts.");
        }
        boolean line = spec.getChart() == ChartKind.LINE;
        boolean count = line && y.isAggregate() && pathName(y.getPath()).equals("count") && y.getArgument() == null;
        boolean cumulative = line && y.isAggregate() && pathName(y.getPath()).equals("cumulative") && y.getArgument() != null;
        if (y.isAggregate() && !count && !cumulative) {
            throw new IllegalArgumentException(line ? "Use a numeric y field, count(), or cumulative(field) on a line."
                    : "Use a numeric y field on a scatter chart.");
        }
        String scope = scope(options, series);
        var selection = VisualizationCompiler.select(spec, corpus, declared, series, scope, options.trajectory());
        String yLabel = count ? "Cumulative steps" : cumulative ? "Cumulative " + pathName(y.getArgument()) : pathName(y.getPath());
        ChartPath yField = cumulative ? y.getArgument() : y.getPath();

        List<Group> groups = new ArrayList<>();
        List<Point> points = new ArrayList<>();
        for (var entry : selection.groups().entrySet()) {
            int missing = 0;
            for (var run : entry.getValue()) {
                double running = 0;
                var steps = selection.matches().get(run);
                for (int index = 0; index < steps.size(); index++) {
                    var step = steps.get(index);
                    Double xValue = number(field(run.unified(), step, x.getPath()), x.getPath());
                    Double yValue = count ? Double.valueOf(1) : number(field(run.unified(), step, yField), yField);
                    if (xValue == null || yValue == null) {
                        missing++;
                        continue;
                    }
                    if (count || cumulative) {
                        running += yValue;
                        if (!Double.isFinite(running)) throw new IllegalArgumentException("Cumulative value exceeds the numeric range.");
                        yValue = running;
                    }
                    Evidence reference = evidence(run, step);
                    points.add(new Point(spec.getName() + ":point:" + reference.fragment(), entry.getKey(),
                            index, xValue, yValue, reference));
                }
            }
            groups.add(group(entry.getKey(), entry.getValue(), missing));
        }

        Set<Path> dependencies = new LinkedHashSet<>();
        Set<String> visitedModels = new LinkedHashSet<>();
        for (var run : elements(corpus, "trajectories")) {
            for (EObject source = (EObject) get(run, "origin"); source != null && !source.eIsProxy();
                    source = (EObject) get(source, "origin")) {
                String file = source.eResource().getURI().toFileString();
                if (visitedModels.add(file)) dependencies.add(Path.of(file).toRealPath());
            }
        }
        return new PointChart(spec.getName(), spec.getChart().getLiteral(), scope, pathName(x.getPath()),
                yLabel, groups, points, dependencies);
    }

    private static Double number(Object value, ChartPath path) {
        if (value == null) return null;
        try {
            double result = Double.parseDouble(VisualizationCompiler.text(value));
            if (Double.isFinite(result)) return result;
        } catch (NumberFormatException ignored) {
            // Numeric behavioral fields can be stored as text.
        }
        throw new IllegalArgumentException("Field " + pathName(path) + " requires finite numeric values.");
    }
}
