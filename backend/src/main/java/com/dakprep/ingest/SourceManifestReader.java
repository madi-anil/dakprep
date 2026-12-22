package com.dakprep.ingest;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Component
public class SourceManifestReader {

    private static final DateTimeFormatter MANIFEST_DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ROOT);

    public List<ManifestEntry> readAll(Path manifestPath) throws IOException {
        List<String> lines = readLinesUtf8WithCp1252Fallback(manifestPath);
        List<ManifestEntry> entries = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty()) {
                continue;
            }
            List<String> cols = parseCsvLine(lines.get(i));
            if (cols.size() < 6) {
                throw new IllegalArgumentException("Invalid manifest row at line " + (i + 1) + ": expected at least 6 columns");
            }
            String issueDateRaw = cols.get(3).trim();
            LocalDate issueDate = issueDateRaw.isEmpty() ? null : LocalDate.parse(issueDateRaw, MANIFEST_DATE);
            String docVersionRaw = cols.get(4).trim();
            String docVersion = docVersionRaw.isEmpty() ? null : docVersionRaw;
            String copyTest = cols.size() > 6 ? cols.get(6).trim() : "";
            String notes = cols.size() > 7 ? cols.get(7).trim() : "";

            entries.add(new ManifestEntry(
                    cols.get(0).trim(),
                    cols.get(1).trim(),
                    cols.get(2).trim(),
                    issueDate,
                    docVersion,
                    cols.get(5).trim().toUpperCase(Locale.ROOT),
                    copyTest,
                    notes
            ));
        }
        return entries;
    }

    public Optional<ManifestEntry> findByFileName(Path manifestPath, String fileName) throws IOException {
        return readAll(manifestPath).stream()
                .filter(entry -> entry.fileName().equalsIgnoreCase(fileName.trim()))
                .findFirst();
    }

    private static List<String> readLinesUtf8WithCp1252Fallback(Path manifestPath) throws IOException {
        try {
            return Files.readAllLines(manifestPath, StandardCharsets.UTF_8);
        } catch (MalformedInputException ex) {
            return Files.readAllLines(manifestPath, Charset.forName("windows-1252"));
        }
    }

    static List<String> parseCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuotes = true;
                } else if (ch == ',') {
                    fields.add(current.toString());
                    current.setLength(0);
                } else {
                    current.append(ch);
                }
            }
        }
        fields.add(current.toString());
        return fields;
    }
}
