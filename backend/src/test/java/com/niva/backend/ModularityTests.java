package com.niva.backend;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Fails the build if a module reaches into another module's internals, depends on a module not
 * listed in its {@code allowedDependencies}, or modules form a cycle.
 */
class ModularityTests {

	private final ApplicationModules modules = ApplicationModules.of(NivaBackendApplication.class);

	@Test
	void verifyModuleBoundaries() {
		this.modules.verify();
	}

	@Test
	void allPlannedModulesAreDetected() {
		assertThat(this.modules.stream().map(ApplicationModule::getIdentifier).map(Object::toString))
			.containsExactlyInAnyOrder("shared", "identity", "hospital", "department", "doctor", "patient", "knowledge",
					"appointment", "receptionist", "notification", "demo", "audit", "medicine", "blood", "devtools");
	}

	/**
	 * {@code docs/modules} holds the generated module diagrams and descriptions. To update them, run
	 * this test with {@code -Dmodulith.update=true}.
	 */
	@Test
	void committedModuleDocumentationIsCurrent() throws IOException {
		Path committed = Path.of("../docs/modules");
		Path generated = Path.of("target/spring-modulith-docs");
		write(generated);
		if (Boolean.getBoolean("modulith.update")) {
			write(committed);
		}
		assertThat(contents(committed)).as("docs/modules is outdated: run this test with -Dmodulith.update=true")
			.isEqualTo(contents(generated));
	}

	private void write(Path folder) {
		new Documenter(this.modules, Documenter.Options.defaults().withOutputFolder(folder.toString())).writeDocumentation();
	}

	private static Map<String, String> contents(Path folder) throws IOException {
		Map<String, String> contents = new TreeMap<>();
		try (Stream<Path> files = Files.list(folder)) {
			files.filter(file -> file.toString().matches(".*\\.(adoc|puml)")).forEach(file -> {
				try {
					contents.put(file.getFileName().toString(), Files.readString(file).replace("\r\n", "\n"));
				}
				catch (IOException ex) {
					throw new UncheckedIOException(ex);
				}
			});
		}
		return contents;
	}

}
