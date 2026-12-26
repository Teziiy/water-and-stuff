#ifndef WATER_AND_STUFF_DETAIL_GLSL
#define WATER_AND_STUFF_DETAIL_GLSL

#include <water-and-stuff:waves.glsl>

/** Moves `whole` times across the tiling noise per hour, so it can loop without a jump. */
float scroll(float whole, float period) {
    return fract(Weather.x * whole / 3600.0) * period;
}

/** Small moving bumps. Each layer fades out once it gets smaller than a couple of pixels, which prevents shimmer. */
vec2 detailSlope(vec2 p, vec2 flow, float footprint) {
    vec2 slope = vec2(0.0);
    const float FREQ[3] = float[3](0.75, 1.75, 3.5);
    const float AMP[3] = float[3](0.026, 0.017, 0.010);
    const vec2 MOVE[3] = vec2[3](vec2(5, 3), vec2(-4, 3), vec2(2, -5));
    float speed = length(flow);
    for (int i = 0; i < 3; i++) {
        float keep = 1.0 - smoothstep(0.18, 0.55, footprint * FREQ[i]);
        if (keep <= 0.0) break;
        float period = 256.0 * FREQ[i];
        vec2 drift = vec2(scroll(MOVE[i].x, period), scroll(MOVE[i].y, period));
        if (speed < 0.05) {
            slope += noised(p * FREQ[i] + drift, vec2(period)).yz * AMP[i] * keep;
        } else {
            // Moving water: carry the pattern along the current, cross-fading two copies so it never stretches.
            for (int k = 0; k < 2; k++) {
                float phase = fract(Weather.x * 0.75 + float(k) * 0.5);
                vec2 q = (p - flow * (phase - 0.5) * 2.2) * FREQ[i] + drift + float(k) * 17.0;
                slope += noised(q, vec2(period)).yz * AMP[i] * keep * (1.0 - abs(phase * 2.0 - 1.0)) * (1.0 + speed * 1.3);
            }
        }
    }
    return slope;
}

/** How restless water is, 0..1. With the waves switched off even the open sea lies as still as a pond. */
float restless(float openness, float sea) {
    float storm = clamp(Weather.y * 0.5 + Weather.z * 0.5, 0.0, 1.0);
    return mix(openness * (0.35 + 0.65 * storm) * mix(0.3, 1.0, wavy()), 0.62 + 0.38 * storm, sea);
}

/**
 * Turns the soft foam map into feathery foam: strands that run down the face of the wave, thick puffs where the map is
 * full, only loose wisps where it has nearly faded. All patterns repeat every 256 blocks, like the map itself.
 */
float foamCover(vec2 p, float amount, float footprint) {
    if (amount < 0.02) return 0.0;
    vec3 bend = noised(p * 0.25 + 3.7, vec2(64.0));
    vec3 puff = noised(p * 0.5 + bend.yz * 0.7, vec2(128.0));
    // Along and across the wind (4, 3): long one way, thin the other.
    vec2 q = vec2(dot(p, vec2(4, 3)), dot(p, vec2(-3, 4))) / 256.0;
    vec2 sway = vec2(bend.x * 0.5, bend.x * 0.9 + puff.x * 0.4);
    float strands = 0.0, weight = 0.0;
    const vec3 F[3] = vec3[3](vec3(12, 32, 0.50), vec3(24, 80, 0.32), vec3(64, 192, 0.18));
    for (int i = 0; i < 3; i++) {
        float keep = 1.0 - smoothstep(0.15, 0.5, footprint * F[i].y * 5.0 / 256.0);
        if (keep <= 0.0) break;
        float v = noised(q * F[i].xy + sway * (1.0 + float(i) * 0.8) + float(i) * 9.0, F[i].xy).x;
        v = 1.0 - abs(v * 2.0 - 1.0);
        strands += (v * v - 0.42) * F[i].z * keep;
        weight += F[i].z * keep;
    }
    float x = amount * 0.95 + strands * 0.95 + (puff.x - 0.5) * 0.75;
    // Up close the thick parts break into small bubbles and gaps.
    float near = 1.0 - smoothstep(0.03, 0.12, footprint);
    if (near > 0.0) {
        vec2 q2 = p * 2.0 + puff.yz * 0.6;
        float a = abs(noised(q2, vec2(512.0)).x * 2.0 - 1.0), b = abs(noised(q2 * 2.0 + 5.3, vec2(1024.0)).x * 2.0 - 1.0);
        x -= (smoothstep(0.10, 0.75, a) * 0.42 + smoothstep(0.10, 0.75, b) * 0.26 - 0.16) * near;
    }
    return smoothstep(0.30, 1.20, x) * smoothstep(0.03, 0.30, amount);
}

#endif
