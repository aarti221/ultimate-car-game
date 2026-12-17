package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderProgram;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Crinale distant ridge: the raw int16 elevation grid from crinale.bin
 * (2719 rows × 24 lateral offsets, metres = value/32) placed on the route
 * survey via sidePoint, exactly as crinale.js builds it. Drawn with the
 * terrain program (fields/schist slope blend) over a window around the
 * player using the survey's index ordering.
 */
public final class CrinaleSystem {
    private static final String TAG = "StradaCrinale";
    private static final double PITCH = 10;
    private static final double LO = -1590;
    private static final double[] OFFSETS = {
        -182, -150.5, -121, -97, -79.7, -59.7, -46.6, -32, -20.64, -11.02, -4.54,
        4.54, 11.02, 16.58, 25.9, 32, 46.6, 66, 88, 121, 167, 202, 331, 468,
    };
    private static final int COLS = OFFSETS.length;
    private static final int ROWS = (int) (1 + (Route.LENGTH + 3180) / PITCH);
    private static final int STEP = (COLS - 1) * 6;

    private Mesh mesh;

    public void init(AssetManager assets) {
        if (mesh != null) mesh.dispose();
        short[] elevations;
        try (InputStream in = assets.open("models/crinale.bin")) {
            byte[] bytes = in.readAllBytes();
            ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            elevations = new short[bytes.length / 2];
            for (int i = 0; i < elevations.length; i++) elevations[i] = buf.getShort(i * 2);
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Crinale unavailable", e);
            return;
        }
        if (elevations.length != ROWS * COLS) {
            Log.e(TAG, "Crinale grid mismatch: " + elevations.length + " != " + (ROWS * COLS));
            return;
        }

        int total = ROWS * COLS;
        float[] positions = new float[total * 3];
        double[] scratch = new double[3];
        int k = 0;
        for (int row = 0; row < ROWS; row++) {
            double d = LO + row * PITCH;
            for (double offset : OFFSETS) {
                Route.sidePoint(d, offset, 0, scratch);
                positions[k * 3] = (float) scratch[0];
                positions[k * 3 + 1] = elevations[k] / 32f;
                positions[k * 3 + 2] = (float) scratch[2];
                k++;
            }
        }
        int[] indices = new int[(ROWS - 1) * STEP];
        int j = 0;
        for (int i = 1; i < ROWS; i++) {
            for (int c = 1; c < COLS; c++) {
                int a = i * COLS + c - COLS - 1;
                indices[j++] = a;
                indices[j++] = a + 1;
                indices[j++] = a + COLS - 1;
                indices[j++] = a + 1;
                indices[j++] = a + COLS;
                indices[j++] = a + COLS - 1;
            }
        }
        float[] normals = computeNormals(positions, indices);
        float[] verts = new float[total * 11];
        for (int i = 0; i < total; i++) {
            int v = i * 11;
            float x = positions[i * 3], y = positions[i * 3 + 1], z = positions[i * 3 + 2];
            verts[v] = x;
            verts[v + 1] = y;
            verts[v + 2] = z;
            verts[v + 3] = normals[i * 3];
            verts[v + 4] = normals[i * 3 + 1];
            verts[v + 5] = normals[i * 3 + 2];
            float slope = 1 - normals[i * 3 + 1];
            // Green-brown lowland tint toward grey shale on steep faces.
            verts[v + 6] = .30f + slope * .25f;
            verts[v + 7] = .33f + slope * .18f;
            verts[v + 8] = .20f + slope * .22f;
            verts[v + 9] = x * .045f;
            verts[v + 10] = z * .045f;
        }
        mesh = new Mesh(verts, indices, new int[]{0, 1, 2, 3}, new int[]{3, 3, 3, 2});
        Log.i(TAG, "Loaded crinale grid " + ROWS + "x" + COLS);
    }

    private static float[] computeNormals(float[] positions, int[] indices) {
        float[] normals = new float[positions.length];
        for (int f = 0; f < indices.length; f += 3) {
            int a = indices[f] * 3, b = indices[f + 1] * 3, c = indices[f + 2] * 3;
            double ux = positions[b] - positions[a];
            double uy = positions[b + 1] - positions[a + 1];
            double uz = positions[b + 2] - positions[a + 2];
            double vx = positions[c] - positions[a];
            double vy = positions[c + 1] - positions[a + 1];
            double vz = positions[c + 2] - positions[a + 2];
            double nx = uy * vz - uz * vy;
            double ny = uz * vx - ux * vz;
            double nz = ux * vy - uy * vx;
            normals[a] += (float) nx; normals[a + 1] += (float) ny; normals[a + 2] += (float) nz;
            normals[b] += (float) nx; normals[b + 1] += (float) ny; normals[b + 2] += (float) nz;
            normals[c] += (float) nx; normals[c + 1] += (float) ny; normals[c + 2] += (float) nz;
        }
        for (int i = 0; i < normals.length; i += 3) {
            double len = Math.sqrt(normals[i] * normals[i] + normals[i + 1] * normals[i + 1]
                    + normals[i + 2] * normals[i + 2]);
            if (len < 1e-9) {
                normals[i + 1] = 1;
            } else {
                normals[i] /= (float) len;
                normals[i + 1] /= (float) len;
                normals[i + 2] /= (float) len;
                if (normals[i + 1] < 0) {
                    normals[i] = -normals[i];
                    normals[i + 1] = -normals[i + 1];
                    normals[i + 2] = -normals[i + 2];
                }
            }
        }
        return normals;
    }

    public void draw(ShaderProgram terrainProgram, boolean textured, int ground, int rock,
                     float[] viewProjection, float[] eye,
                     com.strada.game.graphics.LightingSystem light, double focusD) {
        if (mesh == null || terrainProgram == null) return;
        terrainProgram.use();
        terrainProgram.setFloat("uUnlit", 0f);
        terrainProgram.setMatrix4("uMVP", viewProjection);
        terrainProgram.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        terrainProgram.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        terrainProgram.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        terrainProgram.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        terrainProgram.setFloat("uFogStart", light.fogStart);
        terrainProgram.setFloat("uFogEnd", light.fogEnd);
        terrainProgram.setVec3("uEye", eye[0], eye[1], eye[2]);
        if (textured) {
            terrainProgram.setInt("uGround", 0);
            terrainProgram.setInt("uRock", 1);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, ground);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE1);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, rock);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
        }
        int startRow = (int) Math.max(0, Math.floor((focusD - 800 - LO) / PITCH));
        int endRow = (int) Math.min(ROWS - 1, Math.ceil((focusD + 2800 - LO) / PITCH));
        if (endRow > startRow) {
            mesh.drawRange(startRow * STEP, (endRow - startRow) * STEP);
        }
        if (textured) {
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE1);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
        }
    }

    public void dispose() {
        if (mesh != null) mesh.dispose();
        mesh = null;
    }
}
