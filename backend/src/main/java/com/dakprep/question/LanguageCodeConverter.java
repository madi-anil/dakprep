package com.dakprep.question;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class LanguageCodeConverter implements AttributeConverter<LanguageCode, String> {

    @Override
    public String convertToDatabaseColumn(LanguageCode attribute) {
        return attribute == null ? null : attribute.getCode();
    }

    @Override
    public LanguageCode convertToEntityAttribute(String dbData) {
        return dbData == null ? null : LanguageCode.fromCode(dbData);
    }
}
