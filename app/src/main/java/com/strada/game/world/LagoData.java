package com.strada.game.world;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Pure-Java parser for the lake-basin survey format (LAGO, from basin.js):
 *
 * <pre>
 *   uint32 magic 0x4f47414c ('LAGO'), uint32 tileCount
 *   per tile:
 *     int32 pole, uint32 partCount
 *     per part: uint32 vertexCount, uint32 indexCount
 *       int16 xyz[vertexCount][3]  (metres = value * 0.125)
 *       int8  normals[vertexCount][3]
 *       uint8 colours[vertexCount][4]
 *       uint16 indices[indexCount] (absolute within the part)
 * </pre>
 *
 * Tile world offset is (-2048, 0, -pole); this parser bakes it into the
 * output positions. Used for both lago.bin and promontorio.bin.
 */
public final class LagoData {
    private LagoData() {}

    public static final int MAGIC = 0x4f47414c;

    public static final class Tile {
        public int pole;
        public float[] positions; // world metres (offset baked in)
        public byte[] normals;    // int8 xyz per vertex
        public byte[] colours;    // uint8 rgba per vertex
        public int[] indices;

        public int vertexCount() { return positions.length / 3; }
    }

    public static Tile[] parse(byte[] bytes) throws IOException {
        if (bytes.length < 8) throw new IOException("Truncated LAGO data");
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (buf.getInt(0) != MAGIC) throw new IOException("Invalid LAGO magic");
        int count = buf.getInt(4);
        if (count <= 0 || count > 100000) throw new IOException("Invalid LAGO tile count");
        Tile[] tiles = new Tile[count];
        int offset = 8;
        for (int i = 0; i < count; i++) {
            if (offset + 8 > bytes.length) throw new IOException("Truncated LAGO tile header");
            Tile tile = new Tile();
            tile.pole = buf.getInt(offset);
            int parts = buf.getInt(offset + 4);
            offset += 8;
            if (parts <= 0 || parts > 100000) throw new IOException("Invalid LAGO part count");

            // First pass: sizes only.
            int totalVerts = 0;
            int totalIndices = 0;
            int scan = offset;
            for (int j = 0; j < parts; j++) {
                if (scan + 8 > bytes.length) throw new IOException("Truncated LAGO part header");
                int n = buf.getInt(scan);
                int k = buf.getInt(scan + 4);
                scan += 8;
                if (n <= 0 || k <= 0) throw new IOException("Invalid LAGO part sizes");
                totalVerts += n;
                totalIndices += k;
                scan += n * 6 + n * 3 + n * 4 + k * 2;
                if (scan > bytes.length) throw new IOException("Truncated LAGO part data");
            }

            tile.positions = new float[totalVerts * 3];
            tile.normals = new byte[totalVerts * 3];
            tile.colours = new byte[totalVerts * 4];
            tile.indices = new int[totalIndices];
            int vBase = 0;
            int iBase = 0;
            for (int j = 0; j < parts; j++) {
                int n = buf.getInt(offset);
                int k = buf.getInt(offset + 4);
                offset += 8;
                for (int vert = 0; vert < n; vert++) {
                    tile.positions[(vBase + vert) * 3] = buf.getShort(offset + vert * 6) * .125f - 2048f;
                    tile.positions[(vBase + vert) * 3 + 1] = buf.getShort(offset + vert * 6 + 2) * .125f;
                    tile.positions[(vBase + vert) * 3 + 2] = buf.getShort(offset + vert * 6 + 4) * .125f - tile.pole;
                }
                offset += n * 6;
                System.arraycopy(bytes, offset, tile.normals, vBase * 3, n * 3);
                offset += n * 3;
                System.arraycopy(bytes, offset, tile.colours, vBase * 4, n * 4);
                offset += n * 4;
                for (int f = 0; f < k; f++) {
                    tile.indices[iBase + f] = (buf.getShort(offset + f * 2) & 0xffff) + vBase;
                }
                offset += k * 2;
                vBase += n;
                iBase += k;
            }
            tiles[i] = tile;
        }
        if (offset != bytes.length) throw new IOException("LAGO trailing bytes");
        return tiles;
    }
}
