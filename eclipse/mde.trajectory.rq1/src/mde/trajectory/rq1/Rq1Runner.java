package mde.trajectory.rq1;

import com.google.inject.Injector;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.xtext.resource.XtextResourceSet;
import org.eclipse.xtext.validation.CheckMode;
import org.eclipse.xtext.validation.IResourceValidator;
import org.eclipse.xtext.validation.Issue;
import mde.trajectory.rq1.rq1.Analysis;
import mde.trajectory.rq1.rq1.Metric;
import mde.trajectory.rq1.rq1.Count;
import mde.trajectory.rq1.rq1.Repetitions;
import mde.trajectory.rq1.rq1.Resolution;
import mde.trajectory.rq1.rq1.Expression;
import mde.trajectory.rq1.rq1.ElementKind;
import mde.trajectory.rq1.rq1.Field;

/** Parses an RQ1 specification and transforms unified trajectories into an evidence-linked result model. */
public final class Rq1Runner {
    private Rq1Runner() {}
    private static Object get(EObject o, String name) {
        EStructuralFeature f = o.eClass().getEStructuralFeature(name);
        if (f == null) throw new IllegalArgumentException("Missing feature " + name + " on " + o.eClass().getName());
        return o.eGet(f);
    }
    private static void set(EObject o, String name, Object value) { o.eSet(o.eClass().getEStructuralFeature(name), value); }
    @SuppressWarnings("unchecked") private static List<EObject> list(EObject o, String name) { return (List<EObject>) get(o, name); }
    private static EObject obj(EObject o, String name) { return (EObject) get(o, name); }
    private static URI uri(String path) { return URI.createFileURI(new File(path).getAbsolutePath()); }
    private static EPackage loadPackage(ResourceSet rs, String path) {
        EPackage p = (EPackage) rs.getResource(uri(path), true).getContents().get(0);
        rs.getPackageRegistry().put(p.getNsURI(), p);
        return p;
    }
    private static EObject create(EPackage p, String name) { return p.getEFactoryInstance().create((EClass) p.getEClassifier(name)); }

    private static void validateField(EPackage unified, ElementKind kind, Field field) {
        String type = kind == ElementKind.ACTIONS ? "Action" : "Observation";
        EClass cls = (EClass) unified.getEClassifier(type);
        if (cls.getEStructuralFeature(field.getLiteral()) == null)
            throw new IllegalArgumentException("Field " + field.getLiteral() + " is not available on " + type);
    }

    private static boolean sameValues(EObject left, EObject right, List<Field> fields) {
        for (Field field : fields) {
            Object a = get(left, field.getLiteral()), b = get(right, field.getLiteral());
            if (a == null || b == null || !a.equals(b)) return false;
        }
        return true;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 4) throw new IllegalArgumentException("Usage: Rq1Runner <analysis.rq1> <corpus.xmi> <result.xmi> <report.md> (working directory: eclipse/)");
        Injector injector = new Rq1StandaloneSetup().createInjectorAndDoEMFRegistration();
        XtextResourceSet specs = injector.getInstance(XtextResourceSet.class);
        Resource specResource = specs.getResource(uri(args[0]), true);
        List<Issue> issues = injector.getInstance(IResourceValidator.class).validate(specResource, CheckMode.ALL, null);
        for (Issue issue : issues) if (issue.getSeverity() == org.eclipse.xtext.diagnostics.Severity.ERROR)
            throw new IllegalArgumentException("Invalid DSL: " + issue);
        if (specResource.getContents().isEmpty()) throw new IllegalArgumentException("Empty analysis specification");
        Analysis spec = (Analysis) specResource.getContents().get(0);
        Set<String> unique = new HashSet<>();
        for (Metric metric : spec.getMetrics())
            if (!unique.add(metric.getName())) throw new IllegalArgumentException("Duplicate metric name: " + metric.getName());

        ResourceSet rs = new ResourceSetImpl();
        rs.getResourceFactoryRegistry().getExtensionToFactoryMap().put("ecore", new EcoreResourceFactoryImpl());
        rs.getResourceFactoryRegistry().getExtensionToFactoryMap().put("xmi", new XMIResourceFactoryImpl());
        EPackage unified = loadPackage(rs, "model/trajectory.ecore");
        for (Metric metric : spec.getMetrics()) {
            Expression expression = metric.getExpression();
            if (expression instanceof Count) {
                Count count = (Count) expression;
                if (count.getFilter() != null) validateField(unified, count.getElements(), count.getFilter().getField());
            } else if (expression instanceof Repetitions) {
                Repetitions repetition = (Repetitions) expression;
                if (new HashSet<>(repetition.getFields()).size() != repetition.getFields().size())
                    throw new IllegalArgumentException("Repeated comparison field in " + metric.getName());
                for (Field field : repetition.getFields()) validateField(unified, repetition.getElements(), field);
            }
        }
        EPackage resultPackage = loadPackage(rs, "model/rq1-result.ecore");
        EObject corpus = rs.getResource(uri(args[1]), true).getContents().get(0);
        EObject result = create(resultPackage, "AnalysisResult");
        set(result, "analysisName", spec.getName());
        set(result, "specificationUri", uri(args[0]).toString());
        Path markdownPath = Path.of(args[3]).toAbsolutePath();
        String resultLink = markdownPath.getParent().relativize(Path.of(args[2]).toAbsolutePath()).toString()
                .replace('\\', '/').replace(" ", "%20");
        StringBuilder markdown = new StringBuilder("# ").append(spec.getName()).append("\n\nTask: ").append(spec.getTask())
                .append("\n\nCounts refer to recorded model elements, not necessarily LLM iterations. Repetitions compare adjacent selected elements.\n\n")
                .append("| Agent | Run | Metric | Value | Evidence |\n| --- | --- | --- | --- | --- |\n");
        int matched = 0;
        for (EObject trajectory : list(corpus, "trajectories")) {
            if (!spec.getTask().equals(get(obj(trajectory, "task"), "instanceId"))) continue;
            matched++;
            EObject tr = create(resultPackage, "TrajectoryResult");
            set(tr, "trajectory", trajectory);
            list(result, "trajectories").add(tr);
            EObject outcome = obj(trajectory, "outcome");
            for (Metric metric : spec.getMetrics()) {
                EObject mr = create(resultPackage, "MetricResult");
                set(mr, "metric", metric.getName());
                boolean available = false;
                String value = null, note;
                Expression expression = metric.getExpression();
                if (expression instanceof Count || expression instanceof Repetitions) {
                    ElementKind kind = expression instanceof Count ? ((Count) expression).getElements() : ((Repetitions) expression).getElements();
                    String type = kind == ElementKind.ACTIONS ? "Action" : "Observation";
                    List<EObject> selected = new ArrayList<>();
                    for (EObject step : list(trajectory, "steps")) if (type.equals(step.eClass().getName())) selected.add(step);
                    int count = 0;
                    if (expression instanceof Count) {
                        Count rule = (Count) expression;
                        for (EObject step : selected) {
                            if (rule.getFilter() == null || rule.getFilter().getValue().equals(get(step, rule.getFilter().getField().getLiteral()))) {
                                count++; list(mr, "evidence").add(step);
                            }
                        }
                        note = "Count of selected " + type + " steps; not an LLM iteration count.";
                    } else {
                        Repetitions rule = (Repetitions) expression;
                        for (int i = 1; i < selected.size(); i++) {
                            EObject previous = selected.get(i - 1), current = selected.get(i);
                            if (sameValues(previous, current, rule.getFields())) {
                                count++;
                                if (!list(mr, "evidence").contains(previous)) list(mr, "evidence").add(previous);
                                if (!list(mr, "evidence").contains(current)) list(mr, "evidence").add(current);
                            }
                        }
                        note = "Adjacent selected " + type + " pairs equal on " + rule.getFields() + "; missing fields do not match.";
                    }
                    value = Integer.toString(count); available = true;
                } else if (expression instanceof Resolution) {
                    Object resolved = get(outcome, "resolved");
                    available = resolved != null;
                    value = available ? resolved.toString() : null;
                    note = available ? "Resolution as recorded by the source dataset." : "Resolution is missing from the source.";
                    EObject source = obj(outcome, "resolvedSource");
                    if (source != null) list(mr, "sources").add(source);
                } else {
                    throw new IllegalArgumentException("Unsupported metric expression in " + metric.getName());
                }
                EEnum statuses = (EEnum) resultPackage.getEClassifier("Availability");
                set(mr, "status", statuses.getEEnumLiteral(available ? "AVAILABLE" : "UNAVAILABLE").getInstance());
                if (value != null) set(mr, "value", value);
                set(mr, "note", note);
                list(tr, "metrics").add(mr);
                EObject agent = obj(trajectory, "agent");
                markdown.append("| ").append(get(agent, "family")).append(" | ").append(get(trajectory, "runId"))
                    .append(" | ").append(metric.getName()).append(" | ").append(value == null ? "unavailable" : value)
                    .append(" | ");
                if (!(expression instanceof Resolution)) markdown.append("[").append(list(mr, "evidence").size()).append(" step references](").append(resultLink).append(")");
                else if (available) markdown.append("[source reference](").append(resultLink).append(")");
                else markdown.append("not available");
                markdown.append(" |\n");
            }
        }
        if (matched == 0) throw new IllegalArgumentException("No trajectories match task " + spec.getTask());
        File resultFile = new File(args[2]);
        File resultDir = resultFile.getAbsoluteFile().getParentFile();
        if (!resultDir.exists() && !resultDir.mkdirs()) throw new IllegalStateException("Cannot create " + resultDir);
        Resource out = rs.createResource(uri(args[2])); out.getContents().add(result); out.save(null);
        Files.createDirectories(markdownPath.getParent());
        Files.writeString(markdownPath, markdown.toString(), StandardCharsets.UTF_8);
        System.out.println("Analyzed " + matched + " trajectories; wrote " + resultFile + " and " + markdownPath);
    }
}
