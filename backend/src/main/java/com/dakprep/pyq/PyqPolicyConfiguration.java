package com.dakprep.pyq;

import com.dakprep.ingest.ManifestEntry;
import com.dakprep.ingest.SourceManifestReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Exposes {@link ManifestIndex} and {@link PyqIngestionPolicyValidator} as Spring beans backed by
 * {@code sources_manifest.csv} so verification paths enforce policy rules at runtime.
 */
@Configuration
public class PyqPolicyConfiguration {

    private static final Logger log = LoggerFactory.getLogger(PyqPolicyConfiguration.class);

    @Bean
    public ManifestIndex manifestIndex(
            SourceManifestReader manifestReader,
            @Value("${dakprep.ingest.manifest-path:}") String manifestPathOverride
    ) throws IOException {
        Path manifestPath = resolveManifestPath(manifestPathOverride);
        if (!Files.exists(manifestPath)) {
            log.warn("sources_manifest.csv not found at {}; initializing empty ManifestIndex (fail-closed).",
                    manifestPath.toAbsolutePath());
            return new ManifestIndex(List.of());
        }
        List<ManifestEntry> entries = manifestReader.readAll(manifestPath);
        log.info("Loaded {} manifest entries into ManifestIndex from {}", entries.size(), manifestPath);
        return new ManifestIndex(entries);
    }

    @Bean
    public PyqIngestionPolicyValidator pyqIngestionPolicyValidator(ManifestIndex manifestIndex) {
        return new PyqIngestionPolicyValidator(manifestIndex);
    }

    private static Path resolveManifestPath(String override) {
        if (override != null && !override.isBlank()) {
            return Path.of(override.trim());
        }
        Path parent = Path.of("../sources_manifest.csv");
        return Files.exists(parent) ? parent : Path.of("sources_manifest.csv");
    }
}
