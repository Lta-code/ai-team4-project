package io.github.ltacode.aichatbot.slot;

import java.util.Map;

/** Catalog values shared by extraction and lookup validation. */
public final class CatalogVocabulary {
    static final Map<String, String> ACCESSORIES = Map.of(
            "chuột", "Chuột", "bàn phím", "Bàn phím", "bộ sạc", "Bộ sạc", "hub", "Hub");
    static final Map<String, String> CONNECTIONS = Map.of(
            "bluetooth", "Bluetooth", "usb có dây", "USB có dây", "usb-c sang hdmi", "USB-C sang HDMI");

    private CatalogVocabulary() { }

    public static boolean supportsAccessoryType(String value) {
        return ACCESSORIES.containsValue(value);
    }

    public static boolean supportsConnection(String value) {
        return CONNECTIONS.containsValue(value);
    }
}
