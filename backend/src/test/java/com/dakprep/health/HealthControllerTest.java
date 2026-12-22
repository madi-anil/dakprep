package com.dakprep.health;

import com.dakprep.ai.AiProviderProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(HealthController.class)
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
    }

    @Test
    @SuppressWarnings("unchecked")
    void returnsUpWhenDatabaseAndPgVectorAreAvailable() throws Exception {
        when(jdbcTemplate.queryForObject("SELECT current_database()", String.class))
                .thenReturn("postprep");
        when(jdbcTemplate.query(anyString(), any(RowMapper.class)))
                .thenReturn(List.of("1.0.0"));

        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.database.status").value("UP"))
                .andExpect(jsonPath("$.database.name").value("postprep"))
                .andExpect(jsonPath("$.pgvector.status").value("UP"))
                .andExpect(jsonPath("$.pgvector.version").value("1.0.0"))
                .andExpect(jsonPath("$.aiProvider").value("gemini"));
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
                .andExpect(jsonPath("$.aiProvider").value("gemini"));
    }
}
