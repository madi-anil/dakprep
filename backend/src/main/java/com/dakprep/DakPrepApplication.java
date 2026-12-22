package com.dakprep;

import com.dakprep.ai.AiProviderProperties;
import com.dakprep.embedding.EmbeddingProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

import java.util.TimeZone;

@SpringBootApplication
@EnableConfigurationProperties({AiProviderProperties.class, EmbeddingProperties.class})
public class DakPrepApplication {

    public static void main(String[] args) {
        // Avoid legacy JVM timezone IDs (e.g., Asia/Calcutta on Windows) rejected by Debian 13 Postgres.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(DakPrepApplication.class, args);
    }
}
