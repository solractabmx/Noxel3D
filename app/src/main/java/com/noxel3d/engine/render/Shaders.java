package com.noxel3d.engine.render;

import com.noxel3d.world.BlockType;

/** GLSL ES 3.00 sources. */
public final class Shaders {

    private Shaders() {}

    public static final String VERTEX =
            "#version 300 es\n" +
            "layout(location=0) in vec3 aPos;\n" +
            "layout(location=1) in vec3 aNormal;\n" +
            "layout(location=2) in vec2 aUv;\n" +
            "layout(location=3) in float aTileU;\n" +
            "uniform mat4 uMvp;\n" +
            "out vec2 vLocalUv;\n" +
            "out float vTileU;\n" +
            "out float vDist;\n" +
            "out vec3 vNormal;\n" +
            "const float TILE_W = " + (1.0 / BlockType.ATLAS_TILES) + ";\n" +
            "const float INSET_U = 0.5 / " + TextureAtlas.WIDTH + ".0;\n" +
            "const float INSET_V = 0.5 / 16.0;\n" +
            "void main() {\n" +
            "  gl_Position = uMvp * vec4(aPos, 1.0);\n" +
            "  vDist = gl_Position.w;\n" +
            "  vNormal = aNormal;\n" +
            "  vLocalUv = aUv;\n" +
            "  vTileU = aTileU;\n" +
            "}\n";

    public static final String FRAGMENT =
            "#version 300 es\n" +
            "precision mediump float;\n" +
            "in vec2 vLocalUv;\n" +
            "in float vTileU;\n" +
            "in float vDist;\n" +
            "uniform vec3 uSky;\n" +
            "uniform vec2 uFogRange;\n" +
            "in vec3 vNormal;\n" +
            "uniform sampler2D uAtlas;\n" +
            "uniform vec3 uTint;\n" +
            "uniform float uLighting;\n" +
            "out vec4 outColor;\n" +
            "const float TILE_W = " + (1.0 / BlockType.ATLAS_TILES) + ";\n" +
            "const float INSET_U = 0.5 / " + TextureAtlas.WIDTH + ".0;\n" +
            "const float INSET_V = 0.5 / 16.0;\n" +
            "void main() {\n" +
            "  vec2 repeatedUv = fract(vLocalUv);\n" +
            "  vec2 atlasUv = vec2(vTileU + INSET_U + repeatedUv.x * (TILE_W - 2.0 * INSET_U), INSET_V + repeatedUv.y * (1.0 - 2.0 * INSET_V));\n" +
            "  vec4 tex = texture(uAtlas, atlasUv);\n" +
            "  if (tex.a < 0.5) discard;\n" +
            "  vec3 light = normalize(vec3(0.4, 1.0, 0.3));\n" +
            "  float diff = max(dot(normalize(vNormal), light), 0.0);\n" +
            "  float shade = uLighting > 0.5 ? 0.55 + 0.45 * diff : 0.8;\n" +
            "  vec3 col = tex.rgb * shade * uTint;\n" +
            "  float fog = clamp((vDist - uFogRange.x) / max(1.0, uFogRange.y - uFogRange.x), 0.0, 1.0);\n" +
            "  outColor = vec4(mix(col, uSky, fog), 1.0);\n" +
            "}\n";

    public static final String WATER_VERTEX =
            "#version 300 es\n" +
            "layout(location=0) in vec3 aPos;\n" +
            "layout(location=1) in vec3 aNormal;\n" +
            "layout(location=2) in vec2 aUv;\n" +
            "layout(location=3) in float aTileU;\n" +
            "uniform mat4 uMvp;\n" +
            "uniform float uTime;\n" +
            "uniform float uWaveHeight;\n" +
            "uniform float uWaveLength;\n" +
            "uniform float uWaveSpeed;\n" +
            "out vec2 vUv;\n" +
            "out float vDist;\n" +
            "out vec3 vNormal;\n" +
            "out vec3 vWorld;\n" +
            "const float TILE_W = " + (1.0 / BlockType.ATLAS_TILES) + ";\n" +
            "const float INSET_U = 0.5 / " + TextureAtlas.WIDTH + ".0;\n" +
            "const float INSET_V = 0.5 / 16.0;\n" +
            "void main() {\n" +
            "  vec3 p = aPos;\n" +
            "  if (aNormal.y > 0.5 || fract(p.y) > 0.01) {\n" +
            "    float k = 6.2831853 / uWaveLength;\n" +
            "    p.y += uWaveHeight * 0.5 * (sin(p.x * k + uTime * uWaveSpeed) + sin(p.z * k * 0.8 - uTime * uWaveSpeed * 0.7));\n" +
            "  }\n" +
            "  gl_Position = uMvp * vec4(p, 1.0);\n" +
            "  vDist = gl_Position.w;\n" +
            "  vNormal = aNormal;\n" +
            "  vWorld = p;\n" +
            "  vUv = vec2(aTileU + INSET_U + clamp(aUv.x, 0.0, 1.0) * (TILE_W - 2.0 * INSET_U),\n" +
            "             INSET_V + clamp(aUv.y, 0.0, 1.0) * (1.0 - 2.0 * INSET_V));\n" +
            "}\n";

    public static final String WATER_FRAGMENT =
            "#version 300 es\n" +
            "precision mediump float;\n" +
            "in vec2 vUv;\n" +
            "in float vDist;\n" +
            "in vec3 vNormal;\n" +
            "in vec3 vWorld;\n" +
            "uniform sampler2D uAtlas;\n" +
            "uniform vec3 uSky;\n" +
            "uniform vec2 uFogRange;\n" +
            "uniform vec3 uWaterTint;\n" +
            "uniform vec3 uLight;\n" +
            "uniform float uTopAlpha;\n" +
            "uniform float uSideAlpha;\n" +
            "uniform float uSpecular;\n" +
            "uniform float uTime;\n" +
            "uniform float uWaveSpeed;\n" +
            "out vec4 outColor;\n" +
            "void main() {\n" +
            "  vec4 tex = texture(uAtlas, vUv);\n" +
            "  vec3 n = normalize(vNormal);\n" +
            "  float diff = max(dot(n, normalize(uLight)), 0.0);\n" +
            "  vec3 col = tex.rgb * uWaterTint * (0.6 + 0.4 * diff);\n" +
            "  float ripple = sin(vWorld.x * 3.1 + uTime * uWaveSpeed) * sin(vWorld.z * 2.7 - uTime * uWaveSpeed * 0.8);\n" +
            "  float glint = pow(max(ripple, 0.0), 8.0) * uSpecular * step(0.5, n.y);\n" +
            "  col += glint;\n" +
            "  float fog = clamp((vDist - uFogRange.x) / max(1.0, uFogRange.y - uFogRange.x), 0.0, 1.0);\n" +
            "  float a = n.y > 0.5 ? uTopAlpha : uSideAlpha;\n" +
            "  outColor = vec4(mix(col, uSky, fog), a);\n" +
            "}\n";

    /** Basic water, no animation: used if the animated water shader cannot be built. */
    public static final String WATER_BASIC_FRAGMENT =
            "#version 300 es\n" +
            "precision mediump float;\n" +
            "in vec2 vUv;\n" +
            "in float vDist;\n" +
            "in vec3 vNormal;\n" +
            "uniform sampler2D uAtlas;\n" +
            "uniform vec3 uSky;\n" +
            "uniform vec2 uFogRange;\n" +
            "uniform vec3 uWaterTint;\n" +
            "uniform vec3 uLight;\n" +
            "uniform float uTopAlpha;\n" +
            "uniform float uSideAlpha;\n" +
            "out vec4 outColor;\n" +
            "void main() {\n" +
            "  vec4 tex = texture(uAtlas, vUv);\n" +
            "  float diff = max(dot(normalize(vNormal), normalize(uLight)), 0.0);\n" +
            "  vec3 col = tex.rgb * uWaterTint * (0.6 + 0.4 * diff);\n" +
            "  float fog = clamp((vDist - uFogRange.x) / max(1.0, uFogRange.y - uFogRange.x), 0.0, 1.0);\n" +
            "  float a = vNormal.y > 0.5 ? uTopAlpha : uSideAlpha;\n" +
            "  outColor = vec4(mix(col, uSky, fog), a);\n" +
            "}\n";

    /** Flat vertex-colored shading, used for the player's hand. */
    public static final String SOLID_VERTEX =
            "#version 300 es\n" +
            "layout(location=0) in vec3 aPos;\n" +
            "layout(location=1) in vec3 aNormal;\n" +
            "layout(location=2) in vec3 aColor;\n" +
            "uniform mat4 uMvp;\n" +
            "out vec3 vColor;\n" +
            "out vec3 vNormal;\n" +
            "void main() {\n" +
            "  gl_Position = uMvp * vec4(aPos, 1.0);\n" +
            "  vColor = aColor;\n" +
            "  vNormal = aNormal;\n" +
            "}\n";

    public static final String SOLID_FRAGMENT =
            "#version 300 es\n" +
            "precision mediump float;\n" +
            "in vec3 vColor;\n" +
            "in vec3 vNormal;\n" +
            "out vec4 outColor;\n" +
            "void main() {\n" +
            "  vec3 light = normalize(vec3(0.4, 1.0, 0.3));\n" +
            "  float diff = max(dot(normalize(vNormal), light), 0.0);\n" +
            "  outColor = vec4(vColor * (0.6 + 0.4 * diff), 1.0);\n" +
            "}\n";

    /** Sun: a flat disc that always faces the camera. */
    public static final String SUN_VERTEX =
            "#version 300 es\n" +
            "layout(location=0) in vec3 aPos;\n" +
            "layout(location=1) in vec2 aUv;\n" +
            "uniform mat4 uMvp;\n" +
            "out vec2 vUv;\n" +
            "void main() {\n" +
            "  gl_Position = uMvp * vec4(aPos, 1.0);\n" +
            "  vUv = aUv;\n" +
            "}\n";

    public static final String SUN_FRAGMENT =
            "#version 300 es\n" +
            "precision mediump float;\n" +
            "in vec2 vUv;\n" +
            "uniform float uAlpha;\n" +
            "out vec4 outColor;\n" +
            "void main() {\n" +
            "  float d = length(vUv);\n" +
            "  float core = smoothstep(0.55, 0.45, d);\n" +
            "  float glow = smoothstep(1.0, 0.45, d) * 0.45;\n" +
            "  float a = clamp(core + glow, 0.0, 1.0);\n" +
            "  vec3 col = mix(vec3(1.0, 0.82, 0.35), vec3(1.0, 0.98, 0.85), core);\n" +
            "  outColor = vec4(col, a * uAlpha);\n" +
            "}\n";
}
