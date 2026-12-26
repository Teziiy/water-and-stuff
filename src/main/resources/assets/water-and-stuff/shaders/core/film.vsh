#version 330
#extension GL_ARB_separate_shader_objects : require

// The thin film of a wave running up the land.
#include <water-and-stuff:water.glsl>

layout(location = 0) in vec3 FilmPos;
layout(location = 1) in vec2 FilmLean;
layout(location = 2) in vec4 FilmTint;
layout(location = 3) in vec4 FilmLight;

layout(location = 0) out vec3 relPos;
layout(location = 1) out vec2 lean;
layout(location = 2) out vec4 tint; // a = 1: draw all of it
layout(location = 3) out vec2 light;

void main() {
    gl_Position = ViewProj * vec4(FilmPos, 1.0);
    relPos = FilmPos;
    lean = FilmLean;
    tint = FilmTint;
    light = FilmLight.xy;
}
