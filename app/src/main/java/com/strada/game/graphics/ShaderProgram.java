package com.strada.game.graphics;

import android.opengl.GLES30;
import android.util.Log;

import java.util.HashMap;
import java.util.Map;

/** Compiles, links and caches a GLSL ES 3.0 program and its uniform locations. */
public final class ShaderProgram {
    private static final String TAG = "StradaShader";
    private final int id;
    private final Map<String, Integer> uniforms = new HashMap<>();

    public ShaderProgram(String vertex, String fragment) {
        int vs = compile(GLES30.GL_VERTEX_SHADER, vertex);
        int fs = compile(GLES30.GL_FRAGMENT_SHADER, fragment);
        id = GLES30.glCreateProgram();
        GLES30.glAttachShader(id, vs);
        GLES30.glAttachShader(id, fs);
        GLES30.glLinkProgram(id);
        int[] status = new int[1];
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, status, 0);
        if (status[0] == 0) {
            String log = GLES30.glGetProgramInfoLog(id);
            GLES30.glDeleteProgram(id);
            throw new IllegalStateException("Shader link failed: " + log);
        }
        GLES30.glDeleteShader(vs);
        GLES30.glDeleteShader(fs);
    }

    private static int compile(int type, String source) {
        int shader = GLES30.glCreateShader(type);
        GLES30.glShaderSource(shader, source);
        GLES30.glCompileShader(shader);
        int[] status = new int[1];
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0);
        if (status[0] == 0) {
            String log = GLES30.glGetShaderInfoLog(shader);
            GLES30.glDeleteShader(shader);
            throw new IllegalStateException("Shader compile failed: " + log);
        }
        return shader;
    }

    public void use() { GLES30.glUseProgram(id); }

    public int uniform(String name) {
        return uniforms.computeIfAbsent(name, n -> GLES30.glGetUniformLocation(id, n));
    }

    public void setMatrix4(String name, float[] m) {
        GLES30.glUniformMatrix4fv(uniform(name), 1, false, m, 0);
    }

    /** Sets an array of mat4 uniforms (count matrices, 16 floats each). */
    public void setMatrix4Array(String name, float[] values, int count) {
        GLES30.glUniformMatrix4fv(uniform(name), count, false, values, 0);
    }

    public void setMatrix3(String name, float[] m) {
        GLES30.glUniformMatrix3fv(uniform(name), 1, false, m, 0);
    }

    public void setVec2(String name, float x, float y) { GLES30.glUniform2f(uniform(name), x, y); }

    /** Sets a vec4 array uniform from flat xyzw quadruples. */
    public void setVec4Array(String name, float[] values, int count) {
        GLES30.glUniform4fv(uniform(name), count, values, 0);
    }

    /** Sets a vec3 array uniform from flat xyz triples. */
    public void setVec3Array(String name, float[] values, int count) {
        GLES30.glUniform3fv(uniform(name), count, values, 0);
    }

    public void setVec3(String name, float x, float y, float z) {
        GLES30.glUniform3f(uniform(name), x, y, z);
    }

    public void setVec4(String name, float x, float y, float z, float w) {
        GLES30.glUniform4f(uniform(name), x, y, z, w);
    }

    public void setFloat(String name, float v) { GLES30.glUniform1f(uniform(name), v); }
    public void setInt(String name, int v) { GLES30.glUniform1i(uniform(name), v); }

    public void dispose() {
        Log.d(TAG, "deleting program " + id);
        GLES30.glDeleteProgram(id);
    }
}
