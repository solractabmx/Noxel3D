package com.noxel3d.engine.render;

import android.opengl.GLES30;

public final class ShaderProgram {

    private final int programId;

    public ShaderProgram(String vertexSrc, String fragmentSrc) {
        int vs = compile(GLES30.GL_VERTEX_SHADER, vertexSrc);
        int fs = compile(GLES30.GL_FRAGMENT_SHADER, fragmentSrc);
        programId = GLES30.glCreateProgram();
        GLES30.glAttachShader(programId, vs);
        GLES30.glAttachShader(programId, fs);
        GLES30.glLinkProgram(programId);

        int[] status = new int[1];
        GLES30.glGetProgramiv(programId, GLES30.GL_LINK_STATUS, status, 0);
        if (status[0] == 0) {
            throw new RuntimeException("Program link failed: " + GLES30.glGetProgramInfoLog(programId));
        }
        GLES30.glDeleteShader(vs);
        GLES30.glDeleteShader(fs);
    }

    public void use() {
        GLES30.glUseProgram(programId);
    }

    public int uniform(String name) {
        return GLES30.glGetUniformLocation(programId, name);
    }

    private static int compile(int type, String src) {
        int shader = GLES30.glCreateShader(type);
        GLES30.glShaderSource(shader, src);
        GLES30.glCompileShader(shader);
        int[] status = new int[1];
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0);
        if (status[0] == 0) {
            String log = GLES30.glGetShaderInfoLog(shader);
            GLES30.glDeleteShader(shader);
            throw new RuntimeException("Shader compile failed: " + log);
        }
        return shader;
    }
}
