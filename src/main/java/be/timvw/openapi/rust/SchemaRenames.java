package be.timvw.openapi.rust;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The {@code schemaRenames} option: renames component schemas ({@code Old=New}) before any other rule or naming runs,
 * and points every reference at the new name. It is for a spec with two schemas that become the same Rust name
 * ({@code Model} and {@code model}): the generator does not pick one of them, the client says what the other is called.
 *
 * <p>The rename works on the JSON of the document, so it reaches every {@code $ref} wherever it stands (a property, a
 * union branch, a parameter, a response, a webhook, {@code $defs}, a pointer into the schema) and the
 * {@code discriminator} mappings that name the schema. An entry that does not fit the document fails generation:
 * a schema that is not there (the spec changed; remove the entry), a new name that is already a schema, or a name that
 * two entries rename or rename to.</p>
 */
final class SchemaRenames {

    static final String PREFIX = "#/components/schemas/";

    private SchemaRenames() {
    }

    /**
     * Parses {@code Old=New} entries into an ordered map. An entry without {@code =}, with an empty side, or naming a
     * schema or a new name twice fails.
     */
    static Map<String, String> parse(Collection<String> entries) {
        Map<String, String> renames = new LinkedHashMap<>();
        for (String entry : entries) {
            int eq = entry.indexOf('=');
            String from = eq < 0 ? "" : entry.substring(0, eq).trim();
            String to = eq < 0 ? "" : entry.substring(eq + 1).trim();
            if (from.isEmpty() || to.isEmpty()) {
                throw new IllegalArgumentException(String.format("%s: %s entry '%s' is not Old=New",
                        TimvwRustCodegen.GENERATOR_NAME, TimvwRustCodegen.SCHEMA_RENAMES, entry));
            }
            if (renames.containsKey(from)) {
                throw new IllegalArgumentException(String.format("%s: %s renames schema '%s' twice",
                        TimvwRustCodegen.GENERATOR_NAME, TimvwRustCodegen.SCHEMA_RENAMES, from));
            }
            if (renames.containsValue(to)) {
                throw new IllegalArgumentException(String.format("%s: %s renames two schemas to '%s'",
                        TimvwRustCodegen.GENERATOR_NAME, TimvwRustCodegen.SCHEMA_RENAMES, to));
            }
            renames.put(from, to);
        }
        return renames;
    }

    /**
     * Renames the schemas of {@code renames} in the document {@code root} (its JSON tree, changed in place). The
     * components keep their order: a renamed schema stays where it was.
     *
     * @return one line per renamed schema, with the number of references that now name it
     */
    static List<String> apply(JsonNode root, Map<String, String> renames) {
        List<String> log = new ArrayList<>();
        if (renames.isEmpty()) {
            return log;
        }
        JsonNode node = root.path("components").path("schemas");
        if (!(node instanceof ObjectNode)) {
            throw new IllegalArgumentException(String.format("%s: %s: the spec has no component schemas to rename",
                    TimvwRustCodegen.GENERATOR_NAME, TimvwRustCodegen.SCHEMA_RENAMES));
        }
        ObjectNode schemas = (ObjectNode) node;
        for (Map.Entry<String, String> e : renames.entrySet()) {
            if (!schemas.has(e.getKey())) {
                throw new IllegalArgumentException(String.format("%s: %s: the spec has no schema '%s' to rename to "
                                + "'%s'; remove the entry if the spec no longer needs it",
                        TimvwRustCodegen.GENERATOR_NAME, TimvwRustCodegen.SCHEMA_RENAMES, e.getKey(), e.getValue()));
            }
            // A schema that is renamed away frees its name for another entry; any other existing name is taken.
            if (schemas.has(e.getValue()) && !renames.containsKey(e.getValue())) {
                throw new IllegalArgumentException(String.format("%s: %s: cannot rename '%s' to '%s', the spec "
                                + "already has a schema '%s'",
                        TimvwRustCodegen.GENERATOR_NAME, TimvwRustCodegen.SCHEMA_RENAMES, e.getKey(), e.getValue(),
                        e.getValue()));
            }
        }
        Map<String, JsonNode> renamed = new LinkedHashMap<>();
        for (Iterator<Map.Entry<String, JsonNode>> it = schemas.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> f = it.next();
            renamed.put(renames.getOrDefault(f.getKey(), f.getKey()), f.getValue());
        }
        schemas.removeAll();
        renamed.forEach(schemas::set);

        Map<String, Integer> counts = new LinkedHashMap<>();
        rewrite(root, renames, counts);
        for (Map.Entry<String, String> e : renames.entrySet()) {
            log.add(String.format("%s: renamed schema %s to %s (%d references)", TimvwRustCodegen.SCHEMA_RENAMES,
                    e.getKey(), e.getValue(), counts.getOrDefault(e.getKey(), 0)));
        }
        return log;
    }

    /** Renames the schemas of a whole document given as JSON (or YAML), returning the document as JSON. */
    static String apply(String document, ObjectMapper mapper, Map<String, String> renames, List<String> log) {
        try {
            JsonNode root = mapper.readTree(document);
            log.addAll(apply(root, renames));
            return mapper.writeValueAsString(root);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(TimvwRustCodegen.GENERATOR_NAME + ": cannot read the spec to rename "
                    + "schemas in: " + e.getMessage(), e);
        }
    }

    private static void rewrite(JsonNode node, Map<String, String> renames, Map<String, Integer> counts) {
        if (node.isArray()) {
            for (JsonNode n : node) {
                rewrite(n, renames, counts);
            }
            return;
        }
        if (!(node instanceof ObjectNode)) {
            return;
        }
        ObjectNode object = (ObjectNode) node;
        JsonNode ref = object.get("$ref");
        if (ref != null && ref.isTextual()) {
            String to = renamedRef(ref.asText(), renames, counts);
            if (to != null) {
                object.set("$ref", TextNode.valueOf(to));
            }
        }
        JsonNode mapping = object.path("discriminator").path("mapping");
        if (mapping instanceof ObjectNode) {
            ObjectNode m = (ObjectNode) mapping;
            for (Iterator<Map.Entry<String, JsonNode>> it = m.fields(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> f = it.next();
                if (!f.getValue().isTextual()) {
                    continue;
                }
                String value = f.getValue().asText();
                // A mapping value is a reference or, without '#' or '/', the bare name of a schema.
                String to = value.contains("/") || value.contains("#") ? renamedRef(value, renames, counts)
                        : renamedName(value, renames, counts);
                if (to != null) {
                    f.setValue(TextNode.valueOf(to));
                }
            }
        }
        for (Iterator<JsonNode> it = object.elements(); it.hasNext(); ) {
            rewrite(it.next(), renames, counts);
        }
    }

    /** The reference with the renamed schema, or {@code null} when it names none (a pointer into the schema too). */
    private static String renamedRef(String ref, Map<String, String> renames, Map<String, Integer> counts) {
        if (!ref.startsWith(PREFIX)) {
            return null;
        }
        String rest = ref.substring(PREFIX.length());
        int slash = rest.indexOf('/');
        String name = unescape(slash < 0 ? rest : rest.substring(0, slash));
        String to = renamedName(name, renames, counts);
        return to == null ? null : PREFIX + escape(to) + (slash < 0 ? "" : rest.substring(slash));
    }

    private static String renamedName(String name, Map<String, String> renames, Map<String, Integer> counts) {
        String to = renames.get(name);
        if (to != null) {
            counts.merge(name, 1, Integer::sum);
        }
        return to;
    }

    /** JSON Pointer escaping (RFC 6901) of a schema name in a reference. */
    private static String escape(String name) {
        return name.replace("~", "~0").replace("/", "~1");
    }

    private static String unescape(String segment) {
        return segment.replace("~1", "/").replace("~0", "~");
    }
}
