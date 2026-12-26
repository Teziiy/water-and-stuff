#version 330
#extension GL_ARB_separate_shader_objects : require

// How much sunlight each spot of the surface lets through, for a 64-block square that repeats without a seam: the waves
// gather it into bright bundles with dark gaps between them. The beams under water are this pattern, stretched downwards.
#include <water-and-stuff:detail.glsl>

layout(std140) uniform OceanStep {
    vec4 Step; // detail level, blocks per texel
};
uniform sampler2D OceanOld;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    if (Step.x > 0.5) {
        fragColor = textureLod(OceanOld, texCoord, Step.x - 1.0); // a softer copy for deeper water
        return;
    }
    vec2 p = texCoord * 64.0;
    vec3 wide = noised(p * 0.1875 + vec2(scroll(34.0, 12.0), scroll(-22.0, 12.0)), vec2(12.0));
    vec3 mid = noised(p * 0.4375 + wide.yz * 0.5 + vec2(scroll(-41.0, 28.0), scroll(30.0, 28.0)), vec2(28.0));
    vec3 fine = noised(p * 1.0 + mid.yz * 0.4 + vec2(scroll(37.0, 64.0), scroll(26.0, 64.0)), vec2(64.0));
    float bundle = smoothstep(0.34, 0.78, wide.x), strand = 1.0 - abs(mid.x * 2.0 - 1.0), thread = 1.0 - abs(fine.x * 2.0 - 1.0);
    float light = bundle * (0.20 + 1.15 * pow(strand, 5.0) + 0.55 * pow(thread, 6.0)) + 0.30 * pow(strand, 9.0);
    fragColor = vec4(light, 0.0, 0.0, 1.0);
}
