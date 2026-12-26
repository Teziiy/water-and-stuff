#ifndef WATER_AND_STUFF_WAVES_GLSL
#define WATER_AND_STUFF_WAVES_GLSL

#include <water-and-stuff:water.glsl>

// One travelling wave. `k` counts whole waves per 256 blocks so the pattern tiles without a seam. Speed follows the
// rule for deep water (long waves run faster), slowed by a third to look calm, rounded to whole cycles per hour so time can wrap unnoticed.
void addWave(inout vec3 sum, vec2 p, vec2 k, float amp, float phase) {
    vec2 kr = k * (TAU / 256.0);
    float hz = floor(sqrt(9.81 * length(kr)) * 0.7 / TAU * 3600.0 + 0.5) / 3600.0;
    float a = dot(kr, p) - fract(Weather.x * hz) * TAU + phase;
    sum += vec3(sin(a), cos(a) * kr) * amp;
}

/** Gentle ambient waves. x = height in blocks, yz = slope. Ponds get short, tiny waves; open water long, taller ones. */
vec3 ambientWaves(vec2 p, float openness) {
    if (!on(F_WAVES)) return vec3(0.0);
    float storm = clamp(Weather.y * 0.55 + Weather.z * 0.45, 0.0, 1.0);
    float pond = mix(0.0046, 0.0095, storm);
    float sea = openness * openness * mix(0.0125, 0.0250, storm);
    vec3 s = vec3(0.0);
    addWave(s, p, vec2(61, 34), pond, 0.0);
    addWave(s, p, vec2(-37, 83), pond * 0.8, 1.7);
    addWave(s, p, vec2(97, -58), pond * 0.55, 4.1);
    addWave(s, p, vec2(21, 9), sea, 0.6);
    addWave(s, p, vec2(16, 27), sea * 0.85, 2.9);
    addWave(s, p, vec2(41, -13), sea * 0.6, 5.2);
    addWave(s, p, vec2(33, 47), sea * 0.45, 3.3);
    return s * Sliders0.z;
}

/** 0 with the waves switched off, 1 from about two thirds of their normal height: low waves also make a smoother sea. */
float wavy() {
    return on(F_WAVES) ? min(Sliders0.z * 1.5, 1.0) : 0.0;
}

/** 0 in ponds, rivers and near shores; 1 out on the open ocean, where the big waves live. */
float swell(float openness) {
    return smoothstep(0.61, 0.98, openness);
}

float stormy() {
    return clamp(Weather.y * 0.55 + Weather.z * 0.45, 0.0, 1.0);
}

/**
 * Ocean waves with narrow crests and wide troughs. Each wave pushes the next ones towards its crest, which bunches the
 * chop up on top of the swell. x = height in blocks (about -1.4..2.2), yz = slope, w = how close to a peak, 0..1.
 * Waves thinner than a couple of pixels (`footprint` = blocks per pixel) are left out, so the distance never shimmers.
 */
vec4 oceanWaves(vec2 p, float footprint) {
    if (!on(F_WAVES)) return vec4(0.0);
    const int N = 12;
    // xy = whole waves per 256 blocks, z = height
    const vec3 W[N] = vec3[N](vec3(7, 5, 0.62), vec3(9, 2, 0.46), vec3(12, 10, 0.42), vec3(19, 6, 0.22), vec3(16, 21, 0.18),
        vec3(33, 17, 0.115), vec3(28, -13, 0.080), vec3(39, 37, 0.075), vec3(31, 47, 0.055), vec3(71, 33, 0.036), vec3(63, -31, 0.028), vec3(87, 72, 0.020));
    vec3 s = vec3(0.0);
    float total = 0.0, peak = 0.0;
    // Gusts: a slow, wide pattern that makes the chop stronger here and weaker there, and bends its rows, so no weave shows.
    vec3 gust = noised(p / 32.0 + fract(Weather.x * 24.0 / 3600.0) * 8.0, vec2(8.0));
    vec3 gust2 = noised(p / 12.8 + 5.5, vec2(20.0));
    p += gust.yz * 2.2 + gust2.yz * 0.8;
    float chop = 0.35 + 1.3 * mix(gust.x, gust2.x, 0.4);
    for (int i = 0; i < N; i++) {
        vec2 kr = W[i].xy * (TAU / 256.0);
        float k = length(kr);
        float keep = 1.0 - smoothstep(0.9, 2.6, footprint * k);
        if (keep <= 0.0) break;
        float hz = floor(sqrt(9.81 * k) * 0.8 / TAU * 3600.0 + 0.5) / 3600.0;
        float a = dot(kr, p) - fract(Weather.x * hz) * TAU + float(i) * 2.4;
        float w = exp(sin(a) - 1.0);
        float d = w * cos(a);
        float amp = W[i].z * (i > 1 ? chop : 1.0);
        s += vec3(w - 0.466, d * kr) * amp * keep;
        if (i > 1) { // the long swell lifts whole hills; only the shorter waves have crests thin enough to glow
            peak += (w - 0.466) * amp * keep;
            total += W[i].z;
        }
        p -= kr / k * d * amp * 1.3;
    }
    float strength = mix(1.6, 2.0, stormy()) * Sliders0.z;
    return vec4(s * strength, clamp(peak / max(total, 0.01) * 2.3 + 0.15, 0.0, 1.0));
}

/** How much of the geometric displacement is kept at this distance; beyond it only the shading moves. */
float displacementFade(float dist) {
    return 1.0 - smoothstep(160.0, 280.0, dist);
}

/** Ripples are stored by world position modulo 64 blocks. */
vec2 simUv(vec3 rel) {
    return wrapped(rel).xz / 64.0;
}

/** 1 inside the ripple area, easing to 0 before its border, where only the ambient waves remain. */
float simFade(vec3 rel) {
    vec2 d = abs(rel.xz - SimRect.xy);
    return SimRect.w * (1.0 - smoothstep(23.0, 30.0, max(d.x, d.y)));
}

/** Height between two simulation steps, so ripples glide at any frame rate. */
float rippleHeight(vec4 s) {
    return s.r - s.g * SurfRect.y;
}

/** Is the water in this block the same body the ripple map knows about (not a pool above or below it)? */
bool onSimSurface(vec4 map, float y) {
    return map.r > 0.0 && abs(SurfRect.x + (map.r * 255.0 - 1.0) / 8.0 - 20.0 - y) < 0.5;
}

#endif
