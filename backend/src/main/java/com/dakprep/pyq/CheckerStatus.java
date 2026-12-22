package com.dakprep.pyq;

public enum CheckerStatus {
    QUARANTINED,
    NEEDS_RULE_RECHECK,
    LOW_OCR_HOLD,
    MISSING_SOURCE_HOLD,
    READY_FOR_OFFICIAL_DRAFTING,
    DRAFT,
    APPROVED,
    VERIFIED,
    REJECTED
}
