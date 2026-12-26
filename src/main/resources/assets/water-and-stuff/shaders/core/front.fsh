#version 330
#extension GL_ARB_separate_shader_objects : require

// Over a shader pack's picture: brings back see-through things that are nearer than the water.
uniform sampler2D SceneColor;
uniform sampler2D AllDepth;
uniform sampler2D WaterDepth;
uniform sampler2D G2;
uniform sampler2D FrontTex;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    ivec2 px = ivec2(gl_FragCoord.xy);
    if (texelFetch(G2, px, 0).a <= 0.5 || texelFetch(AllDepth, px, 0).r <= texelFetch(WaterDepth, px, 0).r * 1.0005) discard;
    float pane = texelFetch(FrontTex, px, 0).a; // 0 for anything but glass, ice and the like
    fragColor = vec4(texelFetch(SceneColor, px, 0).rgb, pane > 0.0 ? pane : 1.0);
}
