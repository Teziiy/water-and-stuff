#version 330
#extension GL_ARB_separate_shader_objects : require

// Sun beams at half size: rgb = their light, a = how far one looks here. composite.fsh lays them over the picture.
#include <water-and-stuff:beams.glsl>
#include <water-and-stuff:waves.glsl>

uniform sampler2D SceneDepth;
uniform sampler2D SurfaceTex;
uniform sampler2D ShaftTex;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

float openAbove(vec3 rel) {
    vec2 d = abs(rel.xz - SimRect.xy);
    float known = SimRect.w * (1.0 - smoothstep(24.0, 30.0, max(d.x, d.y))) * (1.0 - smoothstep(6.5, 9.0, Under.x));
    if (known <= 0.0) return 1.0;
    vec4 map = textureLod(SurfaceTex, wrapped(rel).xz / 64.0, 0.0); // smoothed, so shadows have soft edges
    return mix(1.0, smoothstep(0.25, 0.85, map.a), known);
}

void main() {
    ivec2 px = min(ivec2(gl_FragCoord.xy) * 2, ivec2(Screen.xy) - 1);
    float depth = texelFetch(SceneDepth, px, 0).r;
    vec3 far = unproject((vec2(px) + 0.5) * Screen.zw, depth > 0.0 ? depth : 1e-4);
    float dist = depth > 0.0 ? length(far) : 200.0;
    int packed_ = int(CameraLight.z + 0.5);
    vec3 tint = vec3(packed_ >> 16 & 255, packed_ >> 8 & 255, packed_ & 255) / 255.0;
    // A fixed, very even scatter of starting points hides the steps without shimmering.
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    fragColor = vec4(beams(normalize(far), dist, wrapped(vec3(0.0)), tint, jitter, ShaftTex), dist);
}
