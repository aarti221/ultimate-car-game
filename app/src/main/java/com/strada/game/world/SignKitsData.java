package com.strada.game.world;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Parser for the sign kit geometry binary (sign-kits.js, generated from
 * Segnali.blend): per kind (chevron/warning/speed/distance/tunnel/
 * direction/post/base) the sheet width/height/corner radius, the
 * near/far index split point, and quadruples of (x, y, z, material
 * code) in 0.1 mm units with uint32 indices.
 */
public final class SignKitsData {
    private SignKitsData() {}

    public static final class Kit {
        public String name;
        public float w, h, r;
        public int far;          // first index of the detail (far) range
        public float[] verts;    // 4 per vertex: x, y, z, code (0.1 mm units)
        public int[] indices;

        public int vertexCount() { return verts.length / 4; }
    }

    public static Map<String, Kit> parse(byte[] bytes) throws IOException {
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < 4) throw new IOException("Truncated signkits");
        int count = buf.getInt(0);
        if (count <= 0 || count > 64) throw new IOException("Invalid signkit count " + count);
        int cursor = 4;
        Map<String, Kit> out = new LinkedHashMap<>();
        for (int k = 0; k < count; k++) {
            if (cursor + 1 > bytes.length) throw new IOException("Truncated signkit name");
            int nameLen = bytes[cursor++] & 0xff;
            if (cursor + nameLen + 20 > bytes.length) throw new IOException("Truncated signkit header");
            Kit kit = new Kit();
            kit.name = new String(bytes, cursor, nameLen, StandardCharsets.UTF_8);
            cursor += nameLen;
            kit.w = buf.getFloat(cursor);
            kit.h = buf.getFloat(cursor + 4);
            kit.r = buf.getFloat(cursor + 8);
            kit.far = buf.getInt(cursor + 12);
            int vFloats = buf.getInt(cursor + 16);
            cursor += 20;
            if (vFloats <= 0 || vFloats % 4 != 0
                    || cursor + (long) vFloats * 4 + 4 > bytes.length) {
                throw new IOException("Invalid signkit verts " + kit.name);
            }
            kit.verts = new float[vFloats];
            for (int i = 0; i < vFloats; i++) kit.verts[i] = buf.getFloat(cursor + i * 4);
            cursor += vFloats * 4;
            int ni = buf.getInt(cursor);
            cursor += 4;
            if (ni < 0 || cursor + (long) ni * 4 > bytes.length) {
                throw new IOException("Invalid signkit indices " + kit.name);
            }
            kit.indices = new int[ni];
            for (int i = 0; i < ni; i++) {
                int v = buf.getInt(cursor + i * 4);
                if (v < 0 || v >= kit.vertexCount()) {
                    throw new IOException("Signkit index out of range " + kit.name);
                }
                kit.indices[i] = v;
            }
            cursor += ni * 4;
            out.put(kit.name, kit);
        }
        if (cursor != bytes.length) throw new IOException("Incomplete signkits archive");
        return out;
    }
}
