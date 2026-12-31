package com.elfmcys.yesstevemodel.model.cache;

import com.elfmcys.yesstevemodel.resource.YSMBinaryDeserializer;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.security.YsmCrypt;

/** Cache payloads carry a normalized footer, distinct from the standalone .ysm footer. */
public final class CachedModelReader {
    private CachedModelReader() { }

    public static RawYsmModel read(YsmCrypt.CachePayload payload) throws Exception {
        byte[] data = payload.data();
        return read(data, 0, data.length, payload.formatVersion());
    }

    /** The reader copies all resource bytes and strings before the caller releases its buffer. */
    static RawYsmModel read(byte[] data, int offset, int length, int format) throws Exception {
        java.util.Objects.checkFromIndexSize(offset, length, data.length);
        try (YSMBinaryDeserializer reader = new YSMBinaryDeserializer(data, format)) {
            reader.getReader().getRawBuf().setIndex(offset, offset + length);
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
