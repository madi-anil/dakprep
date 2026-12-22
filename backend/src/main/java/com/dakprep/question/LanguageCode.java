package com.dakprep.question;

import java.util.Arrays;

public enum LanguageCode {
    EN("en"),
    HI("hi"),
    TE("te"),
    MR("mr");

    private final String code;

    LanguageCode(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public static LanguageCode fromCode(String code) {
        return Arrays.stream(values())
                .filter(lang -> lang.code.equalsIgnoreCase(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unsupported language code: " + code));
    }
}
