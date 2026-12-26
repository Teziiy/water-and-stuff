#version 330
#extension GL_ARB_separate_shader_objects : require

// A splash crown. No mesh: each vertex works out its place on the sheet from its number. A point on the sheet is water
// that left the surface some moment ago and has been flying ever since, which gives the flaring crown shape for free.
#include <water-and-stuff:water.glsl>

layout(location = 0) in vec4 CrownA; // position, age
layout(location = 1) in vec4 CrownB; // launch speed, object size, seed, lifetime
layout(location = 2) in vec4 CrownC; // block light, sky light
layout(location = 0) out vec3 relPos;
layout(location = 1) out vec4 sheet; // angle, height along the sheet, progress, seed
layout(location = 2) flat out vec2 lightUv;

const float GRAVITY = 13.0;
const int AROUND = 96, UP = 9;

void main() {
    int quad = gl_VertexIndex / 6, k = gl_VertexIndex % 6;
    vec2 corner = vec2(k == 1 || k == 2 || k == 4 ? 1.0 : 0.0, k == 2 || k == 4 || k == 5 ? 1.0 : 0.0);
    float angle = (float(quad % AROUND) + corner.x) / float(AROUND) * TAU;
    float v = (float(quad / AROUND) + corner.y) / float(UP);
    float age = CrownA.w, seed = CrownB.z;
    float t = age * v; // time in the air: 0 at the base, the full age at the rim
    float rag = 0.80 + 0.13 * sin(angle * 5.0 + seed) + 0.10 * sin(angle * 11.0 + seed * 2.3) + 0.07 * sin(angle * 19.0 + seed * 4.1);
    float launch = CrownB.x * mix(1.0, rag, v) * (1.0 - 0.55 * (age - t) / CrownB.w);
    float y = max(launch * t - 0.5 * GRAVITY * t * t, -0.02);
    float r = CrownB.y * 0.42 + CrownB.x * 0.40 * t * (0.85 + 0.15 * v);
    vec3 pos = CrownA.xyz + vec3(cos(angle) * r, y, sin(angle) * r);
    gl_Position = ViewProj * vec4(pos, 1.0);
    relPos = pos;
    sheet = vec4(angle, v, age / CrownB.w, seed);
    lightUv = CrownC.xy;
}
