#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec2 q;
layout(location = 1) flat in vec4 a;
layout(location = 2) flat in vec4 b;
layout(location = 0) out vec4 fragColor;

void main() {
    float r2 = dot(q, q);
    float g = exp(-0.5 * r2);
    float hat = (1.0 - 0.5 * r2) * g; // sums to zero, so the water level never drifts
    fragColor = vec4(b.y * hat, b.x * hat + dot(b.zw, q) * g, 0.0, 0.0);
}
