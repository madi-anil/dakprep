package com.dakprep.ingest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class SourceManifestReaderTest {

    @TempDir
    Path tempDir;

    @Test
    void parsesQuotedTitleWithCommaAndEmptyVersion() throws IOException {
        Path manifest = tempDir.resolve("sources_manifest.csv");
        Files.writeString(manifest, """
                file_name,document_title,official_url,issue_date,doc_version,sha256_hash,text_copy_test_passed,notes
                cbs2026 Part-I.pdf,"POSB CBS Manual, 2026 Part-I",https://www.indiapost.gov.in/documents/guidelines,17-11-2026,,14291118696898EA338FAE8E2D20F526DCED319AF3E38464CA766314620BD246,PENDING_COPY_TEST,Active
                """, StandardCharsets.UTF_8);

        SourceManifestReader reader = new SourceManifestReader();
        Optional<ManifestEntry> found = reader.findByFileName(manifest, "cbs2026 Part-I.pdf");

        assertThat(found).isPresent();
        ManifestEntry entry = found.get();
        assertThat(entry.documentTitle()).isEqualTo("POSB CBS Manual, 2026 Part-I");
        assertThat(entry.issueDate()).isEqualTo(LocalDate.of(2026, 11, 17));
        assertThat(entry.docVersion()).isNull();
        assertThat(entry.sha256Hash()).isEqualTo("14291118696898EA338FAE8E2D20F526DCED319AF3E38464CA766314620BD246");
    }
}
