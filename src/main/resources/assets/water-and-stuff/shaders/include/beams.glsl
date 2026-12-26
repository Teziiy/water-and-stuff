#ifndef WATER_AND_STUFF_BEAMS_GLSL
#define WATER_AND_STUFF_BEAMS_GLSL

#include <water-and-stuff:underwater.glsl>

/** 1 where the water at this spot (relative to the camera) is open to the sky, 0 below land. Each shader brings its own. */
float openAbove(vec3 rel);

/**
 * Beams of sunlight along the line of sight, as a brightness to lay over the finished picture. `base` turns a position
 * relative to the camera into one the pattern is fixed to. Walks through the water in steps, close together near the eye.
 */
vec3 beams(vec3 dir, float dist, vec3 base, vec3 tint, float jitter, sampler2D shafts) {
    float power = Under.z * LightDir.w * Under.y;
    if (power <= 0.0) return vec3(0.0);
    float reach = min(dist, 52.0);
    if (dir.y > 1e-3) reach = min(reach, max(Under.x, 0.0) / dir.y); // only up to the surface
    vec3 from = lightFrom();
    vec2 lean = from.xz / from.y;
    int steps = int(Under2.x);
    float sum = 0.0, before = 0.0;
    for (int i = 0; i < steps; i++) {
        float a = (float(i) + 1.0) / float(steps), end = reach * a * sqrt(a);
        float t = mix(before, end, jitter);
        vec3 rel = dir * t;
        float under = Under.x - rel.y;
        vec2 p = (base + rel).xz + lean * under;
        // Beams start sharp below the surface and spread as they go down.
        float beam = textureLod(shafts, p / 64.0, clamp(under * 0.09, 0.0, 3.0)).r;
        sum += beam * openAbove(rel + vec3(lean.x, 1.0, lean.y) * under) * exp(-under * 0.040 - t * 0.050) * smoothstep(0.0, 0.8, t) * (end - before);
        before = end;
    }
    float towards = max(dot(dir, from), 0.0);
    float phase = 0.45 + 0.75 * towards * towards + 1.1 * pow(towards, 8.0);
    vec3 own = seaColor(tint, 1.0);
    own = mix(own / max(max(own.r, own.g), max(own.b, 0.02)), vec3(1.0), 0.35);
    vec3 light = own * mix(LightColor.rgb, vec3(1.0), 0.5) * sum * phase * power * 0.150;
    return 1.0 - exp(-light); // many beams together never burn out
}

#endif
