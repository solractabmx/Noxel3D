package com.noxel3d.engine.render;

import android.opengl.GLES30;

/** Owns one linked GL program. Create, use and release only on the GL thread. */
public final class ShaderProgram {

    private final int programId;
    private boolean released;

    public ShaderProgram(String vertexSrc, String fragmentSrc) {
        int vs = 0;
        int fs = 0;
        int linkedProgram = 0;
        try {
            vs = compile(GLES30.GL_VERTEX_SHADER, vertexSrc);
            fs = compile(GLES30.GL_FRAGMENT_SHADER, fragmentSrc);
            linkedProgram = GLES30.glCreateProgram();
            if (linkedProgram == 0) {
                throw new RuntimeException("Unable to create GL program");
            }
            GLES30.glAttachShader(linkedProgram, vs);
            GLES30.glAttachShader(linkedProgram, fs);
            GLES30.glLinkProgram(linkedProgram);

            int[] status = new int[1];
            GLES30.glGetProgramiv(linkedProgram, GLES30.GL_LINK_STATUS, status, 0);
            if (status[0] == 0) {
                throw new RuntimeException("Program link failed: "
                        + GLES30.glGetProgramInfoLog(linkedProgram));
            }
            programId = linkedProgram;
            linkedProgram = 0;
        } finally {
            if (vs != 0) GLES30.glDeleteShader(vs);
            if (fs != 0) GLES30.glDeleteShader(fs);
            if (linkedProgram != 0) GLES30.glDeleteProgram(linkedProgram);
        }
    }

    public void use() {
        if (!released && programId != 0) GLES30.glUseProgram(programId);
    }

    public int uniform(String name) {
        if (released || programId == 0) return -1;
        return GLES30.glGetUniformLocation(programId, name);
    }

    /** Deletes the GL program. Must be called while its EGL context is current. */
    public void release() {
        if (released) return;
        released = true;
        if (programId != 0) GLES30.glDeleteProgram(programId);
    }

    private static int compile(int type, String src) {
        int shader = GLES30.glCreateShader(type);
        if (shader == 0) throw new RuntimeException("Unable to create GL shader");
        try {
            GLES30.glShaderSource(shader, src);
            GLES30.glCompileShader(shader);
            int[] status = new int[1];
            GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0);
            if (status[0] == 0) {
                throw new RuntimeException("Shader compile failed: "
                        + GLES30.glGetShaderInfoLog(shader));
            }
            return shader;
        } catch (RuntimeException error) {
            GLES30.glDeleteShader(shader);
            throw error;
        }
    }
}
