#version 330
#extension GL_ARB_separate_shader_objects : require

// Vanilla terrain, redrawn for the water: either only what lies behind the surface, or only what a mirror would see.
#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:texture_sampling.glsl>
#include <minecraft:terrainglobals.glsl>
#ifdef WATER_AND_STUFF_MIRROR
#include <water-and-stuff:water.glsl>
#endif

uniform sampler2D Sampler0;
#ifdef WATER_AND_STUFF_BEHIND
uniform sampler2D WaterDepth;
#endif

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 texCoord0;
layout(location = 4) in float chunkVisibility;
layout(location = 0) out vec4 fragColor;

void main() {
#ifdef WATER_AND_STUFF_MIRROR
    // Undo the ordinary projection: that gives the mirrored position. Below the plane there means above water here.
    if (unproject(gl_FragCoord.xy * Screen.zw * 2.0, gl_FragCoord.z).y > Planar.x - 0.02) discard;
#endif
#ifdef WATER_AND_STUFF_BEHIND
    if (gl_FragCoord.z >= texelFetch(WaterDepth, ivec2(gl_FragCoord.xy), 0).r) discard;
#endif
    vec4 color = sampleNearest(Sampler0, texCoord0, 1.0f / TextureSize) * vertexColor;
#ifdef ALPHA_CUTOUT
    if (color.a < ALPHA_CUTOUT) discard;
#endif
    float fog = total_fog_value(sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd);
    color.rgb = mix(color.rgb, FogColor.rgb, max(fog, 1.0 - chunkVisibility));
#ifdef WATER_AND_STUFF_MIRROR
    color.a = 1.0;
#endif
    fragColor = color;
}
