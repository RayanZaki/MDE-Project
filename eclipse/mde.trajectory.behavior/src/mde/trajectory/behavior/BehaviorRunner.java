package mde.trajectory.behavior;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import mde.trajectory.behavior.behavior.*;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.common.util.Enumerator;
import org.eclipse.emf.ecore.*;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.XMLLoad;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;
import org.eclipse.emf.ecore.xmi.impl.SAXXMIHandler;
import org.eclipse.emf.ecore.xmi.impl.XMILoadImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.xml.sax.helpers.DefaultHandler;

public final class BehaviorRunner {
    private BehaviorRunner() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            throw new IllegalArgumentException("Usage: BehaviorRunner <spec.behavior> <input.xmi> <output.xmi> (working directory: eclipse/)");
        }
        run(Path.of(args[0]), Path.of(args[1]), Path.of(args[2]));
    }

    public static void run(Path specFile, Path inputFile, Path outputFile) throws Exception {
        transform(specFile, inputFile, outputFile, null);
    }

    static EObject transform(Path specFile, Path inputFile, Path outputFile, Set<String> allowedImports) throws Exception {
        Path directory = specFile.toAbsolutePath().getParent();
        return transform(readSpecification(specFile), inputFile, outputFile, name -> {
            if (allowedImports != null && !allowedImports.contains(name)) {
                throw new IllegalArgumentException("Unavailable demo mapping: " + name);
            }
            return directory.resolve(name);
        });
    }

    static EObject loadUnified(Path inputFile) {
        ResourceSet resources = modelResources();
        EObject corpus = resources.getResource(uri(inputFile), true).getContents().get(0);
        if (!"Corpus".equals(corpus.eClass().getName())) throw new IllegalArgumentException("Expected a unified corpus.");
        return corpus;
    }

    static EObject loadBehavioral(Path inputFile) {
        ResourceSet resources = modelResources();
        return loadBehavioral(inputFile, resources);
    }

    static EObject loadBehavioral(Path inputFile, ResourceSet resources) {
        register(resources, "model/behavior.ecore");
        EObject corpus = resources.getResource(uri(inputFile), true).getContents().get(0);
        if (!"BehaviorCorpus".equals(corpus.eClass().getName())) {
            throw new IllegalArgumentException("Expected a behavioral model.");
        }
        return corpus;
    }

    private static ResourceSet modelResources() {
        ResourceSet resources = new ResourceSetImpl();
        resources.getResourceFactoryRegistry().getExtensionToFactoryMap().put("ecore", new EcoreResourceFactoryImpl());
        Resource.Factory factory = uri -> new XMIResourceImpl(uri) {
            @Override
            protected XMLLoad createXMLLoad() {
                return new XMILoadImpl(createXMLHelper()) {
                    @Override
                    protected DefaultHandler makeDefaultHandler() {
                        return new SAXXMIHandler(resource, helper, options) {
                            @Override
                            protected void handleUnknownFeature(String prefix, String name, boolean element,
                                    EObject owner, String value) {
                                // The legacy producer name is obsolete. Keep other unknown features strict.
                                if (!element && (prefix == null || prefix.isEmpty())
                                        && "transformation".equals(name) && owner != null
                                        && "BehaviorCorpus".equals(owner.eClass().getName())) return;
                                super.handleUnknownFeature(prefix, name, element, owner, value);
                            }
                        };
                    }
                };
            }
        };
        resources.getResourceFactoryRegistry().getExtensionToFactoryMap().put("xmi", factory);
        register(resources, "model/trajectory.ecore");
        return resources;
    }

    static Transformation readSpecification(Path specFile) {
        EObject declaration = readDeclaration(specFile);
        if (declaration instanceof Transformation transform) return transform;
        throw new IllegalArgumentException("Expected a transform declaration.");
    }

    static EObject readDeclaration(Path specFile) {
        return readDeclaration(specFile, null);
    }

    static EObject readDeclaration(Path specFile, String text) {
        new BehaviorStandaloneSetup().createInjectorAndDoEMFRegistration();
        ResourceSet resources = new ResourceSetImpl();
        var factories = resources.getResourceFactoryRegistry();
        factories.getExtensionToFactoryMap().put(uri(specFile).fileExtension(),
                factories.getFactory(URI.createURI("file.behavior")));
        Resource specification;
        if (text == null) specification = resources.getResource(uri(specFile), true);
        else {
            specification = resources.createResource(uri(specFile));
            try {
                specification.load(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), Map.of());
            } catch (IOException failure) {
                throw new IllegalArgumentException("Cannot read specification.", failure);
            }
        }
        if (!specification.getErrors().isEmpty() || specification.getContents().isEmpty()) {
            throw new IllegalArgumentException("Invalid specification: " + specification.getErrors());
        }
        return specification.getContents().get(0);
    }

    static EObject transform(Transformation transform, Path inputFile, Path outputFile,
            Function<String, Path> resolveMapping) throws Exception {
        URI inputUri = uri(inputFile.toRealPath());
        requireDifferent(outputFile, inputFile);
        ResourceSet resources = modelResources();
        EPackage behavior = register(resources, "model/behavior.ecore");
        Map<String, LookupTable> mappings = loadMappings(transform, resolveMapping);
        validate(transform, mappings);
        EObject input = resources.getResource(inputUri, true).getContents().get(0);
        String expected = transform.getSource() == Source.UNIFIED ? "Corpus" : "BehaviorCorpus";
        if (!expected.equals(input.eClass().getName())) {
            throw new IllegalArgumentException("Expected " + expected + ", got " + input.eClass().getName());
        }

        EObject result = create(behavior, "BehaviorCorpus");
        Set<URI> checkedSources = new HashSet<>();
        for (EObject trajectory : elements(input, "trajectories")) {
            for (EObject source = trajectory; source != null; source = (EObject) get(source, "origin")) {
                if (source.eIsProxy()) throw new IllegalArgumentException("Unresolved trajectory origin: " + source);
                URI sourceUri = source.eResource().getURI();
                if (checkedSources.add(sourceUri)) requireDifferent(outputFile, Path.of(sourceUri.toFileString()));
            }
            EObject derived = create(behavior, "BehaviorTrajectory");
            set(derived, "origin", trajectory);
            elements(result, "trajectories").add(derived);
            rewrite(transform, elements(trajectory, "steps"), elements(derived, "steps"), behavior, mappings);
        }
        Path absoluteOutput = outputFile.toAbsolutePath().normalize();
        Path directory = Files.createDirectories(absoluteOutput.getParent()).toRealPath();
        Path location = directory.resolve(absoluteOutput.getFileName());
        Path target = Files.isSymbolicLink(location) ? location.toRealPath() : location;
        Resource output = resources.createResource(uri(location));
        output.getContents().add(result);
        Path pending = Files.createTempFile(target.getParent(), ".behavior-", ".tmp");
        try {
            try (var stream = Files.newOutputStream(pending)) {
                output.save(stream, Map.of());
            }
            Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
        }
        return result;
    }

    private static void rewrite(Transformation transform, List<EObject> input, List<EObject> output,
            EPackage behavior, Map<String, LookupTable> mappings) {
        List<EObject> stream = new ArrayList<>();
        for (EObject step : input) {
            if (transform.getSelected().isEmpty() || transform.getSelected().contains(kind(step))) stream.add(step);
        }

        Map<Integer, List<EObject>> replacements = new HashMap<>();
        Set<Integer> replaced = new HashSet<>();
        for (int start = 0; start < stream.size(); start++) {
            for (Rule rule : transform.getRules()) {
                Match match = match(rule, stream, start);
                if (match == null) continue;
                for (Condition condition : rule.getConditions()) {
                    String left = value(condition.getLeft(), match, mappings);
                    String right = value(condition.getRight(), match, mappings);
                    if (left == null || right == null || !(condition.getOperator() == Operator.EQUAL
                            ? left.equals(right) : Pattern.matches(right, left))) {
                        match = null;
                        break;
                    }
                }
                if (match == null) continue;

                String label = value(rule.getKind(), match, mappings);
                if (label == null || label.isBlank()) continue;
                EObject step = create(behavior, "BehaviorStep");
                set(step, "kind", label);
                set(step, "rule", rule.getName());
                for (Assignment field : rule.getFields()) {
                    addField(step, field.getName(), value(field.getValue(), match, mappings), behavior);
                }
                elements(step, "origins").addAll(match.origins);
                for (int position : match.positions) elements(step, "matched").add(stream.get(position));
                replacements.computeIfAbsent(start, key -> new ArrayList<>()).add(step);
                replaced.addAll(match.positions);
            }
        }

        for (int position = 0; position < stream.size(); position++) {
            output.addAll(replacements.getOrDefault(position, List.of()));
            if (!replaced.contains(position)) output.add(carry(stream.get(position), behavior));
        }
    }

    private static Match match(Rule rule, List<EObject> stream, int start) {
        Match match = new Match();
        int cursor = start;
        for (Binding term : rule.getPattern()) {
            while (cursor > start && cursor < stream.size() && rule.getIgnored().contains(kind(stream.get(cursor)))) cursor++;
            if (cursor >= stream.size()) return null;
            EObject step = stream.get(cursor);
            if (!term.getKind().equals(kind(step))) return null;
            match.bindings.put(term.getAlias(), step);
            match.origins.add(step);
            match.positions.add(cursor++);
        }
        return match;
    }

    private static String value(Value expression, Match match, Map<String, LookupTable> mappings) {
        if (expression instanceof Literal) return ((Literal) expression).getValue();
        if (expression instanceof Lookup) {
            Lookup lookup = (Lookup) expression;
            List<String> key = new ArrayList<>();
            for (FieldPath path : lookup.getKeys()) key.add(value(path, match, mappings));
            return mappings.get(lookup.getMapping()).get(key);
        }
        FieldPath path = (FieldPath) expression;
        Object current = match.bindings.get(path.getAlias());
        for (String field : path.getFields()) {
            if (!(current instanceof EObject)) return null;
            EObject object = (EObject) current;
            match.origins.add(object);
            current = read(object, field);
        }
        return scalar(current);
    }

    static Object read(EObject object, String field) {
        if (isBehaviorStep(object)) {
            for (EObject entry : elements(object, "fields")) {
                if (field.equals(get(entry, "name"))) return get(entry, "value");
            }
            if (!"kind".equals(field) && get(object, "rule") == null) {
                return read(elements(object, "origins").get(0), field);
            }
        }
        return get(object, field);
    }

    private static EObject carry(EObject original, EPackage behavior) {
        EObject copy = create(behavior, "BehaviorStep");
        set(copy, "kind", kind(original));
        if (isBehaviorStep(original)) {
            for (EObject field : elements(original, "fields")) {
                addField(copy, (String) get(field, "name"), (String) get(field, "value"), behavior);
            }
        } else {
            for (EAttribute field : original.eClass().getEAllAttributes()) {
                if (!field.isMany()) addField(copy, field.getName(), scalar(original.eGet(field)), behavior);
            }
        }
        elements(copy, "origins").add(original);
        return copy;
    }

    private static void validate(Transformation transform, Map<String, LookupTable> mappings) {
        if (transform.getSource() == Source.UNIFIED && transform.getInputFile() != null) {
            throw new IllegalArgumentException("A unified source does not take a behavior file name.");
        }
        Set<String> names = new HashSet<>();
        for (Rule rule : transform.getRules()) {
            if (!names.add(rule.getName())) throw new IllegalArgumentException("Duplicate rule: " + rule.getName());
            Set<String> aliases = new HashSet<>();
            for (Binding term : rule.getPattern()) {
                if (!aliases.add(term.getAlias())) throw new IllegalArgumentException("Duplicate alias: " + term.getAlias());
                if (rule.getIgnored().contains(term.getKind())) {
                    throw new IllegalArgumentException("Rule " + rule.getName() + " ignores a matched kind: " + term.getKind());
                }
            }
            Set<String> fields = new HashSet<>();
            for (Assignment field : rule.getFields()) {
                if (!fields.add(field.getName())) throw new IllegalArgumentException("Duplicate field: " + field.getName());
                validateValue(field.getValue(), aliases, mappings);
            }
            for (Condition condition : rule.getConditions()) {
                validateValue(condition.getLeft(), aliases, mappings);
                validateValue(condition.getRight(), aliases, mappings);
                if (condition.getOperator() == Operator.MATCHES && condition.getRight() instanceof Literal) {
                    Pattern.compile(((Literal) condition.getRight()).getValue());
                }
            }
            validateValue(rule.getKind(), aliases, mappings);
        }
    }

    private static void validateValue(Value value, Set<String> aliases, Map<String, LookupTable> mappings) {
        if (value instanceof FieldPath) {
            String alias = ((FieldPath) value).getAlias();
            if (!aliases.contains(alias)) throw new IllegalArgumentException("Unknown alias: " + alias);
        } else if (value instanceof Lookup) {
            Lookup lookup = (Lookup) value;
            LookupTable table = mappings.get(lookup.getMapping());
            if (table == null) throw new IllegalArgumentException("Unknown mapping: " + lookup.getMapping());
            for (FieldPath key : lookup.getKeys()) validateValue(key, aliases, mappings);
            for (List<String> key : table.entries.keySet()) {
                if (key.size() != lookup.getKeys().size()) {
                    throw new IllegalArgumentException("Wrong key length for mapping: " + lookup.getMapping());
                }
            }
        }
    }

    private static Map<String, LookupTable> loadMappings(Transformation transform,
            Function<String, Path> resolveMapping) throws IOException {
        Map<String, LookupTable> mappings = new HashMap<>();
        for (Mapping declaration : transform.getMappings()) {
            Path file = resolveMapping.apply(declaration.getFile());
            LookupTable table = readMapping(declaration.getFile(), JsonParser.parseString(Files.readString(file)));
            if (mappings.putIfAbsent(declaration.getName(), table) != null) {
                throw new IllegalArgumentException("Duplicate mapping: " + declaration.getName());
            }
        }
        return mappings;
    }

    static void validateMapping(String name, JsonElement data) {
        readMapping(name, data);
    }

    private static LookupTable readMapping(String name, JsonElement data) {
        if (data == null || !data.isJsonObject() || !(data.getAsJsonObject().get("entries")
                instanceof JsonArray entries)) {
            throw new IllegalArgumentException(name + " must be a JSON object with an entries array.");
        }
        LookupTable table = new LookupTable(mappingScalar(data.getAsJsonObject().get("default"), name + " default"));
        for (int index = 0; index < entries.size(); index++) {
            JsonElement entry = entries.get(index);
            String location = name + " entry " + (index + 1);
            if (!entry.isJsonObject() || !(entry.getAsJsonObject().get("key") instanceof JsonArray members)) {
                throw new IllegalArgumentException(location + " must be an object with a key array.");
            }
            List<String> key = new ArrayList<>();
            for (JsonElement member : members) key.add(mappingScalar(member, location + " key"));
            if (table.entries.containsKey(key)) throw new IllegalArgumentException("Duplicate mapping key in " + location + ".");
            table.entries.put(key, mappingScalar(entry.getAsJsonObject().get("value"), location + " value"));
        }
        return table;
    }

    static Map<String, Set<String>> declaredFields(Transformation transform, Path mappingDirectory,
            Set<String> allowedImports) throws IOException {
        return declaredFields(transform, name -> {
            if (allowedImports != null && !allowedImports.contains(name)) {
                throw new IllegalArgumentException("Unavailable demo mapping: " + name);
            }
            return mappingDirectory.resolve(name);
        });
    }

    static Map<String, Set<String>> declaredFields(Transformation transform, Function<String, Path> resolveMapping)
            throws IOException {
        var mappings = loadMappings(transform, resolveMapping);
        Map<String, Set<String>> fields = new LinkedHashMap<>();
        for (Rule rule : transform.getRules()) {
            Set<String> kinds = new LinkedHashSet<>();
            if (rule.getKind() instanceof Literal literal) kinds.add(literal.getValue());
            if (rule.getKind() instanceof Lookup lookup) {
                LookupTable table = mappings.get(lookup.getMapping());
                if (table != null) {
                    kinds.addAll(table.entries.values());
                    kinds.add(table.fallback);
                }
            }
            for (String kind : kinds) {
                if (kind == null || kind.isBlank()) continue;
                Set<String> names = fields.computeIfAbsent(kind, key -> new LinkedHashSet<>());
                for (Assignment assignment : rule.getFields()) names.add(assignment.getName());
            }
        }
        return fields;
    }

    private static String mappingScalar(JsonElement value, String location) {
        if (value == null || value.isJsonNull()) return null;
        if (value.isJsonPrimitive()) return value.getAsString();
        throw new IllegalArgumentException(location + " must be a string, number, boolean, or null.");
    }

    private static String scalar(Object value) {
        if (value instanceof Enumerator) return ((Enumerator) value).getLiteral();
        return value instanceof String || value instanceof Number || value instanceof Boolean ? value.toString() : null;
    }

    private static void addField(EObject step, String name, String value, EPackage behavior) {
        EObject field = create(behavior, "Field");
        set(field, "name", name);
        set(field, "value", value);
        elements(step, "fields").add(field);
    }

    private static void requireDifferent(Path output, Path source) throws Exception {
        if (Files.exists(output) && Files.isSameFile(output, source)) {
            throw new IllegalArgumentException("Output would overwrite a source model: " + source);
        }
    }

    static String kind(EObject step) {
        return isBehaviorStep(step) ? (String) get(step, "kind") : step.eClass().getName();
    }

    private static boolean isBehaviorStep(EObject step) {
        return "BehaviorStep".equals(step.eClass().getName());
    }

    private static URI uri(Path file) {
        return URI.createFileURI(file.toAbsolutePath().normalize().toString());
    }

    private static EPackage register(ResourceSet resources, String file) {
        EPackage model = (EPackage) resources.getResource(uri(Path.of(file)), true).getContents().get(0);
        resources.getPackageRegistry().put(model.getNsURI(), model);
        return model;
    }

    private static EObject create(EPackage model, String classifier) {
        return model.getEFactoryInstance().create((EClass) model.getEClassifier(classifier));
    }

    static Object get(EObject object, String name) {
        EStructuralFeature feature = object.eClass().getEStructuralFeature(name);
        return feature == null ? null : object.eGet(feature);
    }

    private static void set(EObject object, String name, Object value) {
        object.eSet(object.eClass().getEStructuralFeature(name), value);
    }

    @SuppressWarnings("unchecked")
    static List<EObject> elements(EObject object, String name) {
        return (List<EObject>) Objects.requireNonNull(get(object, name), "Missing list: " + name);
    }

    private static final class Match {
        final Map<String, EObject> bindings = new HashMap<>();
        final Set<EObject> origins = new LinkedHashSet<>();
        final List<Integer> positions = new ArrayList<>();
    }

    private static final class LookupTable {
        final Map<List<String>, String> entries = new HashMap<>();
        final String fallback;

        LookupTable(String fallback) { this.fallback = fallback; }
        String get(List<String> key) { return entries.getOrDefault(key, fallback); }
    }
}
