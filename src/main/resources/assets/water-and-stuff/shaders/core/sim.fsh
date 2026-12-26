#version 330
#extension GL_ARB_separate_shader_objects : require

// One step of the ripple simulation. r = height (blocks), g = vertical speed (blocks/s).
layout(std140) uniform SimStep {
    vec4 Window; // centre (mod 64), movement since last step
    vec4 Params; // dt, damping, rain, time
    vec4 Grid;   // texels per side, blocks per texel
};
uniform sampler2D RippleTex;
uniform sampler2D SurfaceTex;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const float SPEED2 = 2.6 * 2.6; // wave speed squared, (blocks/s)^2

float hash(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

void main() {
    int n = int(Grid.x);
    ivec2 t = ivec2(gl_FragCoord.xy);
    vec2 world = (vec2(t) + 0.5) * Grid.y;
    vec4 map = texelFetch(SurfaceTex, ivec2(world), 0);
    vec2 d = mod(world - Window.xy + 32.0, 64.0) - 32.0;
    vec2 before = abs(d + Window.zw);
    if (map.r == 0.0 || max(before.x, before.y) > 32.0) { // land, or water that just came into range
        fragColor = vec4(0.0);
        return;
    }
    vec4 c = texelFetch(RippleTex, t, 0);
    // Nine-point neighbourhood. Land and water at another height act as a wall: the wave sees its own height there and
    // so reflects.
    float lap = -20.0 * c.r, lapV = -20.0 * c.g;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            if (x == 0 && y == 0) continue;
            ivec2 q = (t + ivec2(x, y)) & (n - 1);
            float h = texelFetch(SurfaceTex, ivec2((vec2(q) + 0.5) * Grid.y), 0).r;
            vec4 s = h > 0.0 && abs(h - map.r) * 255.0 < 2.5 ? texelFetch(RippleTex, q, 0) : c;
            float w = (x == 0 || y == 0) ? 4.0 : 1.0;
            lap += s.r * w;
            lapV += s.g * w;
        }
    }
    float dt = Params.x;
    lap /= 6.0 * Grid.y * Grid.y;
    lapV /= 6.0;
    float v = c.g + SPEED2 * lap * dt + lapV * 0.035; // the last term removes single-texel jitter
    v *= exp(-Params.y * dt);

    // Rain: each block gets a drop at its own random moments and places.
    if (Params.z > 0.05 && map.a > 0.9) {
        vec2 cell = floor(world * 1.25);
        float beat = Params.w * 0.9 + hash(vec3(cell, 7.0));
        float slot = floor(beat);
        if (fract(beat) < 0.9 * dt * 1.01 && hash(vec3(cell, slot)) < Params.z) {
            vec2 at = (cell + 0.2 + 0.6 * vec2(hash(vec3(cell, slot + 0.3)), hash(vec3(cell, slot + 0.7)))) / 1.25;
            float r2 = dot(world - at, world - at) / (0.11 * 0.11);
            v -= 0.75 * (1.0 - r2 * 0.5) * exp(-r2 * 0.5);
        }
    }

    // Soft border so waves leaving the area are swallowed instead of bouncing back.
    float edge = max(abs(d.x), abs(d.y));
    float sponge = smoothstep(26.0, 31.5, edge);
    v *= 1.0 - sponge * 0.25;
    float h = (c.r + v * dt) * (1.0 - 0.12 * dt) * (1.0 - sponge * 0.2);

    fragColor = vec4(clamp(h, -0.4, 0.4), clamp(v, -6.0, 6.0), 0.0, 0.0);
}
