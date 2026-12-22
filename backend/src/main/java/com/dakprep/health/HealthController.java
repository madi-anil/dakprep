package com.dakprep.health;

import com.dakprep.ai.AiProviderProperties;
import com.dakprep.embedding.EmbeddingProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;
    private final AiProviderProperties aiProviderProperties;
    private final EmbeddingProperties embeddingProperties;
    private final String geminiChatModel;
    private final String ollamaChatModel;
    private final boolean geminiKeyConfigured;

    public HealthController(
            JdbcTemplate jdbcTemplate,
            AiProviderProperties aiProviderProperties,
            EmbeddingProperties embeddingProperties,
            @Value("${spring.ai.google.genai.chat.options.model:${GEMINI_CHAT_MODEL:gemini-3.5-flash-lite}}") String geminiChatModel,
            @Value("${spring.ai.ollama.chat.options.model:${OLLAMA_CHAT_MODEL:gemma3:4b}}") String ollamaChatModel,
            @Value("${GEMINI_API_KEY:}") String geminiApiKey
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.aiProviderProperties = aiProviderProperties;
        this.embeddingProperties = embeddingProperties;
        this.geminiChatModel = geminiChatModel;
        this.ollamaChatModel = ollamaChatModel;
        this.geminiKeyConfigured = geminiApiKey != null && !geminiApiKey.isBlank();
    }

    @GetMapping
    public ResponseEntity<HealthResponse> health() {
        HealthResponse.DatabaseHealth dbHealth;
        HealthResponse.PgVectorHealth vectorHealth;
        boolean healthy;

        try {
            String dbName = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
            dbHealth = new HealthResponse.DatabaseHealth("UP", dbName);

            List<String> versions = jdbcTemplate.query(
                    "SELECT extversion FROM pg_extension WHERE extname = 'vector'",
                    (rs, rowNum) -> rs.getString("extversion")
            );
            if (!versions.isEmpty()) {
                vectorHealth = new HealthResponse.PgVectorHealth("UP", versions.getFirst());
                healthy = true;
            } else {
                vectorHealth = new HealthResponse.PgVectorHealth("DOWN", null);
                healthy = false;
            }
        } catch (Exception ex) {
            dbHealth = new HealthResponse.DatabaseHealth("DOWN", null);
            vectorHealth = new HealthResponse.PgVectorHealth("DOWN", null);
            healthy = false;
        }

        String provider = aiProviderProperties.provider();
        String activeChatModel = resolveActiveChatModel(provider);

        HealthResponse response = new HealthResponse(
                healthy ? "UP" : "DOWN",
                dbHealth,
                vectorHealth,
                provider,
                activeChatModel,
                embeddingProperties.model(),
                embeddingProperties.modelVersion(),
                embeddingProperties.dimensions(),
                geminiKeyConfigured
        );
        return ResponseEntity
                .status(healthy ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .body(response);
    }

    private String resolveActiveChatModel(String provider) {
        if ("gemini".equalsIgnoreCase(provider)) {
            return geminiChatModel;
        }
        if ("ollama".equalsIgnoreCase(provider)) {
            return ollamaChatModel;
        }
        return "unconfigured";
    }
}
