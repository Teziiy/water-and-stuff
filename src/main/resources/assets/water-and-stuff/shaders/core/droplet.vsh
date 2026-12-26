#version 330
#extension GL_ARB_separate_shader_objects : require

#include <water-and-stuff:water.glsl>

layout(location = 0) in vec4 DropA; // position, radius
layout(location = 1) in vec4 DropB; // velocity, age
layout(location = 2) in vec4 DropC; // block light, sky light
layout(location = 0) out vec2 q;
layout(location = 1) out vec3 relPos;
layout(location = 2) flat out vec4 look;
layout(location = 3) flat out float seed;

void main() {
    int k = gl_VertexIndex % 6;
    vec2 c = vec2(k == 1 || k == 2 || k == 4 ? 1.0 : -1.0, k == 2 || k == 4 || k == 5 ? 1.0 : -1.0);
    vec3 view = normalize(DropA.xyz);
    vec3 up = vec3(0, 1, 0);
    float stretch = 1.0, radius = DropA.w;
    if (DropC.w < 0.5) {
        // Droplets lean along their path, a little longer the faster they go.
        vec3 across = DropB.xyz - view * dot(DropB.xyz, view);
        float s = length(across);
        if (s > 0.2) up = across / s;
        stretch = 1.0 + min(s * 0.16, 1.1);
        radius = max(radius, length(DropA.xyz) * Screen.w * 0.7); // never thinner than about a pixel
    }
    vec3 right = normalize(cross(view, up) + vec3(1e-5));
    up = cross(right, view);
    vec3 pos = DropA.xyz + (right * c.x + up * c.y * stretch) * radius;
    gl_Position = ViewProj * vec4(pos, 1.0);
    q = c;
    relPos = pos;
    look = DropC;
    seed = fract(DropB.x * 7.31 + DropB.z * 3.77);
}
