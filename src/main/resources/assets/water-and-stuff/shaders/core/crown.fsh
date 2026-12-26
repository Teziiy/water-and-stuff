#version 330
#extension GL_ARB_separate_shader_objects : require

#include <water-and-stuff:optics.glsl>
#include <minecraft:sample_lightmap.glsl>

uniform sampler2D LightmapTex;
layout(location = 0) in vec3 relPos;
layout(location = 1) in vec4 sheet;
layout(location = 2) flat in vec2 lightUv;
layout(location = 0) out vec4 fragColor;

void main() {
    // Tearing: holes open near the rim first, then eat their way down until only strands are left.
    float around = sheet.x / TAU;
    vec3 a = noised(vec2(around * 18.0, sheet.y * 3.0 - sheet.z * 2.0 + sheet.w), vec2(18.0, 256.0));
    vec3 b = noised(vec2(around * 46.0, sheet.y * 7.0 - sheet.z * 4.0 + sheet.w), vec2(46.0, 256.0));
    float film = a.x * 0.62 + b.x * 0.38;
    float tear = smoothstep(0.10, 0.95, sheet.z) * (0.55 + 0.75 * sheet.y);
    float left = film - tear;
    if (left < 0.0) discard;
    float lip = 1.0 - smoothstep(0.0, 0.09, left); // surface tension thickens torn edges
    lip = max(lip, smoothstep(0.86, 1.0, sheet.y) * 0.8);

    vec3 view = normalize(relPos);
    vec3 n = normalize(cross(dFdx(relPos), dFdy(relPos)));
    if (dot(n, view) > 0.0) n = -n;
    n = normalize(n + vec3(a.y, b.z, a.z) * 0.35);
    vec3 light = toLinear(sample_lightmap(LightmapTex, lightUv).rgb);
    float fresnel = 0.05 + 0.95 * pow(1.0 - max(dot(n, -view), 0.0), 3.0);
    vec3 r = reflect(view, n);
    float glint = LightDir.w * (pow(max(dot(r, LightDir.xyz), 0.0), 90.0) * 1.6 + 0.12) * lightUv.y;
    vec3 color = skyLook(vec3(r.x, abs(r.y), r.z)) * light * (0.55 * fresnel + 0.55 * lip) + LightColor.rgb * glint + scatterColor(DEFAULT_TINT) * light * 0.8;
    float alpha = clamp(0.16 + fresnel * 0.42 + lip * 0.50 + glint * 0.4, 0.0, 0.92) * (1.0 - smoothstep(0.85, 1.0, sheet.z)) * smoothstep(0.0, 0.10, sheet.y + 0.03);
    fragColor = vec4(toGamma(color / max(alpha, 0.25)) * alpha, alpha);
}
