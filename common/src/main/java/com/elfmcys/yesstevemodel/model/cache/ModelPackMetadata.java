package com.elfmcys.yesstevemodel.model.cache;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Source pack metadata shared by local discovery and server distribution. */
public class ModelPackMetadata {
    public String folderPath;
    public byte[] iconData;
    public int iconWidth, iconHeight, iconFormat;
    public String name;
    public String description;
    public Map<String, Map<String, String>> lang;

    public static <T extends ModelPackMetadata> T read(Path directory, String folderPath, T pack) throws IOException {
        pack.folderPath = folderPath;
        String jsonString = Files.readString(directory.resolve("ysm-pack.json"), StandardCharsets.UTF_8);
        JsonObject json = JsonParser.parseString(jsonString).getAsJsonObject();
        if (json.has("name")) pack.name = json.get("name").getAsString();
        if (json.has("description")) pack.description = json.get("description").getAsString();
        if (json.has("lang") && json.get("lang").isJsonObject()) {
            pack.lang = new HashMap<>();
            for (Map.Entry<String, JsonElement> locale : json.getAsJsonObject("lang").entrySet()) {
                if (!locale.getValue().isJsonObject()) continue;
                Map<String, String> translations = new HashMap<>();
                for (Map.Entry<String, JsonElement> entry : locale.getValue().getAsJsonObject().entrySet()) {
                    translations.put(entry.getKey(), entry.getValue().getAsString());
                }
                pack.lang.put(locale.getKey(), translations);
            }
        }
        Path icon = directory.resolve("ysm-pack.png");
        if (Files.exists(icon)) {
            pack.iconData = Files.readAllBytes(icon);
            int[] dimensions = pngDimensions(pack.iconData);
            pack.iconWidth = dimensions[0];
            pack.iconHeight = dimensions[1];
            pack.iconFormat = 2;
        }
        return pack;
    }

    private static int[] pngDimensions(byte[] data) {
        if (data.length < 24 || (data[0] & 0xFF) != 0x89 || data[1] != 0x50
                || data[2] != 0x4E || data[3] != 0x47) return new int[]{0, 0};
        int width = ((data[16] & 0xFF) << 24) | ((data[17] & 0xFF) << 16)
                | ((data[18] & 0xFF) << 8) | (data[19] & 0xFF);
        int height = ((data[20] & 0xFF) << 24) | ((data[21] & 0xFF) << 16)
                | ((data[22] & 0xFF) << 8) | (data[23] & 0xFF);
        return new int[]{width, height};
    }
}
