#version 330
#extension GL_ARB_separate_shader_objects : require

// Specks and small bubbles that drift in the water around you. Nothing is stored: every one is worked out from its number.
#include <water-and-stuff:optics.glsl>

uniform sampler2D ShaftTex;
uniform sampler2D SurfaceTex;

layout(location = 0) out vec2 q;
layout(location = 1) flat out vec4 look; // rgb, strength
layout(location = 2) flat out float bubble;

const float BOX = 16.0; // they fill a box this wide that repeats, so moving never runs out of them

void main() {
    int id = gl_VertexIndex / 6, k = gl_VertexIndex % 6;
    vec2 c = vec2(k == 1 || k == 2 || k == 4 ? 1.0 : -1.0, k == 2 || k == 4 || k == 5 ? 1.0 : -1.0);
    vec2 a = hash22(vec2(float(id) * 0.731 + 3.0, 7.0)), b = hash22(vec2(11.0, float(id) * 1.137 + 5.0));
    bubble = b.y > 0.90 ? 1.0 : 0.0;
    float hour = Weather.x / 3600.0, own = floor(b.x * 20.0) - 10.0;
    vec3 drift = bubble > 0.5 ? vec3(0.0, floor(150.0 + b.x * 130.0), 0.0) : vec3(own, floor(a.x * 14.0) - 9.0, floor(9.0 - own * 0.5));
    vec3 at = vec3(a, b.x) * BOX + fract(drift * hour) * BOX;
    float sway = hour * TAU * (bubble > 0.5 ? 1776.0 : 344.0) + a.y * 40.0; // whole swings per hour
    at += vec3(sin(sway), 0.0, cos(sway * 0.83)) * (bubble > 0.5 ? 0.05 : 0.16);
    vec3 rel = mod(at - wrapped(vec3(0.0)) + BOX * 0.5, BOX) - BOX * 0.5;

    float dist = length(rel), under = Under.x - rel.y;
    vec3 from = normalize(vec3(LightDir.x, max(LightDir.y, 0.45), LightDir.z));
    float beam = textureLod(ShaftTex, (wrapped(rel).xz + from.xz / from.y * under) / 64.0, 1.0).r * LightDir.w * Under.y;
    float seen = smoothstep(0.35, 1.2, dist) * (1.0 - smoothstep(5.0, 8.0, dist)) * step(0.04, under);
    // Not in the air around a glass tank or beside a pond.
    if (SimRect.w > 0.5 && Under.x < 8.0 && textureLod(SurfaceTex, wrapped(rel).xz / 64.0, 0.0).r == 0.0) seen = 0.0;
    float lum = (Under.y * mix(0.10, 0.55, SkyColor.a) + CameraLight.y * 0.35) * Under.w;
    look = vec4(mix(vec3(0.62, 0.95, 0.95), vec3(1.0), 0.3) * min(lum + beam * 0.9, 1.3), seen * (bubble > 0.5 ? 0.75 : mix(0.30, 0.85, clamp(beam, 0.0, 1.0))));

    float radius = bubble > 0.5 ? 0.014 + 0.020 * a.x : 0.006 + 0.010 * a.x * a.x;
    radius = max(radius, dist * Screen.w * 1.3); // never thinner than a pixel or two, or it would flicker
    vec3 view = rel / max(dist, 0.01), right = normalize(cross(view, vec3(0, 1, 0)) + vec3(1e-5)), up = cross(right, view);
    gl_Position = seen > 0.0 ? ViewProj * vec4(rel + (right * c.x + up * c.y) * radius, 1.0) : vec4(0.0, 0.0, -2.0, 1.0);
    q = c;
}
