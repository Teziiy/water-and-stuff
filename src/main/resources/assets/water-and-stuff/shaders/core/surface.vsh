#version 330
#extension GL_ARB_separate_shader_objects : require

#include <water-and-stuff:waves.glsl>
#include <water-and-stuff:beach.glsl>

uniform sampler2D RippleTex;
uniform sampler2D SurfaceTex;
uniform sampler2D OceanTex;

layout(location = 0) in ivec3 CellPos;
layout(location = 1) in uvec4 CellInfo; // face, touching-solid bits, kind
layout(location = 2) in vec4 Heights;
layout(location = 3) in vec4 Tint0;
layout(location = 4) in vec4 Tint1;
layout(location = 5) in vec4 Tint2;
layout(location = 6) in vec4 Tint3;
layout(location = 7) in vec4 BlockLight;
layout(location = 8) in vec4 FlowA;
layout(location = 9) in vec4 FlowB;
layout(location = 10) in vec4 Turbulence;
layout(location = 11) in vec4 Ocean;
layout(location = 12) in vec4 Openness;

layout(location = 0) out vec3 relPos;
layout(location = 1) out vec4 tintSky;
layout(location = 2) out vec4 misc;    // block light, turbulence, openness, how open the surface is
layout(location = 3) out vec4 flowCell; // flow xz, position inside the block xz
layout(location = 4) flat out uvec4 info;
layout(location = 5) out vec4 lifted; // how far the waves raised this point, how free the waves are here, share of ocean biome, lift by another mod's waves

float bilerp(vec4 c, vec2 g) {
    return mix(mix(c.x, c.y, g.x), mix(c.z, c.w, g.x), g.y);
}

vec3 place(uint face, vec2 g) {
    float h = bilerp(Heights, g);
    if (face <= 1u) return vec3(g.x, h, g.y);
    if (face == 2u) return vec3(g.x, h, 0.001);
    if (face == 3u) return vec3(g.x, h, 0.999);
    if (face == 4u) return vec3(0.001, h, g.x);
    return vec3(0.999, h, g.x);
}

/** Waves settle around the camera, boats and swimmers. The game itself knows only a flat sea, and nobody should be buried in it. */
float freedom(vec3 pos) {
    float f = clamp(length(pos) * 0.17, 0.05, 1.0);
    for (int i = 0; i < 8; i++) {
        if (Calm[i].w <= 0.0) break;
        f = min(f, mix(1.0, mix(0.06, 1.0, smoothstep(Calm[i].z, Calm[i].z + 9.0, length(pos.xz - Calm[i].xy))), Calm[i].w));
    }
    return f;
}

void main() {
    int level = gl_VertexIndex >> 10;
    vec2 grid = vec2(gl_VertexIndex & 15, (gl_VertexIndex & 1023) >> 4) / float(1 << level);
    uint face = CellInfo.x;
    vec3 origin = vec3(CellPos - CameraBlockPos) + CameraOffset;

    // Slide fine-grid points onto the next coarser grid as distance grows. By the time a neighbouring section uses the
    // coarser grid, both have identical edge points, so there is never a crack.
    const float START[4] = float[4](0.0, 42.0, 17.0, 5.0);
    const float END[4] = float[4](0.0, 63.0, 27.5, 9.8);
    for (int l = level; l > 0; l--) {
        float t = smoothstep(START[l], END[l], length(origin + place(face, grid)));
        float coarse = float(1 << (l - 1));
        grid = mix(grid, floor(grid * coarse + 0.01) / coarse, t);
        if (t < 1.0) break;
    }

    vec3 local = place(face, grid);
    vec3 pos = origin + local;
    float open = 1.0 - smoothstep(0.92, 0.999, bilerp(Heights, vec2(grid.x, face <= 1u ? grid.y : 0.0)));
    float openness = bilerp(Openness, grid);
    lifted = vec4(0.0, 1.0, bilerp(Ocean, grid), 0.0);
    if (face != 1u && (CellInfo.z & 1u) == 0u) {
        float w = open * (face == 0u ? 1.0 : 1.0 - grid.y) * displacementFade(length(pos));
        if (w > 0.0) {
            vec2 p = wrapped(pos).xz;
            float sea = swell(openness);
            float h = ambientWaves(p, openness).x * (1.0 - sea);
            if (on(F_RIPPLES)) {
                float f = simFade(pos);
                if (f > 0.0 && onSimSurface(texelFetch(SurfaceTex, CellPos.xz & 63, 0), pos.y)) {
                    h += rippleHeight(textureLod(RippleTex, simUv(pos), 0.0)) * f;
                }
            }
            h = clamp(h, -0.1, 0.1);
            if (sea > 0.0 && on(F_WAVES)) {
                lifted.y = freedom(pos);
                // Points far apart follow a smoother copy of the sea. This depends on distance only, so sections always meet.
                h += textureLod(OceanTex, p / 256.0, smoothstep(24.0, 60.0, length(pos))).x * sea * lifted.y;
            }
            vec2 beach = beachLift(pos);
            lifted.w = beach.x;
            // Next to land the two waters have to meet exactly, so our own small waves lie down there.
            lifted.x = h * w * (1.0 - beach.y) + beach.x * open;
            pos.y += lifted.x;
        }
    }

    gl_Position = ViewProj * vec4(pos, 1.0);
    relPos = pos;
    tintSky = mix(mix(Tint0, Tint1, grid.x), mix(Tint2, Tint3, grid.x), grid.y);
    misc = vec4(bilerp(BlockLight, grid), bilerp(Turbulence, grid), openness, open);
    flowCell = vec4(mix(mix(FlowA.xy, FlowA.zw, grid.x), mix(FlowB.xy, FlowB.zw, grid.x), grid.y), local.xz);
    info = CellInfo;
}
