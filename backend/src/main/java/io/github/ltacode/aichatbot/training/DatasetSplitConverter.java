package io.github.ltacode.aichatbot.training;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class DatasetSplitConverter implements AttributeConverter<DatasetSplit, String> {
    @Override
    public String convertToDatabaseColumn(DatasetSplit value) {
        if (value == null) return null;
        return switch (value) {
            case TRAIN -> "train";
            case VAL -> "val";
            case TEST -> "test";
        };
    }

    @Override
    public DatasetSplit convertToEntityAttribute(String value) {
        if (value == null) return null;
        return switch (value) {
            case "train" -> DatasetSplit.TRAIN;
            case "val" -> DatasetSplit.VAL;
            case "test" -> DatasetSplit.TEST;
            default -> throw new IllegalArgumentException("Unsupported DatasetSplit database value");
        };
    }
}
