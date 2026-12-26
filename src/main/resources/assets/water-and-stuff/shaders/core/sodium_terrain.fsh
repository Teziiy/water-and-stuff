#version 460 core

// Sodium's see-through terrain, redrawn for the water: only what lies behind the surface, or only what is in front of it.
#include <sodium:globals.glsl>
#include <sodium:fog.glsl>

layout(location = 0) in vec4 v_Color;
layout(location = 1) in vec2 v_TexCoord;
layout(location = 2) in vec2 v_FragDistance;
layout(location = 3) in float v_fadeFactor;
layout(location = 0) out vec4 fragColor;

uniform sampler2D u_BlockTex;
uniform sampler2D WaterDepth;

void main() {
    float water = texelFetch(WaterDepth, ivec2(gl_FragCoord.xy), 0).r;
#ifdef WATER_AND_STUFF_FRONT
    if (gl_FragCoord.z <= water) discard;
#else
    if (gl_FragCoord.z >= water) discard;
#endif
    // Sharp pixels with softened edges, as Sodium itself does it.
    vec2 texel = v_TexCoord / u_TexelSize, size = sqrt(dFdx(v_TexCoord) * dFdx(v_TexCoord) + dFdy(v_TexCoord) * dFdy(v_TexCoord));
    vec2 centre = round(texel) - 0.5, off = clamp((texel - centre - 0.5) * u_TexelSize / size + 0.5, 0.0, 1.0);
    vec4 color = textureGrad(u_BlockTex, (centre + off) * u_TexelSize, dFdx(v_TexCoord), dFdy(v_TexCoord)) * v_Color;
#ifdef WATER_AND_STUFF_FRONT
    color.a = max(color.a, 0.01); // even the clear middle of a pane has to be known as glass
#elif defined(ALPHA_CUTOUT)
    if (color.a < ALPHA_CUTOUT) discard;
#endif
    float fog = max(linear_fog_value(v_FragDistance.y, u_EnvironmentFog.x, u_EnvironmentFog.y), linear_fog_value(v_FragDistance.x, u_RenderFog.x, u_RenderFog.y));
    color.rgb = mix(color.rgb, u_FogColor.rgb, max(fog, 1.0 - v_fadeFactor));
    fragColor = color;
}
