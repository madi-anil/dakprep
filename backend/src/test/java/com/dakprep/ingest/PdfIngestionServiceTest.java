package com.dakprep.ingest;

import com.dakprep.source.DocumentChunkRepository;
import com.dakprep.source.SourceDocument;
import com.dakprep.source.SourceDocumentRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PdfIngestionServiceTest {

    @Mock
    private SourceDocumentRepository sourceDocumentRepository;

    @Mock
    private DocumentChunkRepository documentChunkRepository;

    @TempDir
    Path tempDir;

    @Test
    void rejectsPoGuideHistoricalPdf() {
        PdfIngestionService service = new PdfIngestionService(
                new SourceManifestReader(),
                new PdfTextChunker(),
                sourceDocumentRepository,
                documentChunkRepository,
                tempDir.resolve("sources_manifest.csv").toString(),
                tempDir.toString()
        );

        assertThatThrownBy(() -> service.ingest("po guide 1.pdf"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed for Phase 2 ingestion");
        verifyNoInteractions(sourceDocumentRepository, documentChunkRepository);
    }

    @Test
    void rejectsWhenFileSha256DoesNotMatchManifest() throws IOException {
        Path pdf = tempDir.resolve(PdfIngestionService.ACTIVE_SOURCE_FILE);
        Files.writeString(pdf, "tampered content", StandardCharsets.UTF_8);

        Path manifest = tempDir.resolve("sources_manifest.csv");
        Files.writeString(manifest, """
                file_name,document_title,official_url,issue_date,doc_version,sha256_hash,text_copy_test_passed,notes
                cbs2026 Part-I.pdf,"POSB CBS Manual, 2026 Part-I",https://www.indiapost.gov.in/documents/guidelines,17-11-2026,,0000000000000000000000000000000000000000000000000000000000000000,yes,test
                """, StandardCharsets.UTF_8);

        PdfIngestionService service = new PdfIngestionService(
                new SourceManifestReader(),
                new PdfTextChunker(),
                sourceDocumentRepository,
                documentChunkRepository,
                manifest.toString(),
                tempDir.toString()
        );

        assertThatThrownBy(() -> service.ingest(PdfIngestionService.ACTIVE_SOURCE_FILE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SHA-256 mismatch");
        verifyNoInteractions(sourceDocumentRepository, documentChunkRepository);
    }

    @Test
    void skipsAlreadyIngestedSourceIdempotently() throws IOException {
        Path pdf = tempDir.resolve(PdfIngestionService.ACTIVE_SOURCE_FILE);
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage());
            doc.save(pdf.toFile());
        }
        String hash = PdfIngestionService.computeFileSha256(pdf);

        Path manifest = tempDir.resolve("sources_manifest.csv");
        Files.writeString(manifest,
                "file_name,document_title,official_url,issue_date,doc_version,sha256_hash,text_copy_test_passed,notes\n"
                        + "cbs2026 Part-I.pdf,\"POSB CBS Manual, 2026 Part-I\",https://www.indiapost.gov.in/documents/guidelines,17-11-2026,,"
                        + hash + ",yes,test\n",
                StandardCharsets.UTF_8);

        SourceDocument existing = new SourceDocument(
                "cbs2026 Part-I.pdf",
                "POSB CBS Manual, 2026 Part-I",
                "https://www.indiapost.gov.in/documents/guidelines",
                LocalDate.of(2026, 11, 17),
                null,
                hash
        );
        when(sourceDocumentRepository.findBySha256Hash(hash)).thenReturn(Optional.of(existing));
        when(documentChunkRepository.countBySourceId(null)).thenReturn(42L);

        PdfIngestionService service = new PdfIngestionService(
                new SourceManifestReader(),
                new PdfTextChunker(),
                sourceDocumentRepository,
                documentChunkRepository,
                manifest.toString(),
                tempDir.toString()
        );

        IngestionResult result = service.ingest(PdfIngestionService.ACTIVE_SOURCE_FILE);
        assertThat(result.skipped()).isTrue();
        assertThat(result.totalPages()).isEqualTo(1);
        assertThat(result.totalChunks()).isEqualTo(42L);
    }
}
