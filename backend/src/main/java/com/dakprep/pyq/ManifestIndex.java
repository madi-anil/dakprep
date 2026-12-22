package com.dakprep.pyq;

import com.dakprep.ingest.ManifestEntry;

import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Read-only lookup index built from {@code sources_manifest.csv} entries so policy validation
 * can verify manifest membership and text copy-test status without hitting the database.
 */
public final class ManifestIndex {

    private final Map<String, ManifestEntry> entriesByKey;

    public ManifestIndex(Collection<ManifestEntry> entries) {
        Map<String, ManifestEntry> map = new HashMap<>();
        if (entries != null) {
            for (ManifestEntry entry : entries) {
                if (entry == null) {
                    continue;
                }
                if (entry.fileName() != null && !entry.fileName().isBlank()) {
                    map.put(normalizeKey(entry.fileName()), entry);
                }
                if (entry.documentTitle() != null && !entry.documentTitle().isBlank()) {
                    map.putIfAbsent(normalizeKey(entry.documentTitle()), entry);
                }
            }
        }
        this.entriesByKey = Map.copyOf(map);
    }

    public static ManifestIndex of(Map<String, ManifestEntry> entriesByDocId) {
        Map<String, ManifestEntry> map = new HashMap<>();
        if (entriesByDocId != null) {
            for (Map.Entry<String, ManifestEntry> e : entriesByDocId.entrySet()) {
                if (e.getKey() != null && !e.getKey().isBlank() && e.getValue() != null) {
                    map.put(normalizeKey(e.getKey()), e.getValue());
                }
            }
        }
        return new ManifestIndex(map, true);
    }

    private ManifestIndex(Map<String, ManifestEntry> entriesByKey, boolean raw) {
        this.entriesByKey = Map.copyOf(entriesByKey);
    }

    public Optional<ManifestEntry> find(String officialDocId) {
        if (officialDocId == null || officialDocId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(entriesByKey.get(normalizeKey(officialDocId)));
    }

    public boolean contains(String officialDocId) {
        return find(officialDocId).isPresent();
    }

    public boolean hasPassedCopyTest(String officialDocId) {
        return find(officialDocId)
                .map(entry -> "YES".equalsIgnoreCase(
                        entry.textCopyTestPassed() == null ? "" : entry.textCopyTestPassed().trim()
                ))
                .orElse(false);
    }

    private static String normalizeKey(String raw) {
        return raw.trim().toLowerCase(Locale.ROOT);
    }
}
