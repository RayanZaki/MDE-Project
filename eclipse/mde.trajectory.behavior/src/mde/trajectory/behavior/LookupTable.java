package mde.trajectory.behavior;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.api.lowlevel.Compose;
import org.snakeyaml.engine.v2.api.lowlevel.Parse;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;
import org.snakeyaml.engine.v2.nodes.MappingNode;
import org.snakeyaml.engine.v2.nodes.Node;
import org.snakeyaml.engine.v2.nodes.ScalarNode;
import org.snakeyaml.engine.v2.nodes.SequenceNode;
import org.snakeyaml.engine.v2.nodes.Tag;
import org.snakeyaml.engine.v2.schema.CoreSchema;

final class LookupTable {
    private static final Set<Tag> SCALAR_TAGS = Set.of(Tag.STR, Tag.INT, Tag.FLOAT, Tag.BOOL, Tag.NULL);
    final Map<List<String>, String> entries = new LinkedHashMap<>();
    final String fallback;

    private LookupTable(String fallback) {
        this.fallback = fallback;
    }

    String get(List<String> key) {
        return entries.getOrDefault(key, fallback);
    }

    private void add(List<String> key, String value, String location) {
        if (key.isEmpty()) throw new IllegalArgumentException(location + " needs at least one key field.");
        if (entries.containsKey(key)) throw new IllegalArgumentException("Duplicate mapping key in " + location + ".");
        entries.put(key, value);
    }

    static LookupTable read(String name, String text) {
        String filename = name.toLowerCase(Locale.ROOT);
        if (!filename.endsWith(".yaml") && !filename.endsWith(".yml")) {
            throw new IllegalArgumentException("Use a .yaml or .yml mapping filename: " + name);
        }
        LoadSettings settings = LoadSettings.builder().setLabel(name).setSchema(new CoreSchema())
                .setAllowNonScalarKeys(true).setMaxAliasesForCollections(0).build();
        Node document;
        try {
            // Bound incompatible nesting before composing the YAML representation tree.
            int depth = 0;
            for (var event : new Parse(settings).parseString(text)) {
                switch (event.getEventId()) {
                    case MappingStart, SequenceStart -> {
                        if (++depth > 3) throw new IllegalArgumentException(name + " is nested beyond the mapping format.");
                    }
                    case MappingEnd, SequenceEnd -> depth--;
                    default -> { }
                }
            }
            document = new Compose(settings).composeString(text).orElse(null);
        } catch (YamlEngineException failure) {
            throw new IllegalArgumentException("Invalid YAML in " + name + ": " + failure.getMessage(), failure);
        }
        Map<String, Node> fields = new LinkedHashMap<>();
        for (var field : yamlMapping(document, name).getValue()) {
            String label = yamlScalar(field.getKeyNode(), name + " field name");
            if (!"entries".equals(label) && !"default".equals(label)) {
                throw new IllegalArgumentException(name + " has an unknown field: " + label + ".");
            }
            if (fields.putIfAbsent(label, field.getValueNode()) != null) {
                throw new IllegalArgumentException(name + " has a duplicate " + label + " field.");
            }
        }
        LookupTable table = new LookupTable(yamlScalar(fields.get("default"), name + " default"));
        int index = 0;
        for (var entry : yamlMapping(fields.get("entries"), name + " entries").getValue()) {
            String location = name + " entry " + ++index;
            Node keyNode = entry.getKeyNode();
            List<Node> parts = keyNode instanceof SequenceNode sequence && Tag.SEQ.equals(keyNode.getTag())
                    ? sequence.getValue() : List.of(keyNode);
            List<String> key = new ArrayList<>();
            for (Node part : parts) key.add(yamlScalar(part, location + " key"));
            table.add(key, yamlScalar(entry.getValueNode(), location + " value"), location);
        }
        return table;
    }

    private static MappingNode yamlMapping(Node node, String location) {
        if (node instanceof MappingNode mapping && Tag.MAP.equals(node.getTag())) return mapping;
        throw new IllegalArgumentException(location + " must be a YAML mapping.");
    }

    private static String yamlScalar(Node node, String location) {
        if (node == null || Tag.NULL.equals(node.getTag()) && node instanceof ScalarNode) return null;
        if (node instanceof ScalarNode scalar && SCALAR_TAGS.contains(node.getTag())) {
            return Tag.BOOL.equals(node.getTag()) ? scalar.getValue().toLowerCase(Locale.ROOT) : scalar.getValue();
        }
        throw new IllegalArgumentException(location + " must be a string, number, boolean, or null.");
    }
}
