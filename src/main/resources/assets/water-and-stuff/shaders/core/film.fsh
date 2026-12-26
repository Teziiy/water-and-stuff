#version 330
#extension GL_ARB_separate_shader_objects : require

#include <water-and-stuff:beach.glsl>

layout(location = 0) in vec3 relPos;
layout(location = 1) in vec2 lean;
layout(location = 2) in vec4 tint;
layout(location = 3) in vec2 light;

layout(location = 0) out vec4 g0; // as in surface.fsh
layout(location = 1) out vec4 g1;
layout(location = 2) out vec4 g2;

void main() {
    vec2 p = wrapped(relPos).xz;
    float footprint = max(length(dFdx(p)), length(dFdy(p)));
    vec3 v = beachInk(relPos.xz, footprint);
    bool whole = tint.a > 0.5;
    if (!whole && v.x < 0.25) discard;
    vec2 n = lean;
    if (on(F_NORMALS)) {
        // The front edge is rounded, like the rim of a drop, and tiny ripples run through the rest.
        n -= v.yz * (1.0 - smoothstep(0.25, 0.48, v.x)) * 0.7;
        float keep = 1.0 - smoothstep(0.08, 0.3, footprint);
        if (keep > 0.0) n -= noised(p * 1.5 + vec2(0.0, fract(Weather.x * 90.0 / 3600.0) * 384.0), vec2(384.0)).yz * 0.03 * keep;
    }
    // The same restlessness and height as the sea it came from (see surface.fsh), or a line would show where the two meet.
    float lift = relPos.y - Beach2.y, up = smoothstep(0.01, 0.10, lift);
    float crest = (0.42 + 0.58 * clamp(lift * 1.1, 0.0, 1.0)) * up;
    g0 = vec4(normalize(vec3(n.x, 1.0, n.y)), 0.62 * smoothstep(0.0, 0.12, lift));
    g1 = vec4(tint.rgb, light.y);
    float foam = on(F_FOAM) ? beachFoam(p, whole ? max(v.x, 0.5) : v.x, footprint) * min(Sliders1.y, 1.5) : 0.0;
    g2 = vec4(light.x, foam > 0.0 ? 0.5 + 0.5 * min(foam, 1.0) : 0.0, 0.72 + 0.16 * crest, 1.0);
}
