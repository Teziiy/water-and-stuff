#ifndef WATER_AND_STUFF_CAUSTICS_GLSL
#define WATER_AND_STUFF_CAUSTICS_GLSL

#include <water-and-stuff:waves.glsl>

/** Gap between the nearest and second-nearest wandering point: zero along cell borders, which form a connected web. */
float cellBorder(vec2 p, vec2 period, float beat) {
    vec2 i = floor(p), f = p - i;
    float a = 9.0, b = 9.0;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 o = vec2(x, y);
            vec2 h = hash22(mod(i + o, period));
            vec2 d = o + 0.5 + 0.38 * sin(TAU * (h + beat * vec2(1.0, 1.0))) - f;
            float r = dot(d, d);
            if (r < a) { b = a; a = r; } else if (r < b) { b = r; }
        }
    }
    return sqrt(b) - sqrt(a);
}

/**
 * Sunlight focused by the surface onto whatever lies below. `rel` is the lit point, `depth` how far it is under the
 * surface. Returns a brightness change: above 0 on the bright web, slightly below 0 between the lines.
 */
float caustics(vec3 rel, float depth, float footprint, sampler2D ripples) {
    // Walk back up along the sun ray to where the light entered the water.
    vec2 lean = LightDir.xz / max(LightDir.y, 0.25) * 0.75;
    vec3 entry = rel + vec3(lean.x, 1.0, lean.y) * depth;
    vec2 p = wrapped(entry).xz;
    float focus = 0.0;
    if (on(F_RIPPLES) && SimRect.w > 0.0) {
        // Real focusing from the live ripples: a crest is a lens and gathers light, a trough spreads it.
        float f = simFade(entry);
        if (f > 0.0) {
            float o = 2.0 / 512.0;
            vec2 uv = p / 64.0;
            float c = textureLod(ripples, uv, 0.0).r;
            float l = textureLod(ripples, uv - vec2(o, 0), 0.0).r, r = textureLod(ripples, uv + vec2(o, 0), 0.0).r;
            float u = textureLod(ripples, uv - vec2(0, o), 0.0).r, d = textureLod(ripples, uv + vec2(0, o), 0.0).r;
            // Land is stored as exactly zero. Read it as level water, or every shore would act like a cliff.
            l = l == 0.0 ? c : l; r = r == 0.0 ? c : r; u = u == 0.0 ? c : u; d = d == 0.0 ? c : d;
            focus = clamp((4.0 * c - l - r - u - d) * 16.0 * min(depth, 2.5) * 0.55, -0.30, 2.0) * f;
            p += clamp(vec2(r - l, d - u) * 1.6, -0.4, 0.4) * f;
        }
    }
    vec3 bend = noised(p * 0.5 + fract(Weather.x * 5.0 / 3600.0) * 128.0, vec2(128.0));
    p += bend.yz * 0.32;
    float beat = fract(Weather.x * 0.11);
    float a = cellBorder(p * 0.75, vec2(192.0), beat);
    float b = cellBorder(p * 1.125 + 31.7, vec2(288.0), fract(beat + 0.37));
    float thin = 0.045 + footprint * 0.9 + depth * 0.006;
    float web = exp(-a * a / (thin * thin)) * 1.25 + exp(-a * 6.5) * 0.55;
    float fine = exp(-b * b / (thin * thin)) * 0.55 + exp(-b * 7.0) * 0.30;
    float swell = 0.45 + 1.1 * bend.x; // some strands bright, some faint
    return (web * swell + fine * (1.3 - bend.x)) * 1.15 - 0.42 + focus;
}

#endif
