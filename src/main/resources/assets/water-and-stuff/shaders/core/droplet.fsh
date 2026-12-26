#version 330
#extension GL_ARB_separate_shader_objects : require

#include <water-and-stuff:optics.glsl>
#include <minecraft:sample_lightmap.glsl>

uniform sampler2D LightmapTex;
layout(location = 0) in vec2 q;
layout(location = 1) in vec3 relPos;
layout(location = 2) flat in vec4 look;
layout(location = 3) flat in float seed;
layout(location = 0) out vec4 fragColor;

void main() {
    float r2 = dot(q, q);
    if (r2 > 1.0) discard;
    vec3 light = toLinear(sample_lightmap(LightmapTex, look.xy).rgb);
    // A tiny lens: bright rim and a hot spot, darker middle.
    float z = sqrt(1.0 - r2);
    float rim = 1.0 - z;
    float spot = smoothstep(0.45, 0.0, length(q - vec2(-0.25, 0.35)));
    vec3 color = light * (0.30 + 0.55 * rim + spot * (0.5 + LightDir.w * look.y)) * mix(vec3(0.72, 0.95, 0.93), vec3(1.0), spot);
    float alpha = (0.45 + 0.40 * rim + 0.5 * spot) * smoothstep(1.0, 0.75, r2);
    alpha = clamp(alpha, 0.0, 1.0);
    fragColor = vec4(toGamma(color) * alpha, alpha);
}
