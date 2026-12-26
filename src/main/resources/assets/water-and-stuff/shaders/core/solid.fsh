#version 330
#extension GL_ARB_separate_shader_objects : require

// A quarter-size copy of the scene for reflections to look at, with small holes filled. Leaves and grass are full of
// one-pixel gaps; a reflected ray would slip through them at random and flicker. Here each cell takes the nearest thing
// in it, so a tree is a solid shape. rgb = its average colour (linear), a = its depth (0 = sky).
#include <water-and-stuff:water.glsl>

uniform sampler2D SceneColor;
uniform sampler2D SceneDepth;
uniform sampler2D WaterDepth;
uniform sampler2D G0;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    ivec2 base = ivec2(gl_FragCoord.xy) * 4, last = ivec2(Screen.xy) - 1;
    float depth[25];
    float nearest = 0.0;
    for (int i = 0; i < 25; i++) {
        ivec2 p = min(base + ivec2(i % 5, i / 5), last);
        float d = texelFetch(SceneDepth, p, 0).r;
        // The bed below a pond is not something its surface can mirror.
        if (d > 0.0 && abs(texelFetch(G0, p, 0).y) > 0.5 && d < texelFetch(WaterDepth, p, 0).r) d = -1.0;
        depth[i] = d;
        nearest = max(nearest, d);
    }
    // One or two lone pixels are a drifting particle, not an object: look past them.
    int count = 0;
    float next = 0.0;
    for (int i = 0; i < 25; i++) {
        if (depth[i] >= nearest * 0.8) count++; else next = max(next, depth[i]);
    }
    if (count < 4) nearest = next;
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 25; i++) {
        if (depth[i] >= nearest * 0.8 && depth[i] <= nearest * 1.0001) sum += vec4(toLinear(texelFetch(SceneColor, min(base + ivec2(i % 5, i / 5), last), 0).rgb), 1.0);
    }
    fragColor = vec4(sum.rgb / max(sum.a, 1.0), nearest);
}
