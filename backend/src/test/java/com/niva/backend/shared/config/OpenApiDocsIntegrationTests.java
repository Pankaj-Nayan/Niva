package com.niva.backend.shared.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.niva.backend.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** API docs are enabled in the test profile (as in dev) so the generated contract is verified. */
@IntegrationTest
class OpenApiDocsIntegrationTests {

	private static final Path COMMITTED = Path.of("../docs/api/openapi.json");

	@Autowired
	private MockMvc mvc;

	@Test
	void documentsBearerAuthAndMarksAuthEndpointsPublic() throws Exception {
		this.mvc.perform(get("/v3/api-docs"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.info.title").value("Niva API"))
			.andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
			.andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.security").isEmpty())
			.andExpect(jsonPath("$.paths['/api/v1/users/me'].get").exists());
	}

	/**
	 * The frontend's types are generated from the committed file. To update it, run this test with
	 * {@code -Dopenapi.update=true}.
	 */
	@Test
	void committedSpecificationIsCurrent() throws Exception {
		String json = this.mvc.perform(get("/v3/api-docs")).andReturn().getResponse().getContentAsString(UTF_8);
		JsonMapper mapper = JsonMapper.builder()
			.enable(SerializationFeature.INDENT_OUTPUT, SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
			.build();
		String current = mapper.writeValueAsString(mapper.readValue(json, Map.class)).replace("\r\n", "\n") + "\n";
		if (Boolean.getBoolean("openapi.update")) {
			Files.writeString(COMMITTED, current);
		}
		String committed = Files.readString(COMMITTED);
		if (!committed.equals(current)) { // also shows what differs where the test can't be run, such as in CI
			System.out.println(firstDifference(committed, current));
		}
		assertThat(committed.equals(current))
			.as("docs/api/openapi.json is outdated: run this test with -Dopenapi.update=true, then "
					+ "'npm run api:types' in frontend/")
			.isTrue();
	}

	private static String firstDifference(String committed, String current) {
		List<String> before = committed.lines().toList();
		List<String> after = current.lines().toList();
		int line = 0;
		while (line < Math.min(before.size(), after.size()) && before.get(line).equals(after.get(line))) {
			line++;
		}
		int from = Math.max(0, line - 3);
		return "openapi.json differs from line " + (line + 1) + "\n--- committed\n"
				+ String.join("\n", before.subList(from, Math.min(before.size(), line + 12))) + "\n+++ generated\n"
				+ String.join("\n", after.subList(from, Math.min(after.size(), line + 12)));
	}

}
