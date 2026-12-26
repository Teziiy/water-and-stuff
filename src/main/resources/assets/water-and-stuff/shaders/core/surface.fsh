#version 330
#extension GL_ARB_separate_shader_objects : require

#include <water-and-stuff:waves.glsl>
#include <water-and-stuff:beach.glsl>
#include <water-and-stuff:detail.glsl>

uniform sampler2D RippleTex;
uniform sampler2D SurfaceTex;
uniform sampler2D OceanTex;
uniform sampler2D WaterMaskSampler;

layout(location = 0) in vec3 relPos;
layout(location = 1) in vec4 tintSky;
layout(location = 2) in vec4 misc;
layout(location = 3) in vec4 flowCell;
layout(location = 4) flat in uvec4 info;
layout(location = 5) in vec4 lifted;

layout(location = 0) out vec4 g0; // normal, roughness 0..1
layout(location = 1) out vec4 g1; // biome tint, sky light
layout(location = 2) out vec4 g2; // block light, meniscus (0..0.45) or foam (0.5..1), wave crest (0..0.5) or kind of side face (0.72..0.88 = on land, by crest), 0.6..1 = water here, by share of ocean

/** Waterfalls: clear water whose surface bulges softly as it races down. It only bends the view; it has no colour. */
vec2 fallSlope(float across, float y, float footprint) {
    vec3 a = noised(vec2(across * 2.5, y * 0.5 + scroll(80.0, 128.0)), vec2(640.0, 128.0));
    vec3 b = noised(vec2(across * 5.0 + 40.0, y + scroll(60.0, 256.0)), vec2(1280.0, 256.0));
    float keep = 1.0 - smoothstep(0.2, 0.6, footprint * 5.0);
    return (a.yz * vec2(0.05, 0.03) + b.yz * vec2(0.025, 0.02)) * keep;
}

/** Distance to the nearest solid thing at the waterline, and the direction towards it. */
vec3 shore(vec2 c, uint flags) {
    vec3 best = vec3(9.0, 0.0, 0.0);
    if ((flags & 1u) != 0u && c.y < best.x) best = vec3(c.y, 0, -1);
    if ((flags & 2u) != 0u && 1.0 - c.y < best.x) best = vec3(1.0 - c.y, 0, 1);
    if ((flags & 4u) != 0u && c.x < best.x) best = vec3(c.x, -1, 0);
    if ((flags & 8u) != 0u && 1.0 - c.x < best.x) best = vec3(1.0 - c.x, 1, 0);
    for (int i = 0; i < 4; i++) {
        if ((flags & (16u << uint(i))) != 0u) {
            vec2 d = vec2(i & 1, i >> 1) - c;
            float l = length(d);
            if (l < best.x) best = vec3(l, d / max(l, 1e-3));
        }
    }
    return best;
}

void main() {
    // Vanilla's boat mask: no water inside hulls.
    if (Mode.z == 1 && gl_FragCoord.z <= texelFetch(WaterMaskSampler, ivec2(gl_FragCoord.xy), 0).r) {
        discard;
    }
    vec3 n = info.x == 0u ? vec3(0, 1, 0) : info.x == 1u ? vec3(0, -1, 0) : info.x == 2u ? vec3(0, 0, -1)
        : info.x == 3u ? vec3(0, 0, 1) : info.x == 4u ? vec3(-1, 0, 0) : vec3(1, 0, 0);
    float rim = 0.0;
    bool above = Mode.y == 0 || !on(F_UNDERWATER); // foam and the finest sparkles cannot be seen from below
    // How restless this water is: open sea more than ponds, storms more than fair weather.
    float sea = info.x == 0u ? swell(misc.z) * wavy() : 0.0, crest = 0.0, foam = 0.0, shored = 0.0;
    float rough = info.x == 0u ? restless(misc.z, sea) : 0.0;
    if (info.x == 0u) {
        vec2 p = wrapped(relPos).xz;
        float dist = length(relPos);
        // Beyond the point where a wave is thinner than a pixel, its slope only makes noise.
        vec3 wave = sea < 0.99 ? ambientWaves(p, misc.z) * (1.0 - sea) : vec3(0.0); // out at sea the ocean map has it all
        vec2 slope = wave.yz * misc.w * (1.0 - smoothstep(60.0, 220.0, dist) * 0.75);
        float footprint = max(length(dFdx(p)), length(dFdy(p)));
        if (sea > 0.0) {
            float across = min(length(dFdx(p)), length(dFdy(p)));
            float lod = log2(max(sqrt(footprint * across) * 2.6, 0.01));
            vec4 o = textureLod(OceanTex, p / 256.0, lod);
            o.x *= lifted.y;
            slope += o.yz * sea * misc.w * 1.05 * mix(0.45, 1.0, lifted.y);
            crest = clamp(o.x * 0.40 + 0.38 + o.a * 0.25, 0.0, 1.0) * sea;
            if (above && on(F_FOAM)) foam = foamCover(p + slope * 0.8, o.a * sea * mix(0.35, 1.0, lifted.y) * Sliders1.y, footprint);
        }
        if (Beach.w > 0.5) {
            vec3 still = vec3(relPos.x, relPos.y - lifted.x, relPos.z);
            vec2 beach = beachLift(still);
            float up = smoothstep(0.01, 0.10, lifted.w);
            slope *= 1.0 - beach.y * 0.7;
            // The step up onto land is not part of the wave's shape; taken at face value it would mirror the sky overhead.
            vec2 swell = beachSlope(still) * up * misc.w * (1.0 - 0.92 * beach.y);
            slope += swell / max(1.0, length(swell) / 0.6);
            // A swell coming in is open sea as far as the light is concerned: it glows at the crest.
            rough = max(rough, 0.62 * smoothstep(0.04, 0.35, lifted.w));
            crest = max(crest, (0.42 + 0.58 * clamp(lifted.w * 1.1, 0.0, 1.0)) * up);
            shored = up;
            if (above && (on(F_FOAM) && beach.x + beach.y + lifted.w > 0.0 || lifted.w > 0.0)) {
                foam = max(foam, beachFoam(p, beachInk(relPos.xz, footprint).x, footprint) * min(Sliders1.y, 1.5));
            }
        }
        if (on(F_RIPPLES)) {
            float f = simFade(relPos) * misc.w;
            if (f > 0.0 && onSimSurface(texelFetch(SurfaceTex, ivec2(floor(p)) & 63, 0), relPos.y - lifted.x)) {
                vec2 uv = simUv(relPos);
                float o = SimRect.z / 64.0;
                float l = rippleHeight(texture(RippleTex, uv - vec2(o, 0))), r = rippleHeight(texture(RippleTex, uv + vec2(o, 0)));
                float u = rippleHeight(texture(RippleTex, uv - vec2(0, o))), d = rippleHeight(texture(RippleTex, uv + vec2(0, o)));
                vec2 s = vec2(r - l, d - u) / (2.0 * SimRect.z);
                slope += s * f / (1.0 + length(s) * 0.6);
            }
        }
        vec3 bank = shore(flowCell.zw, info.y);
        if (on(F_MENISCUS) && dist < 24.0) {
            // The surface curves up in the last few centimetres before a wall.
            rim = exp(-bank.x * 24.0) * (1.0 - smoothstep(9.0, 22.0, dist)) * (1.0 - smoothstep(0.006, 0.02, footprint)); // never thinner than a few pixels, or it reads as an outline
            rim *= 1.0 - shored; // no wall there while a wave rolls over the edge
            slope += bank.yz * rim * 0.40;
        }
        if (on(F_NORMALS)) {
            // The sea has an extra, finer layer: it breaks the sun into small sparkles instead of big blots.
            float fine = sea * (1.0 - smoothstep(0.05, 0.13, footprint));
            if (above && fine > 0.0) slope += noised(p * 6.0 + vec2(scroll(-7.0, 1536.0), scroll(9.0, 1536.0)), vec2(1536.0)).yz * 0.12 * fine;
            if (foam < 0.95) slope += detailSlope(p, flowCell.xy, footprint) * mix(0.35, 1.0, misc.w)  * (1.0 + misc.y + rough * 1.5 + sea * 3.4);
        }
        n = normalize(vec3(-slope.x, 1.0, -slope.y));
    } else if (info.x >= 2u) {
        vec3 w = wrapped(relPos);
        float across = info.x <= 3u ? w.x : w.z;
        float footprint = max(abs(dFdx(across)), abs(dFdy(across)));
        vec2 s = fallSlope(across, w.y, footprint);
        float k = (info.z & 2u) != 0u ? 1.0 : 0.25;
        vec3 side = info.x <= 3u ? vec3(1, 0, 0) : vec3(0, 0, 1);
        if (on(F_NORMALS)) n = normalize(n - side * s.x * k - vec3(0, s.y * k, 0));
    }
    g0 = vec4(n, rough);
    g1 = tintSky;
    float kind = info.x >= 2u ? ((info.z & 2u) != 0u ? 1.0 : 0.6) : crest * 0.5;
    g2 = vec4(misc.x, foam > 0.0 ? 0.5 + 0.5 * min(foam, 1.0) : rim * 0.45, kind, 0.6 + 0.4 * lifted.z);
}
