package com.dakprep.embedding;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "dakprep.embedding")
public record EmbeddingProperties(
        String model,
        String modelVersion,
        int dimensions,
        int batchSize
) {
}
