#version 330
#extension GL_ARB_separate_shader_objects : require

// The open sea for one frame. r = height in blocks, gb = slope, a = foam.
#include <water-and-stuff:waves.glsl>

layout(std140) uniform OceanStep {
    vec4 Step; // detail level, blocks per texel, 1 / size of level 0
};
uniform sampler2D OceanOld;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    vec2 uv = gl_FragCoord.xy * Step.y / 256.0;
    vec4 o = oceanWaves(uv * 256.0, Step.y);
    float foam;
    if (Step.x < 0.5) {
        float dt = SurfRect.z;
        // Old foam stays where it was left while the wave moves on. It spreads into its surroundings and thins out.
        float old = textureLod(OceanOld, uv, 0.0).a, e = Step.z * 1.5;
        float around = (textureLod(OceanOld, uv + vec2(e, 0), 0.0).a + textureLod(OceanOld, uv - vec2(e, 0), 0.0).a
            + textureLod(OceanOld, uv + vec2(0, e), 0.0).a + textureLod(OceanOld, uv - vec2(0, e), 0.0).a) * 0.25;
        old = mix(old, around, 1.0 - exp(-dt * 1.6));
        old = max(old * exp(-dt / mix(2.6, 4.0, stormy())) - dt * 0.02, 0.0);
        // New foam where waves pile up into a peak; storms break far more of them.
        float edge = mix(0.53, 0.44, stormy());
        foam = max(old, smoothstep(edge, edge + 0.34, o.w));
        // A few loose wisps drift about between the crests.
        foam = max(foam, 0.36 * smoothstep(0.60, 0.85, noised(uv * 20.0 + fract(Weather.x * 6.0 / 3600.0) * 20.0, vec2(20.0)).x));
    } else {
        foam = textureLod(OceanOld, uv, Step.x - 1.0).a; // last frame's next finer copy, averaged
    }
    fragColor = vec4(o.xyz, foam);
}
