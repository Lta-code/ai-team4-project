package io.github.ltacode.aichatbot.training;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class TrainingSourceTypeConverter implements AttributeConverter<TrainingSourceType, String> {
    @Override
    public String convertToDatabaseColumn(TrainingSourceType value) {
        if (value == null) return null;
        return switch (value) {
            case SYNTHETIC -> "synthetic";
            case PERMITTED_REAL -> "permitted_real";
        };
    }

    @Override
    public TrainingSourceType convertToEntityAttribute(String value) {
        if (value == null) return null;
        return switch (value) {
            case "synthetic" -> TrainingSourceType.SYNTHETIC;
            case "permitted_real" -> TrainingSourceType.PERMITTED_REAL;
            default -> throw new IllegalArgumentException("Unsupported TrainingSourceType database value");
        };
    }
}
