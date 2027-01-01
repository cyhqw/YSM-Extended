package com.elfmcys.yesstevemodel.network;

import com.elfmcys.yesstevemodel.security.YSMByteBuf;

import java.util.HexFormat;
import java.util.UUID;

public record ModelCatalogEntry(UUID hash, String id, boolean authorized, boolean customSkin, int format,
                                String legacyFingerprint) {
    public static void write(YSMByteBuf buffer, long hashHigh, long hashLow, String id, boolean authorized,
                             boolean customSkin, int format) {
        buffer.writeVarLong(hashHigh);
        buffer.writeVarLong(hashLow);
        buffer.writeString(id);
        buffer.writeVarInt(authorized ? 1 : 0);
        buffer.writeVarInt(customSkin ? 1 : 0);
        buffer.writeVarInt(format);
    }

    public static ModelCatalogEntry read(YSMByteBuf buffer, boolean allowLegacyFingerprint) {
        UUID hash = new UUID(buffer.readVarLong(), buffer.readVarLong());
        String id = buffer.readString();
        String fingerprint = null;
        int flagsOffset = buffer.getOffset();
        int authorized = buffer.readVarInt();
        int customSkin = isFlag(authorized) ? buffer.readVarInt() : -1;
        if ((!isFlag(authorized) || !isFlag(customSkin)) && allowLegacyFingerprint
                && (id.length() == 32 || id.length() == 64) && id.chars().allMatch(HexFormat::isHexDigit)) {
            fingerprint = id;
            buffer.setOffset(flagsOffset);
            id = buffer.readString();
            authorized = buffer.readVarInt();
            customSkin = buffer.readVarInt();
        }
        if (!isFlag(authorized) || !isFlag(customSkin)) throw new IllegalArgumentException("Invalid model catalog flags");
        return new ModelCatalogEntry(hash, id, authorized == 1, customSkin == 1, buffer.readVarInt(), fingerprint);
    }

    private static boolean isFlag(int value) {
        return value == 0 || value == 1;
    }
}
