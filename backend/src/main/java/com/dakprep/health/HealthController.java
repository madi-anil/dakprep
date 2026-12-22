package com.dakprep.health;

import com.dakprep.ai.AiProviderProperties;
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

    public HealthController(JdbcTemplate jdbcTemplate, AiProviderProperties aiProviderProperties) {
        this.jdbcTemplate = jdbcTemplate;
        this.aiProviderProperties = aiProviderProperties;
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

        HealthResponse response = new HealthResponse(
                healthy ? "UP" : "DOWN",
                dbHealth,
                vectorHealth,
                aiProviderProperties.provider()
        );
        return ResponseEntity
                .status(healthy ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .body(response);
    }
}
