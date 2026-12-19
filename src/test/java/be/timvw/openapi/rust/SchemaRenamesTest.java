package be.timvw.openapi.rust;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.ClientOptInput;
import org.openapitools.codegen.DefaultGenerator;
import org.openapitools.codegen.config.CodegenConfigurator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code schemaRenames}: the client names one of two schemas that would get the same Rust name. */
class SchemaRenamesTest {

    private static final Path SPEC = Path.of("src/test/resources/schema_renames.yaml").toAbsolutePath();

    @TempDir
    Path output;

    private void generate(Object renames) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("packageName", "schema_renames");
        props.put(TimvwRustCodegen.TITLE_NAMING, "false");
        if (renames != null) {
            props.put(TimvwRustCodegen.SCHEMA_RENAMES, renames);
        }
        ClientOptInput input = new CodegenConfigurator()
                .setGeneratorName(TimvwRustCodegen.GENERATOR_NAME)
                .setInputSpec(SPEC.toString())
                .setOutputDir(output.toString())
                .setAdditionalProperties(props)
                .toClientOptInput();
        new DefaultGenerator().opts(input).generate();
    }

    private String model(String file) throws IOException {
        return Files.readString(output.resolve("src/models/" + file + ".rs"));
    }

    @Test
    void withoutTheOptionTheGeneratorPicksNoWinner() {
        String message = assertThrows(IllegalArgumentException.class, () -> generate(null)).getMessage();
        assertTrue(message.contains("the generator does not pick a winner"), message);
        assertTrue(message.contains("'Model' at #/components/schemas/Model and 'model' at #/components/schemas/model"),
                message);
    }

    @Test
    void theRenamedSchemaNoLongerCollides() throws IOException {
        // A config file gives a list.
        generate(List.of("model=ImageModel"));
        String model = model("model");
        assertTrue(model.contains("pub struct Model {"), model);
        assertTrue(model.contains("pub id: String,"), model);
        // The renamed schema is only a string: a reference to it is a String, with its description.
        String images = model("images_response");
        assertTrue(images.contains("pub model: Option<String>,"), images);
        assertTrue(images.contains("The model used to generate the image."), images);
        assertFalse(Files.exists(output.resolve("src/models/image_model.rs")));
    }

    @Test
    void aCommandLineValueIsOneDelimitedString() throws IOException {
        // Underscores are kept: schema names are written with them.
        generate("model=Image_Model");
        assertTrue(model("model").contains("pub struct Model {"));
        assertTrue(model("images_response").contains("pub model: Option<String>,"));
    }

    @Test
    void aSchemaThatIsNotThereFails() {
        Throwable e = assertThrows(RuntimeException.class, () -> generate(List.of("model=ImageModel", "Gone=Other")));
        while (e.getCause() != null && !(e instanceof IllegalArgumentException)) {
            e = e.getCause();
        }
        assertEquals("timvw-rust: schemaRenames: the spec has no schema 'Gone' to rename to 'Other'; remove the entry "
                + "if the spec no longer needs it", e.getMessage());
    }

    @Test
    void aNewNameThatIsTakenFails() {
        Throwable e = assertThrows(RuntimeException.class, () -> generate(List.of("model=ImagesResponse")));
        while (e.getCause() != null && !(e instanceof IllegalArgumentException)) {
            e = e.getCause();
        }
        assertEquals("timvw-rust: schemaRenames: cannot rename 'model' to 'ImagesResponse', the spec already has a "
                + "schema 'ImagesResponse'", e.getMessage());
    }

    @Test
    void entriesMustBeOldEqualsNewAndUnique() {
        assertThrows(IllegalArgumentException.class, () -> SchemaRenames.parse(List.of("model")));
        assertThrows(IllegalArgumentException.class, () -> SchemaRenames.parse(List.of("=Image")));
        assertThrows(IllegalArgumentException.class, () -> SchemaRenames.parse(List.of("a=b", "a=c")));
        assertThrows(IllegalArgumentException.class, () -> SchemaRenames.parse(List.of("a=c", "b=c")));
        assertEquals(Map.of("a", "b"), SchemaRenames.parse(List.of("a=b")));
    }

    @Test
    void everyReferenceAndMappingFollowsAndTheOrderIsKept() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree("""
                {"paths": {"/p": {"get": {"responses": {"200": {"content": {"application/json": {"schema":
                    {"$ref": "#/components/schemas/pet"}}}}}}}},
                 "webhooks": {"w": {"post": {"requestBody": {"content": {"application/json": {"schema":
                    {"$ref": "#/components/schemas/pet"}}}}}}},
                 "components": {"schemas": {
                    "A": {"type": "object"},
                    "pet": {"type": "object", "properties": {"name": {"type": "string"}}},
                    "Z": {"type": "object", "properties": {
                        "one": {"$ref": "#/components/schemas/pet"},
                        "name": {"$ref": "#/components/schemas/pet/properties/name"},
                        "other": {"$ref": "#/components/schemas/petstore"},
                        "any": {"oneOf": [{"$ref": "#/components/schemas/pet"}],
                                "discriminator": {"propertyName": "kind",
                                    "mapping": {"a": "pet", "b": "#/components/schemas/pet", "c": "petstore"}}}}}}}}
                """);
        List<String> log = SchemaRenames.apply(root, Map.of("pet", "Animal"));
        assertEquals(List.of("schemaRenames: renamed schema pet to Animal (7 references)"), log);
        List<String> names = new ArrayList<>();
        root.path("components").path("schemas").fieldNames().forEachRemaining(names::add);
        assertEquals(List.of("A", "Animal", "Z"), names);
        String json = mapper.writeValueAsString(root);
        assertFalse(json.contains("schemas/pet\""), json);
        assertTrue(json.contains("\"#/components/schemas/Animal/properties/name\""), json);
        assertTrue(json.contains("\"#/components/schemas/petstore\""), json);
        JsonNode mapping = root.at("/components/schemas/Z/properties/any/discriminator/mapping");
        assertEquals("Animal", mapping.get("a").asText());
        assertEquals("#/components/schemas/Animal", mapping.get("b").asText());
        assertEquals("petstore", mapping.get("c").asText());
    }

    @Test
    void twoSchemasMaySwapNames() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree("""
                {"components": {"schemas": {"a": {"type": "string"}, "b": {"$ref": "#/components/schemas/a"}}}}
                """);
        SchemaRenames.apply(root, new LinkedHashMap<>(Map.of("a", "b", "b", "a")));
        assertEquals("string", root.at("/components/schemas/b/type").asText());
        assertEquals("#/components/schemas/b", root.at("/components/schemas/a/$ref").asText());
    }
}
