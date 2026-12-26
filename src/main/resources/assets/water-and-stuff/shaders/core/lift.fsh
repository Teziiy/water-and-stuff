#version 330
#extension GL_ARB_separate_shader_objects : require

// The game takes away one step of daylight per block of water, so 15 blocks down everything is black. While you dive this
// raises its table of light levels to a gentler slope. Kept only where it is brighter than what is there.
layout(std140) uniform Lift {
    vec4 Light; // daylight, how much of the game's brightness setting applies
    vec4 Curve; // loss per step, share of what is left
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    float sky = floor(texCoord.y * 16.0);
    vec3 c = clamp(Light.rgb * exp(-Curve.x * (15.0 - sky)) * Curve.y, 0.0, 1.0);
    float top = max(max(c.r, c.g), max(c.b, 1e-3)), rest = 1.0 - top;
    c = mix(c, c * (1.0 - rest * rest * rest * rest) / top, Light.w);
    fragColor = vec4(c, 1.0);
}
