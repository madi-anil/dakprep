package com.dakprep.ingest;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Map;

/**
 * Dev-only ingestion trigger for Phase 2 walking skeleton.
 * Only permits cbs2026 Part-I.pdf and validates SHA-256 against sources_manifest.csv.
 */
@Profile("!prod")
@RestController
@RequestMapping("/api/dev/ingest")
public class DevIngestController {

    private final PdfIngestionService ingestionService;

    public DevIngestController(PdfIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @PostMapping
    public ResponseEntity<?> ingest(
            @RequestParam(name = "fileName", defaultValue = PdfIngestionService.ACTIVE_SOURCE_FILE) String fileName
    ) {
        try {
            IngestionResult result = ingestionService.ingest(fileName);
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (IllegalStateException ex) {
            return ResponseEntity.unprocessableEntity().body(Map.of("error", ex.getMessage()));
        } catch (IOException ex) {
            return ResponseEntity.internalServerError().body(Map.of("error", "Failed to read PDF or manifest: " + ex.getMessage()));
        }
    }

    @PostMapping("/refresh-clause-refs")
    public ResponseEntity<?> refreshClauseRefs(
            @RequestParam(name = "fileName", defaultValue = PdfIngestionService.ACTIVE_SOURCE_FILE) String fileName
    ) {
        try {
            return ResponseEntity.ok(ingestionService.refreshClauseRefs(fileName));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (IllegalStateException ex) {
            return ResponseEntity.unprocessableEntity().body(Map.of("error", ex.getMessage()));
        } catch (IOException ex) {
            return ResponseEntity.internalServerError().body(Map.of("error", "Failed to read PDF or manifest: " + ex.getMessage()));
        }
    }
}
