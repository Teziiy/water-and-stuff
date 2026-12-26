#ifndef WATER_AND_STUFF_BEACH_GLSL
#define WATER_AND_STUFF_BEACH_GLSL

#include <water-and-stuff:water.glsl>

// Moving water along the shore that another mod describes (see api/WaterSurfaces).
uniform sampler2D BeachTex; // r = lift in blocks, g = how much our own small waves make room, b = height of the still sea
uniform sampler2D BeachInk; // 0 = dry, 0.5 = water, 1 = thick foam, 16 pixels per block

/** Lift and calm for a point of still water. Nothing for water at another height, such as a cave lake under the beach. */
vec2 beachLift(vec3 still) {
    vec2 at = still.xz - Beach.xy;
    if (Beach.w < 0.5 || any(lessThan(at, vec2(0.0))) || any(greaterThan(at, vec2(Beach.z)))) return vec2(0.0);
    vec4 t = textureLod(BeachTex, (at * 2.0 + 0.5) / (Beach.z * 2.0 + 1.0), 0.0);
    return abs(t.b + Beach2.x - still.y) < 0.4 ? t.rg : vec2(0.0);
}

/** Slope of the lifted sea, taken over a block so it stays smooth. */
vec2 beachSlope(vec3 still) {
    vec2 uv = ((still.xz - Beach.xy) * 2.0 + 0.5) / (Beach.z * 2.0 + 1.0);
    float o = 1.0 / (Beach.z * 2.0 + 1.0);
    return vec2(textureLod(BeachTex, uv + vec2(o, 0), 0.0).r - textureLod(BeachTex, uv - vec2(o, 0), 0.0).r,
        textureLod(BeachTex, uv + vec2(0, o), 0.0).r - textureLod(BeachTex, uv - vec2(0, o), 0.0).r);
}

float ink(vec2 at) {
    // Rounded steps between pixels, so foam has soft curves instead of squares.
    vec2 t = at * 16.0 - 0.5, i = floor(t), f = t - i;
    return textureLod(BeachInk, (i + f * f * (3.0 - 2.0 * f) + 0.5) / (Beach.z * 16.0), 0.0).r;
}

/** x = 0 dry, 0.5 water, 1 foam, softened; yz = which way it grows. */
vec3 beachInk(vec2 rel, float footprint) {
    vec2 at = rel - Beach.xy;
    float o = max(0.055, footprint * 0.6);
    float l = ink(at - vec2(o, 0)), r = ink(at + vec2(o, 0)), u = ink(at - vec2(0, o)), d = ink(at + vec2(0, o));
    return vec3((l + r + u + d) * 0.17 + ink(at) * 0.32, r - l, d - u);
}

/** Foam from the softened ink: billowing and airy, thinning out to wisps, never a flat patch. */
float beachFoam(vec2 p, float v, float footprint) {
    float x = clamp((v - 0.5) * 2.0, 0.0, 1.0);
    if (x < 0.02) return 0.0;
    vec3 bend = noised(p * 1.0 + 7.1, vec2(256.0));
    vec2 q = p + bend.yz * 0.16;
    float puff = (noised(q * 2.0, vec2(512.0)).x - 0.5) * 0.55 * (1.0 - smoothstep(0.12, 0.4, footprint));
    puff += (noised(q * 5.0 + 3.1, vec2(1280.0)).x - 0.5) * 0.50 * (1.0 - smoothstep(0.05, 0.16, footprint));
    float fine = 1.0 - smoothstep(0.015, 0.06, footprint);
    if (fine > 0.0) puff += ((noised(q * 12.0 + 1.7, vec2(3072.0)).x - 0.5) * 0.45 + (noised(q * 27.0 + 9.2, vec2(6912.0)).x - 0.5) * 0.35) * fine;
    return smoothstep(0.12, 0.95, x + puff * (0.35 + x * 0.65)) * smoothstep(0.02, 0.25, x) * 0.95;
}

#endif
