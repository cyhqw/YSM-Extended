package com.elfmcys.yesstevemodel.model.cache;

import com.elfmcys.yesstevemodel.resource.YSMBinaryDeserializer;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.security.YsmCrypt;

/** Cache payloads carry a normalized footer, distinct from the standalone .ysm footer. */
public final class CachedModelReader {
    private CachedModelReader() { }

    public static RawYsmModel read(YsmCrypt.CachePayload payload) throws Exception {
        if (payload.preprocessed() != null) return payload.preprocessed().runtime();
        try (YSMBinaryDeserializer reader = new YSMBinaryDeserializer(payload.data(), payload.formatVersion())) {
            RawYsmModel raw = reader.deserializeKeepOpen();
            var buffer = reader.getReader();
            raw.footer.version = buffer.readVarInt();
            raw.footer.unkInt1 = buffer.readVarInt();
            if (raw.footer.unkInt1 != 0) raw.footer.rand = buffer.readString();
            raw.footer.time = buffer.readVarLong();
            if (raw.footer.unkInt1 != 0) {
                raw.footer.extra = buffer.readString();
                raw.footer.unkInt2 = buffer.readVarInt();
            }
            return raw;
        }
    }
}
