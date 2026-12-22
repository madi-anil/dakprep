package com.dakprep.draft;

import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Profile("!prod")
@RestController
@RequestMapping("/api/dev/questions")
public class DevMcqDraftController {

    private final McqDraftService draftService;

    public DevMcqDraftController(McqDraftService draftService) {
        this.draftService = draftService;
    }

    @PostMapping("/draft")
    public ResponseEntity<DraftMcqResponse> draft(@Valid @RequestBody DraftMcqRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(draftService.generateDraft(request));
    }
}
