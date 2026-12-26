#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location = 0) in vec4 SplatA; // x, z (mod 64), radius
layout(location = 1) in vec4 SplatB; // speed, height, push direction
layout(location = 0) out vec2 q;
layout(location = 1) flat out vec4 a;
layout(location = 2) flat out vec4 b;

void main() {
    int v = gl_VertexIndex % 6;
    vec2 corner = vec2(v == 1 || v == 2 || v == 4 ? 1.0 : -1.0, v == 2 || v == 4 || v == 5 ? 1.0 : -1.0);
    q = corner * 3.0;
    a = SplatA;
    b = SplatB;
    gl_Position = vec4((SplatA.xy + q * SplatA.z) / 32.0 - 1.0, 0.5, 1.0);
}
