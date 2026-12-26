#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 q;
layout(location = 1) flat in vec4 look;
layout(location = 2) flat in float bubble;
layout(location = 0) out vec4 fragColor;

void main() {
    float r = length(q);
    if (r > 1.0) discard;
    float a = bubble > 0.5
        ? smoothstep(1.0, 0.85, r) * (0.12 + 0.75 * smoothstep(0.55, 0.92, r)) + smoothstep(0.30, 0.10, length(q - vec2(-0.35, 0.40)))
        : (1.0 - r) * (1.0 - r) * 1.4;
    a = min(a, 1.0) * look.a;
    fragColor = vec4(look.rgb * a, a);
}
