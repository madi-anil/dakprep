package com.dakprep.health;

public record HealthResponse(
        String status,
        DatabaseHealth database,
        PgVectorHealth pgvector,
        String aiProvider
) {
    public record DatabaseHealth(String status, String name) {
    }

    public record PgVectorHealth(String status, String version) {
    }
}
