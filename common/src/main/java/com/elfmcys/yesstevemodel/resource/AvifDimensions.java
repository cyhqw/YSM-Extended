package com.elfmcys.yesstevemodel.resource;

import java.awt.Dimension;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Reads the primary item's associated ispe property without decoding AV1 or allocating pixels. */
final class AvifDimensions {
    private AvifDimensions() {}

    static Dimension read(byte[] data) throws IOException {
        boolean avif = false;
        Box metadata = null;
        for (int position = 0; position < data.length;) {
            Box box = box(data, position, data.length);
            if (box.type == 0x66747970) { // ftyp
                if (box.end - box.start < 8) throw invalid();
                for (int brand = box.start; brand + 4 <= box.end; brand += 4) {
                    if (brand == box.start + 4) continue; // minor version
                    int value = integer(data, brand);
                    avif |= value == 0x61766966 || value == 0x61766973; // avif / avis
                }
            } else if (box.type == 0x6d657461) metadata = box; // meta
            position = box.end;
        }
        if (!avif || metadata == null || metadata.end - metadata.start < 4 || data[metadata.start] != 0) return null;

        long primary = -1;
        Box properties = null;
        for (int position = metadata.start + 4; position < metadata.end;) {
            Box child = box(data, position, metadata.end);
            if (child.type == 0x7069746d) { // pitm
                if (child.end - child.start < 6) throw invalid();
                int version = data[child.start] & 255;
                if (version > 1) return null;
                if (version == 1 && child.end - child.start < 8) throw invalid();
                primary = version == 0 ? unsignedShort(data, child.start + 4) : unsignedInt(data, child.start + 4);
            } else if (child.type == 0x69707270) properties = child; // iprp
            position = child.end;
        }
        if (primary < 0 || properties == null) return null;

        List<Dimension> sizes = new ArrayList<>();
        sizes.add(null); // property associations are one-based
        List<Box> associations = new ArrayList<>();
        for (int position = properties.start; position < properties.end;) {
            Box child = box(data, position, properties.end);
            if (child.type == 0x6970636f) { // ipco
                if (sizes.size() != 1) return null;
                for (int property = child.start; property < child.end;) {
                    Box value = box(data, property, child.end);
                    Dimension size = null;
                    if (value.type == 0x69737065) { // ispe
                        if (value.end - value.start < 12) throw invalid();
                        if (data[value.start] != 0) return null;
                        int width = integer(data, value.start + 4), height = integer(data, value.start + 8);
                        if (width <= 0 || height <= 0) throw invalid();
                        size = new Dimension(width, height);
                    }
                    sizes.add(size);
                    if (sizes.size() > 32768) return null;
                    property = value.end;
                }
            } else if (child.type == 0x69706d61) associations.add(child); // ipma
            position = child.end;
        }

        Dimension result = null;
        for (Box association : associations) {
            if (association.end - association.start < 8) throw invalid();
            int version = data[association.start] & 255;
            if (version > 1) return null;
            boolean wide = (integer(data, association.start) & 1) != 0;
            long count = unsignedInt(data, association.start + 4);
            int position = association.start + 8;
            for (long entry = 0; entry < count; entry++) {
                int idBytes = version == 0 ? 2 : 4;
                if (association.end - position < idBytes + 1) throw invalid();
                long id = version == 0 ? unsignedShort(data, position) : unsignedInt(data, position);
                position += idBytes;
                int propertyCount = data[position++] & 255;
                if (propertyCount * (wide ? 2 : 1) > association.end - position) throw invalid();
                for (int index = 0; index < propertyCount; index++) {
                    int property = wide ? unsignedShort(data, position) & 0x7fff : data[position] & 0x7f;
                    position += wide ? 2 : 1;
                    if (property >= sizes.size()) throw invalid();
                    if (id == primary && property != 0 && sizes.get(property) != null) {
                        Dimension size = sizes.get(property);
                        if (result != null && !result.equals(size)) return null;
                        result = size;
                    }
                }
            }
            if (position != association.end) throw invalid();
        }
        return result;
    }

    private static Box box(byte[] data, int position, int end) throws IOException {
        if (end - position < 8) throw invalid();
        long size = unsignedInt(data, position);
        int header = 8;
        if (size == 1) {
            if (end - position < 16) throw invalid();
            long high = unsignedInt(data, position + 8), low = unsignedInt(data, position + 12);
            if (high != 0) throw invalid(); // the entire source is a Java byte array
            size = low;
            header = 16;
        } else if (size == 0) size = end - position;
        if (size < header || size > end - position) throw invalid();
        return new Box(integer(data, position + 4), position + header, position + (int) size);
    }

    private static int integer(byte[] data, int offset) {
        return (data[offset] & 255) << 24 | (data[offset + 1] & 255) << 16
                | (data[offset + 2] & 255) << 8 | data[offset + 3] & 255;
    }

    private static long unsignedInt(byte[] data, int offset) { return Integer.toUnsignedLong(integer(data, offset)); }

    private static int unsignedShort(byte[] data, int offset) { return (data[offset] & 255) << 8 | data[offset + 1] & 255; }

    private static IOException invalid() { return new IOException("Invalid AVIF image metadata"); }

    private record Box(int type, int start, int end) {}
}
