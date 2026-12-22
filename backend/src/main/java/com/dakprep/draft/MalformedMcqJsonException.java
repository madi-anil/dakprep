package com.dakprep.draft;

/**
 * Thrown strictly when raw model output cannot be deserialized as valid JSON.
 * Distinguished from domain/citation validation failures so callers may retry JSON
 * formatting at most once without ever retrying groundedness or citation rejections.
 */
public class MalformedMcqJsonException extends IllegalStateException {

    public MalformedMcqJsonException(String message, Throwable cause) {
        super(message, cause);
    }
}
