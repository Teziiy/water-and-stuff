#version 330
#extension GL_ARB_separate_shader_objects : require

// Where does the line of sight leave the water? Keeps the nearest face that points away from the eye.
#include <water-and-stuff:water.glsl>

layout(location = 0) in vec3 relPos;
layout(location = 4) flat in uvec4 info;
layout(location = 0) out vec4 fragColor;

void main() {
    vec3 n = info.x == 0u ? vec3(0, 1, 0) : info.x == 1u ? vec3(0, -1, 0) : info.x == 2u ? vec3(0, 0, -1) : info.x == 3u ? vec3(0, 0, 1) : info.x == 4u ? vec3(-1, 0, 0) : vec3(1, 0, 0);
    if (dot(n, relPos) <= 0.0) discard;
    fragColor = vec4(gl_FragCoord.z, 0.0, 0.0, 0.0);
}
