package com.dakprep.health;

import com.dakprep.ai.AiProviderProperties;
import com.dakprep.embedding.EmbeddingProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(HealthController.class)
@TestPropertySource(properties = {
        "GEMINI_API_KEY=test-do-not-leak-secret-value-99999",
        "spring.ai.google.genai.chat.options.model=gemini-3.5-flash-lite",
        "spring.ai.ollama.chat.options.model=gemma3:4b"
})
class HealthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JdbcTemplate jdbcTemplate;

    @TestConfiguration
    @EnableConfigurationProperties
    static class TestConfig {
        @Bean
        AiProviderProperties aiProviderProperties() {
            return new AiProviderProperties("gemini");
        }

        @Bean
        EmbeddingProperties embeddingProperties() {
            return new EmbeddingProperties("gemini-embedding-001", "v1", 768, 50);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void returnsUpWithExistingAndNonSecretModelFieldsAndNoSecretLeaks() throws Exception {
        when(jdbcTemplate.queryForObject("SELECT current_database()", String.class))
                .thenReturn("postprep");
        when(jdbcTemplate.query(anyString(), any(RowMapper.class)))
                .thenReturn(List.of("1.0.0"));

        String body = mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.database.status").value("UP"))
                .andExpect(jsonPath("$.database.name").value("postprep"))
                .andExpect(jsonPath("$.pgvector.status").value("UP"))
                .andExpect(jsonPath("$.pgvector.version").value("1.0.0"))
                .andExpect(jsonPath("$.aiProvider").value("gemini"))
                .andExpect(jsonPath("$.chatModel").value("gemini-3.5-flash-lite"))
                .andExpect(jsonPath("$.embeddingModel").value("gemini-embedding-001"))
                .andExpect(jsonPath("$.embeddingModelVersion").value("v1"))
                .andExpect(jsonPath("$.embeddingDimensions").value(768))
                .andExpect(jsonPath("$.geminiKeyConfigured").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(body)
                .doesNotContain("test-do-not-leak-secret-value-99999")
                .doesNotContain("test-do-not-leak")
                .doesNotContain("geminiApiKey")
                .doesNotContain("GEMINI_API_KEY");
    }

    @Test
    void returnsServiceUnavailableWhenDatabaseFails() throws Exception {
        when(jdbcTemplate.queryForObject("SELECT current_database()", String.class))
                .thenThrow(new DataAccessResourceFailureException("connection refused"));

        mockMvc.perform(get("/api/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"))
                .andExpect(jsonPath("$.database.status").value("DOWN"))
                .andExpect(jsonPath("$.pgvector.status").value("DOWN"))
                .andExpect(jsonPath("$.aiProvider").value("gemini"))
                .andExpect(jsonPath("$.chatModel").value("gemini-3.5-flash-lite"))
                .andExpect(jsonPath("$.embeddingModel").value("gemini-embedding-001"))
                .andExpect(jsonPath("$.embeddingModelVersion").value("v1"))
                .andExpect(jsonPath("$.embeddingDimensions").value(768))
                .andExpect(jsonPath("$.geminiKeyConfigured").value(true));
    }
}
