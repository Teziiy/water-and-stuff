#version 330
#extension GL_ARB_separate_shader_objects : require

// The picture in the settings menu: a small block world made of nothing but this shader, with the mod's real water in it.
// Colours, waves, foam, caustics, reflections and glints all come from the same code the game's water uses.
#include <water-and-stuff:beams.glsl>
#include <water-and-stuff:caustics.glsl>
#include <water-and-stuff:detail.glsl>

layout(std140) uniform Scene {
    vec4 Eye;       // xyz, half height of the view at distance 1
    vec4 Right;     // xyz, width / height
    vec4 Up;        // xyz, view: 0 sea, 1 pool, 2 under water
    vec4 Forward;   // xyz, 1 = show normal Minecraft water instead
    vec4 Drop;      // where the pebble falls: xz, seconds since it hit the water, how quickly rings fade
    vec4 Drop2;     // the one before it
    vec4 Tiles[9];  // where each block texture sits in the block atlas
};
uniform sampler2D OceanTex;
uniform sampler2D BlockTex;
uniform sampler2D ShaftTex;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const int AIR = -1, SAND = 0, STONE = 1, LOG = 2, LEAVES = 3, GRASS = 4, SIDE = 5, PLANKS = 6, STILL = 7, LOG_TOP = 8;
const float LEVEL = -0.11; // still water stands a little below the top of its block
const vec3 HORIZON = vec3(0.72, 0.84, 1.0);
const float PEBBLE = 0.13;

int scene() { return int(Up.w + 0.5); }

// ---- the block world -------------------------------------------------------------------------------------------------

/** Height of the ground: the first empty block above it. */
int ground(ivec2 c) {
    vec2 p = vec2(c) + 0.5;
    float bump = noised(p * 0.23 + 3.0, vec2(256.0)).x;
    if (scene() == 0) {
        float island = 3.3 - length((p - vec2(9.5, -17.0)) * vec2(0.85, 1.0)) * 0.52 + bump * 1.4;
        float reef = 1.8 - length(p - vec2(-15.0, -31.0)) * 0.62 + bump * 1.5;
        return int(floor(max(max(island, reef), -17.0 + bump * 4.0)));
    }
    if (scene() == 1) {
        float d = length((p - vec2(0.5, -3.0)) * vec2(0.72, 1.0)) + bump * 1.8;
        if (d > 7.0) return clamp(int(floor((-p.y - 13.0) * 0.28 + bump * 1.5)), 0, 3);
        return int(floor(mix(-1.0, -4.3, smoothstep(7.0, 2.4, d))));
    }
    float bank = -length(p - vec2(-8.0, -15.0)) * 0.8 + 3.0;
    return int(floor(max(-8.5 + bump * 3.0, bank)));
}

float tree(ivec3 c, ivec3 root) {
    ivec3 d = c - root;
    if (d.x == 0 && d.z == 0 && d.y >= 0 && d.y < 5) return 1.0;
    vec3 q = vec3(d) - vec3(0.0, 5.0, 0.0);
    return dot(q * vec3(1.0, 1.25, 1.0), q * vec3(1.0, 1.25, 1.0)) < 7.3 - 2.2 * hash12(vec2(d.xz) + float(d.y) * 7.0 + 31.0) ? 2.0 : 0.0;
}

int block(ivec3 c) {
    int s = scene();
    ivec3 root = s == 0 ? ivec3(9, ground(ivec2(9, -17)), -17) : s == 1 ? ivec3(-5, 0, -11) : ivec3(-8, ground(ivec2(-8, -15)), -15);
    if (c.y >= root.y && c.y < root.y + 9) {
        float t = tree(c, root);
        if (t > 1.5) return LEAVES;
        if (t > 0.5) return LOG;
        if (s == 1) {
            t = tree(c, ivec3(6, 0, -12));
            if (t > 1.5) return LEAVES;
            if (t > 0.5) return LOG;
        }
    }
    if (s == 0) {
        // A jetty: its posts show how high the waves climb.
        if (c.x >= -9 && c.x <= -4 && c.z <= -9 && c.z >= -11 && c.y == 1) return PLANKS;
        if ((c.x == -4 || c.x == -9) && (c.z == -9 || c.z == -11) && c.y < 1) return LOG;
    }
    if (s == 1 && c.x >= 3 && c.x <= 4 && c.z == -3 && c.y == -1 - (c.x & 1)) return STONE;
    int g = ground(c.xz);
    if (c.y >= g) return AIR;
    bool rock = noised(vec2(c.xz) * 0.31 + 9.0, vec2(256.0)).x > 0.70;
    if (s == 0) return rock && g < 0 || g < 2 && c.x < 0 ? STONE : SAND;
    if (s == 1) return g >= 0 ? (c.y == g - 1 ? GRASS : SAND) : rock ? STONE : SAND;
    return g > 0 && c.y == g - 1 ? GRASS : rock ? STONE : SAND;
}

struct Hit { float t; ivec3 cell; vec3 n; int kind; };

/** Walks from block to block along the ray until it runs into something. */
Hit trace(vec3 from, vec3 dir, float reach, int steps) {
    vec3 d = vec3(abs(dir.x) < 1e-5 ? 1e-5 : dir.x, abs(dir.y) < 1e-5 ? 1e-5 : dir.y, abs(dir.z) < 1e-5 ? 1e-5 : dir.z);
    ivec3 c = ivec3(floor(from)), way = ivec3(sign(d));
    vec3 each = abs(1.0 / d), next = (vec3(c) + max(sign(d), 0.0) - from) / d, n = vec3(0.0);
    float t = 0.0;
    for (int i = 0; i < steps; i++) {
        if (next.x < next.y && next.x < next.z) { t = next.x; next.x += each.x; c.x += way.x; n = vec3(-way.x, 0, 0); }
        else if (next.y < next.z) { t = next.y; next.y += each.y; c.y += way.y; n = vec3(0, -way.y, 0); }
        else { t = next.z; next.z += each.z; c.z += way.z; n = vec3(0, 0, -way.z); }
        if (t > reach || c.y > 11 && way.y > 0) break;
        if (c.y > 10) continue;
        int k = block(c);
        if (k != AIR) return Hit(t, c, n, k);
    }
    return Hit(1e6, c, vec3(0, 1, 0), AIR);
}

vec4 tile(int kind, vec2 uv, float footprint) {
    vec4 r = Tiles[kind];
    float lod = clamp(log2(max(footprint * 16.0, 1.0)), 0.0, 4.0);
    return textureLod(BlockTex, mix(r.xy, r.zw, clamp(fract(uv), 0.01, 0.99)), lod);
}

/** Colour of a block face in daylight, with the game's own shading per side. */
vec3 solid(Hit h, vec3 at, float dist) {
    vec2 uv = abs(h.n.y) > 0.5 ? at.xz : vec2(abs(h.n.x) > 0.5 ? at.z : at.x, -at.y);
    int kind = h.kind == GRASS && h.n.y < 0.5 ? SIDE : h.kind == LOG && abs(h.n.y) > 0.5 ? LOG_TOP : h.kind;
    vec4 t = tile(kind, uv, dist * Eye.w * 2.0 * Screen.w);
    vec3 c = t.rgb;
    if (kind == GRASS) c *= vec3(0.49, 0.74, 0.35);
    if (kind == LEAVES) c = mix(vec3(0.10, 0.18, 0.07), c * vec3(0.40, 0.66, 0.24), t.a);
    float side = h.n.y > 0.5 ? 1.0 : h.n.y < -0.5 ? 0.5 : abs(h.n.z) > 0.5 ? 0.8 : 0.6;
    return toLinear(c * side);
}

vec3 sky(vec3 d) {
    vec3 c = skyLook(d, HORIZON);
    if (d.y > 0.02) { // a few square clouds
        vec2 p = d.xz / d.y * 9.0 + vec2(fract(Weather.x / 3600.0) * 512.0, 0.0);
        float cloud = step(0.62, noised(floor(p / 3.0) * 0.42 + 7.0, vec2(256.0)).x);
        c = mix(c, vec3(0.93), cloud * 0.75 * smoothstep(0.02, 0.16, d.y));
    }
    return c + LightColor.rgb * smoothstep(0.9990, 0.9994, dot(d, LightDir.xyz)) * 3.0;
}

// ---- its water -------------------------------------------------------------------------------------------------------

/** Rings around one fallen pebble. x = height, yz = slope. */
vec3 rings(vec2 p, vec4 drop) {
    if (!on(F_RIPPLES) || drop.z < 0.0) return vec3(0.0);
    vec2 d = p - drop.xy;
    float r = max(length(d), 0.05), front = r - drop.z * 1.7;
    float a = 0.075 * exp(-drop.z * 0.75 * drop.w) * exp(-front * front * 1.6) / sqrt(1.0 + r) * smoothstep(0.0, 0.15, drop.z);
    float k = 7.5;
    return vec3(sin(front * k) * a, d / r * cos(front * k) * a * k);
}

vec3 allRings(vec2 p) {
    return scene() == 1 ? rings(p, Drop) + rings(p, Drop2) : vec3(0.0);
}

/** The sea lies flat close to the camera, exactly as it does around a swimmer in the game. */
float freedom(vec3 p) {
    return clamp(length(p - Eye.xyz) * 0.17, 0.05, 1.0);
}

float surfaceHeight(vec3 p) {
    if (!on(F_WAVES) || Forward.w > 0.5) return LEVEL;
    if (scene() == 0) return LEVEL + textureLod(OceanTex, p.xz / 256.0, smoothstep(24.0, 60.0, length(p - Eye.xyz))).x * freedom(p);
    return LEVEL + ambientWaves(p.xz, 0.0).x;
}

/** Where the ray meets the water, or a million if it does not before `reach`. */
float meetWater(vec3 dir, float reach) {
    if (scene() != 0 || !on(F_WAVES) || Forward.w > 0.5) {
        float t = (LEVEL - Eye.y) / dir.y;
        return t > 0.0 && t < reach ? t : 1e6;
    }
    float top = LEVEL + 3.2 * Sliders0.z, t = max((top - Eye.y) / min(dir.y, -1e-4), 0.0), before = t;
    if (Eye.y > top && dir.y > -1e-4) return 1e6;
    for (int i = 0; i < 90; i++) {
        vec3 p = Eye.xyz + dir * t;
        float gap = p.y - surfaceHeight(p);
        if (gap < 0.0) {
            float a = before, b = t;
            for (int k = 0; k < 6; k++) {
                float m = (a + b) * 0.5;
                vec3 q = Eye.xyz + dir * m;
                if (q.y < surfaceHeight(q)) b = m; else a = m;
            }
            return b < reach ? b : 1e6;
        }
        before = t;
        t += max(gap * 0.55, 0.03 + t * 0.006);
        if (t > min(reach, 420.0)) break;
    }
    return dir.y < -0.002 && reach > 1e5 ? min((LEVEL - Eye.y) / dir.y, 420.0) : 1e6;
}

/** Caustics on whatever lies under water. */
vec3 lit(vec3 c, vec3 at, float dist, float loss, float gain) {
    float depth = LEVEL - at.y;
    float k = LightDir.w * Sliders1.x * smoothstep(0.05, 0.9, depth) * exp(-max(depth, 0.0) * loss) * (1.0 - smoothstep(28.0, 70.0, dist));
    if (!on(F_CAUSTICS) || k < 0.01) return c;
    vec3 rel = at + CameraOffset - vec3(CameraBlockPos & 255); // undoes what wrapped() adds, so the game's camera plays no part
    return c * max(1.0 + caustics(rel, depth, dist * Eye.w * 2.0 * Screen.w, OceanTex) * k * gain, 0.0);
}

vec3 lit(vec3 c, vec3 at, float dist) {
    return lit(c, at, dist, 0.17, 0.85);
}

/** Beams stop where the island stands above the water. */
float openAbove(vec3 rel) {
    return smoothstep(7.2, 8.8, length((Eye.xyz + rel).xz - vec2(-8.0, -15.0)) + 4.6);
}

/** Nearest block at the waterline: distance, and the direction to it. */
vec3 bankAt(vec3 at) {
    ivec3 c = ivec3(floor(at.x), -1, floor(at.z));
    vec2 f = at.xz - vec2(c.xz);
    vec3 best = vec3(9.0, 0.0, 0.0);
    if (f.x < 0.2 && block(c - ivec3(1, 0, 0)) != AIR) best = vec3(f.x, -1, 0);
    if (1.0 - f.x < min(0.2, best.x) && block(c + ivec3(1, 0, 0)) != AIR) best = vec3(1.0 - f.x, 1, 0);
    if (f.y < min(0.2, best.x) && block(c - ivec3(0, 0, 1)) != AIR) best = vec3(f.y, 0, -1);
    if (1.0 - f.y < min(0.2, best.x) && block(c + ivec3(0, 0, 1)) != AIR) best = vec3(1.0 - f.y, 0, 1);
    return best;
}

/** What a ray finds above the water. */
vec3 above(vec3 from, vec3 dir, bool blocks) {
    if (blocks) {
        Hit h = trace(from, dir, 60.0, 56);
        if (h.kind != AIR) return solid(h, from + dir * h.t, h.t);
    }
    return sky(dir);
}

/** What a ray finds below the water, already lit and tinted by the water in between. */
vec3 below(vec3 from, vec3 dir, float eyeDist, vec3 own, vec3 light, out float thickness) {
    Hit h = trace(from, dir, 40.0, 48);
    thickness = h.kind != AIR ? h.t : 60.0;
    vec3 at = from + dir * thickness;
    vec3 c = h.kind != AIR ? lit(solid(h, at, eyeDist + thickness), at, eyeDist + thickness) : vec3(0.0);
    return throughWater(c, thickness, DEFAULT_TINT, light, own);
}

vec3 normalWater(vec3 behind, vec3 at, float dist) {
    vec4 t = tile(STILL, at.xz, dist * Eye.w * 2.0 * Screen.w);
    return toLinear(mix(toGamma(behind), t.rgb * vec3(0.247, 0.463, 0.894), t.a));
}

vec3 waterFromAbove(vec3 view, float dist) {
    vec3 at = Eye.xyz + view * dist;
    float unused;
    if (Forward.w > 0.5) {
        Hit h = trace(at, view, 40.0, 48);
        return normalWater(h.kind != AIR ? solid(h, at + view * h.t, dist + h.t) : toLinear(HORIZON) * 0.3, at, dist);
    }
    vec2 p = at.xz;
    float footprint = dist * Eye.w * 2.0 * Screen.w, across = footprint;
    footprint /= max(-view.y, 0.02); // stretched towards the horizon
    float openness = scene() == 0 ? 1.0 : 0.0, sea = swell(openness) * wavy();
    float rough = restless(openness, sea), crest = 0.0, foam = 0.0, free = freedom(at);
    vec2 slope = ambientWaves(p, openness).yz * (1.0 - sea) * (1.0 - smoothstep(60.0, 220.0, dist) * 0.75) + allRings(p).yz;
    if (sea > 0.0) {
        vec4 o = textureLod(OceanTex, p / 256.0, log2(max(sqrt(footprint * across) * 2.6, 0.01)));
        o.x *= free;
        slope += o.yz * sea * 1.05 * mix(0.45, 1.0, free);
        crest = clamp(o.x * 0.40 + 0.38 + o.a * 0.25, 0.0, 1.0) * sea;
        if (on(F_FOAM)) foam = foamCover(p + slope * 0.8, o.a * sea * mix(0.35, 1.0, free) * Sliders1.y, footprint);
    }
    float rim = 0.0;
    if (on(F_MENISCUS) && dist < 24.0) {
        vec3 bank = bankAt(at);
        rim = exp(-bank.x * 24.0) * (1.0 - smoothstep(9.0, 22.0, dist)) * (1.0 - smoothstep(0.006, 0.02, across));
        slope += bank.yz * rim * 0.40;
    }
    if (on(F_NORMALS)) {
        float fine = sea * (1.0 - smoothstep(0.05, 0.13, footprint));
        if (fine > 0.0) slope += noised(p * 6.0 + vec2(scroll(-7.0, 1536.0), scroll(9.0, 1536.0)), vec2(1536.0)).yz * 0.12 * fine;
        if (foam < 0.95) slope += detailSlope(p, vec2(0.0), footprint) * (1.0 + rough * 1.5 + sea * 3.4);
    }
    vec3 n = normalize(vec3(-slope.x, 1.0, -slope.y));
    vec3 light = vec3(1.0), warmth = mix(LightColor.rgb, vec3(1.0), 0.25);
    float peak = mix(0.52, crest, smoothstep(0.36, 0.6, rough)), thickness = 60.0;

    vec3 body;
    if (on(F_TRANSMISSION)) {
        // The game bends the view by the tilt of the surface alone, so the bed stays where the blocks really are.
        vec3 into = view;
        if (on(F_REFRACTION)) {
            float reach = min(trace(at - vec3(0, 0.002, 0), view, 40.0, 40).t, 40.0);
            into = view * reach + (vec3(0, 1, 0) - n) * min(reach, 4.0) * 1.1;
            into.y = min(into.y, -0.02);
        }
        body = below(at - vec3(0, 0.002, 0), normalize(into), dist, mix(scatterColor(DEFAULT_TINT), seaColor(DEFAULT_TINT, peak), openness), light * warmth, thickness);
    } else {
        body = dye(toLinear(vec3(0.05, 0.60, 0.72)));
    }
    body = waveLight(body, n, view, rough, peak, thickness, DEFAULT_TINT, light * warmth);

    float c = clamp(dot(normalize(mix(vec3(0, 1, 0), n, mix(0.5, 0.9, smoothstep(0.36, 1.0, rough)))), -view), 0.0, 1.0);
    float fresnel = on(F_FRESNEL) ? mirrored(c, rough) : 0.35;
    fresnel = clamp(fresnel * Sliders0.w, 0.0, 1.0);
    vec3 r = reflect(view, n), color = body;
    if (r.y < 0.02) r = normalize(r + vec3(0, 0.03 - r.y, 0));
    if (on(F_REFLECTION) || on(F_FRESNEL)) {
        vec3 seen = sky(r);
        seen = skyInWater(seen, rough);
        if (on(F_REFLECTION)) {
            Hit h = trace(at + vec3(0, 0.01, 0), r, 60.0, 56);
            if (h.kind != AIR) seen = solid(h, at + r * h.t, dist + h.t);
        }
        color = mix(body, seen, fresnel);
    }
    if (on(F_SPECULAR)) color += LightColor.rgb * glint(r, n, view, rough, dist, fresnel) * (1.0 - rim) * (1.0 - foam * 0.7);
    if (on(F_MENISCUS)) color = mix(color, body * 1.15 + light * 0.10, rim * 0.30);
    if (foam > 0.0) color = mix(color, foamColor(n, light, warmth), foam * 0.92);
    return mix(color, toLinear(HORIZON), smoothstep(110.0, 400.0, dist));
}

vec3 waterFromBelow(vec3 view, float dist) {
    vec3 at = Eye.xyz + view * dist;
    vec2 slope = ambientWaves(at.xz, 0.3).yz;
    if (on(F_NORMALS)) slope += detailSlope(at.xz, vec2(0.0), dist * Eye.w * 2.0 * Screen.w / max(view.y, 0.05)) * 1.6;
    vec3 n = normalize(vec3(slope.x, -1.0, slope.y));
    if (Forward.w > 0.5 || !on(F_UNDERWATER)) return normalWater(above(at + vec3(0, 0.01, 0), view, true), at, dist);
    float c = clamp(dot(n, -view), 0.0, 1.0), fresnel = on(F_FRESNEL) ? aroundWindow(c) : 0.35;
    fresnel = clamp(fresnel * Sliders0.w, 0.0, 1.0);
    vec3 out_ = refract(view, n, 1.33);
    if (!on(F_REFRACTION) || dot(out_, out_) < 0.1) out_ = view;
    vec3 body = above(at + vec3(0, 0.01, 0), normalize(out_), true);
    float lively = textureLod(ShaftTex, at.xz / 64.0, clamp(log2(max(dist * 0.08, 1.0)), 0.0, 3.0)).r * LightDir.w;
    body = body * vec3(0.95, 1.15, 1.05) * (0.95 + 0.55 * lively) + sunThrough(view, n);
    vec3 r = reflect(view, n), glow = veil(r, Under.x, DEFAULT_TINT, vec3(1.0), vec3(0.0)), mirror = glow * (0.85 + 0.75 * lively);
    if (on(F_REFLECTION)) {
        Hit h = trace(at - vec3(0, 0.01, 0), r, 40.0, 40);
        if (h.kind != AIR) mirror = throughSea(solid(h, at + r * h.t, dist + h.t), h.t, glow, DEFAULT_TINT);
    }
    return mix(body, mirror, fresnel);
}

// ---- splashes --------------------------------------------------------------------------------------------------------

/** Lays a small ball over the picture. Returns how much of the pixel it covers. */
float ball(vec3 view, vec3 at, float radius, float limit, out vec3 n) {
    float t = dot(at - Eye.xyz, view);
    vec3 off = Eye.xyz + view * t - at;
    float r = length(off), px = t * Eye.w * 2.0 * Screen.w;
    n = normalize(off / radius - view * sqrt(max(1.0 - r * r / (radius * radius), 0.0)));
    return t > 0.0 && t < limit ? clamp((radius - r) / max(px, 1e-4) + 0.5, 0.0, 1.0) : 0.0;
}

vec3 splashes(vec3 color, vec3 view, float limit) {
    vec3 n;
    float t = Drop.z;
    if (t < 0.0) { // the pebble on its way down
        float fall = 4.9 * t * t;
        float k = ball(view, vec3(Drop.x, LEVEL + fall, Drop.y), PEBBLE, limit, n);
        return mix(color, vec3(0.13) * (0.4 + 0.6 * max(n.y, 0.0)), k);
    }
    if (Sliders1.z <= 0.0 || t > 1.4) return color;
    vec3 centre = vec3(Drop.x, LEVEL, Drop.y);
    float near = dot(centre - Eye.xyz, view);
    if (length(Eye.xyz + view * near - centre) > 2.6) return color; // nowhere near it
    int many = int(34.0 * min(Sliders1.z, 2.0));
    for (int i = 0; i < many; i++) {
        vec2 h = hash22(vec2(float(i) * 1.7, floor(Drop.x * 13.0) + 5.0)), h2 = hash22(vec2(float(i) * 3.1 + 40.0, floor(Drop.y * 13.0)));
        float a = h.x * TAU, up = 2.0 + 2.9 * h.y, out_ = 0.45 + 0.9 * h2.x;
        vec3 at = centre + vec3(cos(a) * (0.10 + out_ * t), up * t - 4.9 * t * t, sin(a) * (0.10 + out_ * t));
        if (at.y < LEVEL) continue;
        float k = ball(view, at, 0.022 + 0.030 * h2.y, limit, n);
        if (k <= 0.0) continue;
        float edge = 1.0 - max(dot(n, -view), 0.0);
        color = mix(color, vec3(0.72, 0.95, 0.93) * (0.35 + 0.55 * edge + step(0.93, dot(n, normalize(LightDir.xyz - view))) * 1.2), k * 0.85);
    }
    // The thin crown of water that stands up for a moment after the hit.
    float grow = smoothstep(0.0, 0.10, t), gone = 1.0 - smoothstep(0.16, 0.42, t), tall = 0.62 * grow * gone * min(Sliders1.z, 1.5), wide = 0.16 + 0.75 * t;
    if (tall > 0.02) {
        vec2 o = Eye.xz - centre.xz, d = view.xz;
        float a = dot(d, d), b = dot(o, d), c = dot(o, o) - wide * wide, q = b * b - a * c;
        if (q > 0.0) {
            for (int i = 0; i < 2; i++) {
                float at = (-b + (i == 0 ? sqrt(q) : -sqrt(q))) / a;
                vec3 p = Eye.xyz + view * at - centre;
                float turn = atan(p.z, p.x), rim = tall * (0.72 + 0.28 * sin(turn * 9.0 + Drop.x));
                if (at > 0.0 && at < limit && p.y > 0.0 && p.y < rim) {
                    float lip = smoothstep(rim * 0.7, rim, p.y);
                    color = mix(color, vec3(0.75, 0.96, 0.96), (0.16 + 0.55 * lip) * gone);
                }
            }
        }
    }
    return color;
}

void main() {
    vec2 q = texCoord * 2.0 - 1.0;
    vec3 view = normalize(Forward.xyz + Right.xyz * q.x * Eye.w * Right.w + Up.xyz * q.y * Eye.w);
    Hit h = trace(Eye.xyz, view, 90.0, 110);
    vec3 color;
    if (scene() == 2) {
        float t = meetWater(view, h.t), d = min(t, h.t);
        vec3 at = Eye.xyz + view * h.t;
        if (t < h.t) color = waterFromBelow(view, t);
        else if (h.kind != AIR) color = on(F_UNDERWATER) && Forward.w < 0.5 ? lit(solid(h, at, h.t) * 0.55, at, h.t, 0.10, 1.2) : solid(h, at, h.t);
        else { color = vec3(0.0); d = 200.0; }
        if (Forward.w > 0.5 || !on(F_UNDERWATER)) color = mix(color, toLinear(vec3(0.02, 0.10, 0.38)), smoothstep(-4.0, 24.0, d)); // the game's flat blue fog
        else {
            color = throughSea(color, d, veil(view, Under.x, DEFAULT_TINT, vec3(1.0), vec3(0.0)), DEFAULT_TINT);
            float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
            vec3 more = beams(view, d, Eye.xyz, DEFAULT_TINT, jitter, ShaftTex) * 0.8, seen = min(toGamma(color), 1.0);
            color = toLinear(seen + more * (1.0 - seen));
        }
    } else {
        float t = meetWater(view, h.t);
        color = t < 1e5 ? waterFromAbove(view, t) : h.kind != AIR ? solid(h, Eye.xyz + view * h.t, h.t) : sky(view);
        if (scene() == 1) color = splashes(color, view, min(t, h.t));
    }
    // A touch of noise hides the steps between nearly equal colours.
    fragColor = vec4(toGamma(color) + (hash12(gl_FragCoord.xy) - 0.5) / 255.0, 1.0);
}
