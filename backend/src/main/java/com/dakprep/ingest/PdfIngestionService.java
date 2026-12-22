package com.dakprep.ingest;

import com.dakprep.source.DocumentChunk;
import com.dakprep.source.DocumentChunkRepository;
import com.dakprep.source.SourceDocument;
import com.dakprep.source.SourceDocumentRepository;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
public class PdfIngestionService {

    private static final Logger log = LoggerFactory.getLogger(PdfIngestionService.class);

    public static final String ACTIVE_SOURCE_FILE = "cbs2026 Part-I.pdf";
    private static final Set<String> ALLOWED_SOURCE_FILES = Set.of(ACTIVE_SOURCE_FILE.toLowerCase(Locale.ROOT));

    private final SourceManifestReader manifestReader;
    private final PdfTextChunker chunker;
    private final SourceDocumentRepository sourceDocumentRepository;
    private final DocumentChunkRepository documentChunkRepository;
    private final JdbcTemplate jdbcTemplate;
    private final Path manifestPath;
    private final Path sourcesDir;

    public PdfIngestionService(
            SourceManifestReader manifestReader,
            PdfTextChunker chunker,
            SourceDocumentRepository sourceDocumentRepository,
            DocumentChunkRepository documentChunkRepository,
            @Value("${dakprep.ingest.manifest-path:}") String manifestPathOverride,
            @Value("${dakprep.ingest.sources-dir:}") String sourcesDirOverride
    ) {
        this(manifestReader, chunker, sourceDocumentRepository, documentChunkRepository, null, manifestPathOverride, sourcesDirOverride);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PdfIngestionService(
            SourceManifestReader manifestReader,
            PdfTextChunker chunker,
            SourceDocumentRepository sourceDocumentRepository,
            DocumentChunkRepository documentChunkRepository,
            JdbcTemplate jdbcTemplate,
            @Value("${dakprep.ingest.manifest-path:}") String manifestPathOverride,
            @Value("${dakprep.ingest.sources-dir:}") String sourcesDirOverride
    ) {
        this.manifestReader = manifestReader;
        this.chunker = chunker;
        this.sourceDocumentRepository = sourceDocumentRepository;
        this.documentChunkRepository = documentChunkRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.manifestPath = resolvePath(manifestPathOverride, Path.of("../sources_manifest.csv"), Path.of("sources_manifest.csv"));
        this.sourcesDir = resolvePath(sourcesDirOverride, Path.of("../sources"), Path.of("sources"));
    }

    @Transactional
    public IngestionResult ingest(String requestedFileName) throws IOException {
        String fileName = (requestedFileName == null || requestedFileName.isBlank())
                ? ACTIVE_SOURCE_FILE
                : requestedFileName.trim();

        if (!ALLOWED_SOURCE_FILES.contains(fileName.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException(
                    "Source file '" + fileName + "' is not allowed for Phase 2 ingestion. "
                            + "Only '" + ACTIVE_SOURCE_FILE + "' may be ingested."
            );
        }

        if (!Files.exists(manifestPath)) {
            throw new IllegalStateException("sources_manifest.csv not found at " + manifestPath.toAbsolutePath());
        }

        ManifestEntry entry = manifestReader.findByFileName(manifestPath, fileName)
                .orElseThrow(() -> new IllegalArgumentException("Source not listed in sources_manifest.csv: " + fileName));

        Path pdfPath = sourcesDir.resolve(entry.fileName()).normalize();
        if (!pdfPath.startsWith(sourcesDir.normalize())) {
            throw new IllegalArgumentException("Invalid source file path: " + entry.fileName());
        }
        if (!Files.exists(pdfPath)) {
            throw new IllegalStateException("PDF file not found at " + pdfPath.toAbsolutePath());
        }

        String actualSha256 = computeFileSha256(pdfPath);
        if (!actualSha256.equalsIgnoreCase(entry.sha256Hash())) {
            throw new IllegalStateException(
                    "SHA-256 mismatch for " + entry.fileName()
                            + ": expected " + entry.sha256Hash() + " but computed " + actualSha256
            );
        }

        Optional<SourceDocument> existing = sourceDocumentRepository.findBySha256Hash(actualSha256);
        if (existing.isPresent()) {
            SourceDocument source = existing.get();
            long existingChunks = documentChunkRepository.countBySourceId(source.getId());
            int totalPages = countPdfPages(pdfPath);
            log.info("Skipping already ingested source '{}' (sourceId={}, chunks={})",
                    source.getFileName(), source.getId(), existingChunks);
            return new IngestionResult(
                    true,
                    source.getFileName(),
                    source.getDocumentTitle(),
                    source.getSha256Hash(),
                    source.getId(),
                    totalPages,
                    -1,
                    existingChunks,
                    "Skipped: source with matching SHA-256 is already ingested."
            );
        }

        List<PdfTextChunker.PageText> pages = extractPages(pdfPath);
        int pagesWithText = (int) pages.stream().filter(p -> p.text() != null && !p.text().isBlank()).count();
        if (pagesWithText == 0) {
            throw new IllegalStateException(
                    "Extracted zero text pages from " + entry.fileName() + " (PDF may be scanned/image-only)."
            );
        }

        List<PdfTextChunker.ChunkDraft> drafts = chunker.chunk(pages);
        SourceDocument savedSource = sourceDocumentRepository.save(new SourceDocument(
                entry.fileName(),
                entry.documentTitle(),
                entry.officialUrl(),
                entry.issueDate(),
                entry.docVersion(),
                actualSha256
        ));

        List<DocumentChunk> chunks = new ArrayList<>(drafts.size());
        for (PdfTextChunker.ChunkDraft draft : drafts) {
            chunks.add(new DocumentChunk(
                    savedSource,
                    draft.chunkIndex(),
                    draft.pageNumber(),
                    draft.clauseRef(),
                    draft.content(),
                    draft.chunkHash()
            ));
        }
        documentChunkRepository.saveAll(chunks);

        log.info("Ingested '{}' (sourceId={}, pages={}, pagesWithText={}, chunks={})",
                savedSource.getFileName(), savedSource.getId(), pages.size(), pagesWithText, chunks.size());

        return new IngestionResult(
                false,
                savedSource.getFileName(),
                savedSource.getDocumentTitle(),
                savedSource.getSha256Hash(),
                savedSource.getId(),
                pages.size(),
                pagesWithText,
                chunks.size(),
                "Ingested successfully."
        );
    }

    public record ClauseRefRefreshResult(
            String fileName,
            Long sourceId,
            int totalChunksChecked,
            int clauseRefsUpdated,
            int chunkHashMismatches
    ) {
    }

    /**
     * Re-computes tightened clause_ref metadata from the source PDF without altering chunk content
     * or re-embedding rows whose chunk_hash is unchanged.
     */
    @Transactional
    public ClauseRefRefreshResult refreshClauseRefs(String requestedFileName) throws IOException {
        if (jdbcTemplate == null) {
            throw new IllegalStateException("JdbcTemplate is required for refreshClauseRefs");
        }
        String fileName = (requestedFileName == null || requestedFileName.isBlank())
                ? ACTIVE_SOURCE_FILE
                : requestedFileName.trim();
        if (!ALLOWED_SOURCE_FILES.contains(fileName.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Source file '" + fileName + "' is not allowed.");
        }
        ManifestEntry entry = manifestReader.findByFileName(manifestPath, fileName)
                .orElseThrow(() -> new IllegalArgumentException("Source not listed in sources_manifest.csv: " + fileName));
        Path pdfPath = sourcesDir.resolve(entry.fileName()).normalize();
        String actualSha256 = computeFileSha256(pdfPath);
        if (!actualSha256.equalsIgnoreCase(entry.sha256Hash())) {
            throw new IllegalStateException("SHA-256 mismatch for " + entry.fileName());
        }
        SourceDocument source = sourceDocumentRepository.findBySha256Hash(actualSha256)
                .orElseThrow(() -> new IllegalStateException("Source not ingested yet: " + entry.fileName()));

        List<PdfTextChunker.ChunkDraft> drafts = chunker.chunk(extractPages(pdfPath));
        List<DocumentChunk> existing = documentChunkRepository.findBySourceIdOrderByChunkIndexAsc(source.getId());
        if (drafts.size() != existing.size()) {
            throw new IllegalStateException(
                    "Chunk count mismatch (recomputed=" + drafts.size() + ", stored=" + existing.size() + "); refusing partial refresh"
            );
        }

        int updated = 0;
        int mismatches = 0;
        for (int i = 0; i < drafts.size(); i++) {
            PdfTextChunker.ChunkDraft draft = drafts.get(i);
            DocumentChunk stored = existing.get(i);
            if (!draft.chunkHash().equalsIgnoreCase(stored.getChunkHash())) {
                mismatches++;
                continue;
            }
            String oldRef = stored.getClauseRef();
            String newRef = draft.clauseRef();
            boolean changed = (oldRef == null && newRef != null)
                    || (oldRef != null && !oldRef.equals(newRef));
            if (changed) {
                jdbcTemplate.update("UPDATE chunks SET clause_ref = ? WHERE id = ?", newRef, stored.getId());
                updated++;
            }
        }
        log.info("Refreshed clause_ref for '{}' (checked={}, updated={}, hashMismatches={})",
                fileName, drafts.size(), updated, mismatches);
        return new ClauseRefRefreshResult(fileName, source.getId(), drafts.size(), updated, mismatches);
    }

    private List<PdfTextChunker.PageText> extractPages(Path pdfPath) throws IOException {
        List<PdfTextChunker.PageText> pages = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(pdfPath.toFile())) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            int totalPages = document.getNumberOfPages();
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                stripper.setStartPage(pageNum);
                stripper.setEndPage(pageNum);
                String text = stripper.getText(document);
                pages.add(new PdfTextChunker.PageText(pageNum, text));
            }
        }
        return pages;
    }

    private int countPdfPages(Path pdfPath) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdfPath.toFile())) {
            return document.getNumberOfPages();
        }
    }

    public static String computeFileSha256(Path filePath) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            try (InputStream in = Files.newInputStream(filePath)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    md.update(buffer, 0, read);
                }
            }
            return HexFormat.of().formatHex(md.digest()).toUpperCase(Locale.ROOT);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    private static Path resolvePath(String override, Path primary, Path fallback) {
        if (override != null && !override.isBlank()) {
            return Path.of(override.trim());
        }
        return Files.exists(primary) ? primary : fallback;
    }
}
