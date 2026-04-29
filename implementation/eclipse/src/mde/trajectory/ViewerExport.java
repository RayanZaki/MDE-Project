package mde.trajectory;

import com.google.gson.Gson;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EEnumLiteral;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;

/** Exports a saved unified corpus as an offline HTML viewer. */
public final class ViewerExport {
    private ViewerExport() {}

    private static Object get(EObject o, String name) {
        EStructuralFeature f = o.eClass().getEStructuralFeature(name);
        if (f == null) throw new IllegalArgumentException("Missing feature " + name);
        Object value = o.eGet(f);
        return value instanceof EEnumLiteral ? ((EEnumLiteral) value).getName() : value;
    }

    @SuppressWarnings("unchecked")
    private static List<EObject> list(EObject o, String name) { return (List<EObject>) get(o, name); }
    private static EObject object(EObject o, String name) { return (EObject) get(o, name); }

    private static Map<String, Object> source(EObject o) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (o != null) for (String name : new String[]{"file", "itemIndex", "field", "rawId"}) result.put(name, get(o, name));
        return result;
    }

    private static Map<String, Object> action(EObject a) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", "Action");
        for (String name : new String[]{"index", "tool", "rawCommand", "thought", "targetPath"}) result.put(name, get(a, name));
        result.put("source", source(object(a, "source")));
        List<Map<String, Object>> args = new ArrayList<>();
        for (EObject argument : list(a, "arguments")) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", get(argument, "name"));
            entry.put("value", get(argument, "value"));
            args.add(entry);
        }
        result.put("arguments", args);
        EObject observation = object(a, "observation");
        if (observation != null) {
            Map<String, Object> obs = new LinkedHashMap<>();
            for (String name : new String[]{"index", "content", "exitCode", "exitCodeProvenance", "link"}) obs.put(name, get(observation, name));
            obs.put("source", source(object(observation, "source")));
            result.put("observation", obs);
        }
        return result;
    }

    private static Map<String, Object> step(EObject step) {
        String type = step.eClass().getName();
        if ("Action".equals(type)) return action(step);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", type);
        result.put("index", get(step, "index"));
        result.put("source", source(object(step, "source")));
        if ("Message".equals(type)) {
            result.put("role", get(step, "role"));
            result.put("text", get(step, "text"));
        } else if ("Observation".equals(type)) {
            for (String name : new String[]{"content", "exitCode", "exitCodeProvenance", "link"}) result.put(name, get(step, name));
            EObject linkedAction = object(step, "action");
            result.put("actionIndex", linkedAction == null ? null : get(linkedAction, "index"));
        }
        return result;
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 2) {
            throw new IllegalArgumentException("Usage: ViewerExport <corpus.xmi> [output.html]; run from eclipse/ project directory");
        }
        String output = args.length == 2 ? args[1] : "../viewer/trajectory-viewer.html";
        ResourceSet rs = new ResourceSetImpl();
        rs.getResourceFactoryRegistry().getExtensionToFactoryMap().put("ecore", new EcoreResourceFactoryImpl());
        rs.getResourceFactoryRegistry().getExtensionToFactoryMap().put("xmi", new XMIResourceFactoryImpl());
        EPackage pkg = (EPackage) rs.getResource(URI.createFileURI(new File("model/trajectory.ecore").getAbsolutePath()), true).getContents().get(0);
        rs.getPackageRegistry().put(pkg.getNsURI(), pkg);
        EObject corpus = rs.getResource(URI.createFileURI(new File(args[0]).getAbsolutePath()), true).getContents().get(0);
        List<Map<String, Object>> trajectories = new ArrayList<>();
        for (EObject trajectory : list(corpus, "trajectories")) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("runId", get(trajectory, "runId"));
        data.put("task", get(object(trajectory, "task"), "instanceId"));
        EObject agent = object(trajectory, "agent");
        data.put("agent", get(agent, "family"));
        data.put("model", get(agent, "modelName"));
        List<Map<String, Object>> steps = new ArrayList<>();
        for (EObject item : list(trajectory, "steps")) steps.add(step(item));
        data.put("steps", steps);
        trajectories.add(data);
        }
        String template = Files.readString(new File("../viewer/templates/trajectory.html").toPath(), StandardCharsets.UTF_8);
        // Gson escapes HTML-sensitive characters so raw traces cannot close the script element.
        String json = new Gson().toJson(trajectories);
        if (!template.contains("/*__TRAJECTORY_DATA__*/")) throw new IllegalStateException("Viewer data marker missing");
        Files.writeString(new File(output).toPath(), template.replace("/*__TRAJECTORY_DATA__*/", json), StandardCharsets.UTF_8);
        System.out.println("Exported " + trajectories.size() + " trajectories to " + output);
    }
}
