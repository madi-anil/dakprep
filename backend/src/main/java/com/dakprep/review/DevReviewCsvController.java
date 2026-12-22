package com.dakprep.review;

import com.dakprep.question.QuestionStatus;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Profile("!prod")
@RestController
@RequestMapping("/api/dev/review")
public class DevReviewCsvController {

    private final CheckerCsvService csvService;

    public DevReviewCsvController(CheckerCsvService csvService) {
        this.csvService = csvService;
    }

    @GetMapping(value = "/export-csv", produces = "text/csv;charset=UTF-8")
    public ResponseEntity<byte[]> exportCsv(@RequestParam(required = false) QuestionStatus status) {
        String csv = csvService.exportDraftsCsv(status);
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"checker_review_export.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(bytes);
    }

    @PostMapping(value = "/import-csv", consumes = {"text/csv", MediaType.TEXT_PLAIN_VALUE})
    public CsvImportResult importRawCsv(@RequestBody String csvContent) {
        return csvService.importCsv(csvContent);
    }

    @PostMapping(value = "/import-csv", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CsvImportResult importMultipartCsv(@RequestParam("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded CSV file must not be empty");
        }
        return csvService.importCsv(new String(file.getBytes(), StandardCharsets.UTF_8));
    }
}
