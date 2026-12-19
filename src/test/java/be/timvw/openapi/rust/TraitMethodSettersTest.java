package be.timvw.openapi.rust;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.DefaultGenerator;
import org.openapitools.codegen.config.CodegenConfigurator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A field named like a std trait method ({@code add}) gives the bon builder a setter clippy's
 * {@code should_implement_trait} flags; the model allows the lint, the others do not.
 */
class TraitMethodSettersTest {

    private static final String SPEC = "src/test/resources/trait_method_setters.yaml";

    private static void generate(Path dir, Map<String, Object> options) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("packageName", "trait_method_setters");
        props.putAll(options);
        new DefaultGenerator().opts(new CodegenConfigurator()
                .setGeneratorName(TimvwRustCodegen.GENERATOR_NAME)
                .setInputSpec(SPEC)
                .setOutputDir(dir.toString())
                .setAdditionalProperties(props)
                .toClientOptInput()).generate();
    }

    @Test
    void aModelWithATraitNamedSetterAllowsTheLint(@TempDir Path out) throws IOException {
        generate(out, Map.of());
        String update = Files.readString(out.resolve("src/models/incremental_tool_update_param.rs"));
        assertTrue(update.contains("#[allow(clippy::should_implement_trait)]\n#[derive("), update);
        String plain = Files.readString(out.resolve("src/models/plain.rs"));
        assertFalse(plain.contains("should_implement_trait"), plain);
    }

    @Test
    void withoutBuildersThereIsNoSetterToAllow(@TempDir Path out) throws IOException {
        generate(out, Map.of(TimvwRustCodegen.BON_BUILDERS, "false"));
        String update = Files.readString(out.resolve("src/models/incremental_tool_update_param.rs"));
        assertFalse(update.contains("should_implement_trait"), update);
    }

    /** clippy -D warnings passes on the generated crate. Needs cargo. */
    @Test
    void clippyPasses(@TempDir Path out) throws IOException, InterruptedException {
        generate(out, Map.of());
        Assumptions.assumeTrue(cargo(out, 30, "--version") != null, "no cargo");
        String clippy = cargo(out, 900, "clippy", "--all-targets", "--", "-D", "warnings");
        assertNotNull(clippy, "cargo did not finish");

        assertTrue(clippy.contains("Finished") && !clippy.contains("error:") && !clippy.contains("error["), clippy);
    }

    /** What cargo printed, or {@code null} when it cannot run or does not finish in time. */
    private static String cargo(Path dir, long seconds, String... arguments) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of("cargo"));
        command.addAll(List.of(arguments));
        Path log = Files.createTempFile("cargo", ".log");
        Process process;
        try {
            process = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true)
                    .redirectOutput(log.toFile()).start();
        } catch (IOException e) {
            return null;
        }
        if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            return null;
        }
        String output = Files.readString(log);
        Files.delete(log);
        return output;
    }
}
