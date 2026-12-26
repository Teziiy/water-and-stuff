#version 330
#extension GL_ARB_separate_shader_objects : require

// The final water picture: what you see through it, plus what it mirrors, plus sun glints.
#include <water-and-stuff:underwater.glsl>
#include <water-and-stuff:caustics.glsl>
#include <minecraft:sample_lightmap.glsl>

uniform sampler2D SceneColor;
uniform sampler2D SceneDepth;
uniform sampler2D WaterDepth;
uniform sampler2D G0;
uniform sampler2D G1;
uniform sampler2D G2;
uniform sampler2D ReflectionTex;
uniform sampler2D ExitTex; // under water: the sun beams instead
uniform sampler2D RippleTex;
uniform sampler2D SurfaceTex;
uniform sampler2D LightmapTex;
uniform sampler2D SkyTex; // under water: the light pattern of the surface instead

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

vec2 project(vec3 p) {
    vec4 c = ViewProj * vec4(p, 1.0);
    return c.xy / max(c.w, 0.01) * 0.5 + 0.5;
}

/** True when nothing at `uv` sticks out in front of the water, so blocks above the surface never smear into it. */
bool behindWater(vec2 uv, float waterD) {
    vec2 h = Screen.zw * 0.75;
    float d = max(max(textureLod(SceneDepth, uv + h, 0.0).r, textureLod(SceneDepth, uv - h, 0.0).r),
        max(textureLod(SceneDepth, uv + vec2(h.x, -h.y), 0.0).r, textureLod(SceneDepth, uv + vec2(-h.x, h.y), 0.0).r));
    return d < waterD && all(greaterThan(uv, vec2(0.0))) && all(lessThan(uv, vec2(1.0)));
}

/** Half-resolution reflections with a small blur, never mixing in pixels that are not water. */
vec4 reflection(vec2 uv) {
    vec2 size = vec2(textureSize(ReflectionTex, 0));
    vec2 p = uv * size - 0.25;
    ivec2 i = ivec2(floor(p));
    vec2 f = p - vec2(i);
    vec4 sum = vec4(0.0);
    float w = 1e-4;
    for (int y = -2; y <= 3; y++) {
        for (int x = -1; x <= 2; x++) {
            vec2 d = abs(vec2(x, y) - f);
            float q = max(2.0 - d.x, 0.0) * max(2.4 - d.y, 0.0);
            if (q <= 0.0) continue;
            vec4 s = texelFetch(ReflectionTex, clamp(i + ivec2(x, y), ivec2(0), ivec2(size) - 1), 0);
            q *= step(-0.5, s.a);
            sum += s * q;
            w += q;
        }
    }
    return sum / w;
}

vec3 seen(vec2 uv) {
    return toLinear(textureLod(SceneColor, uv, 0.0).rgb);
}

/** Lights up the bed. `surfaceY` is the water level above it, `sky` how open that water is to the sky. */
vec3 lit(vec3 color, vec3 at, float surfaceY, float sky, float loss, float gain) {
    float depth = surfaceY - at.y;
    float d = length(at);
    float k = LightDir.w * Sliders1.x * smoothstep(0.55, 0.95, sky) * smoothstep(0.05, 0.9, depth) * exp(-max(depth, 0.0) * loss) * smoothstep(0.02, 0.30, LightDir.y) * (1.0 - smoothstep(28.0, 70.0, d));
    if (!on(F_CAUSTICS) || k < 0.01) return color;
    return color * max(1.0 + caustics(at, depth, d * Screen.w * 1.6, RippleTex) * k * gain, 0.0);
}

vec3 lit(vec3 color, vec3 at, float surfaceY, float sky) {
    return lit(color, at, surfaceY, sky, 0.17, 0.85);
}

/** Lays the half-size sun beams over the picture: smooths out their grain, but never across the edge of a block. */
vec3 withBeams(vec3 color, float dist) {
    if (Under.z <= 0.0) return color;
    vec2 p = gl_FragCoord.xy * 0.5 - 0.25; // each half-size pixel stands for the first of its four
    ivec2 i = ivec2(floor(p + 0.5)), last = textureSize(ExitTex, 0) - 1;
    vec2 f = p - vec2(i);
    vec3 sum = vec3(0.0);
    float w = 1e-4, near = 1.0 / (0.08 * dist + 0.1);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec4 s = texelFetch(ExitTex, clamp(i + ivec2(x, y), ivec2(0), last), 0);
            vec2 d = abs(vec2(x, y) - f);
            float q = (1.5 - d.x) * (1.5 - d.y) / (1.0 + abs(s.a - dist) * near);
            sum += s.rgb * q;
            w += q;
        }
    }
    color = min(color, 1.0);
    return color + sum / w * (1.0 - color) + (hash12(gl_FragCoord.xy) - 0.5) / 255.0; // the noise hides steps between equal shades
}

void main() {
    ivec2 px = ivec2(gl_FragCoord.xy);
    vec4 b2 = texelFetch(G2, px, 0);
    if (Sliders1.w > 0.5) { // debug view of the buffers
        int v = int(Sliders1.w + 0.5);
        vec4 t = v == 1 ? texelFetch(G0, px, 0) * 0.5 + 0.5 : v == 2 ? texelFetch(G1, px, 0) : v == 3 ? b2 : v == 4 ? b2.aaaa
            : v == 5 ? texelFetch(SceneColor, px, 0) : v == 6 ? sqrt(max(reflection(texCoord), 0.0)) : v == 8 ? vec4(textureLod(RippleTex, texCoord * vec2(1.7778, 1.0), 0.0).rgb * vec3(5.0, 0.5, 1.0) + vec3(0.5, 0.5, 0.0), 1.0)
            : v == 9 ? textureLod(SurfaceTex, texCoord * vec2(1.7778, 1.0), 0.0) : vec4(texelFetch(WaterDepth, px, 0).r * 20.0);
        fragColor = vec4(t.rgb, 1.0);
        return;
    }
    bool water = b2.a > 0.5;
    bool under = Mode.y == 1 && on(F_UNDERWATER);
    if (!water && !under) discard;

    float sceneD = texelFetch(SceneDepth, px, 0).r;
    int packed_ = int(CameraLight.z + 0.5);
    vec3 eyeTint = vec3(packed_ >> 16 & 255, packed_ >> 8 & 255, packed_ & 255) / 255.0;
    vec3 day = vec3(0.0), lamp = vec3(0.0);
    if (under) {
        day = toLinear(sample_lightmap(LightmapTex, vec2(0.0, 1.0)).rgb);
        lamp = vec3(1.0, 0.86, 0.66) * CameraLight.y * CameraLight.y;
    }
    if (!water) {
        // Camera under water, looking at something other than the surface.
        float d = sceneD > 0.0 ? length(unproject(texCoord, sceneD)) : 200.0;
        vec3 c = seen(texCoord), dir = normalize(unproject(texCoord, 0.5));
        if (sceneD > 0.0) {
            // The level overhead: from the ripple map where it knows, otherwise assume a few blocks up.
            vec3 at = unproject(texCoord, sceneD);
            vec4 map = SimRect.w > 0.0 && simFade(at) > 0.0 ? texelFetch(SurfaceTex, ivec2(floor(wrapped(at).xz)) & 63, 0) : vec4(0.0);
            float level = map.r > 0.0 ? SurfRect.x + (map.r * 255.0 - 1.0) / 8.0 - 20.0 : Under.x;
            c = lit(c, at, level, map.r > 0.0 ? map.a : Under.y, 0.07, 1.5);
        }
        fragColor = vec4(withBeams(toGamma(throughSea(c, d, veil(dir, Under.x, eyeTint, day, lamp), eyeTint)), d), 1.0);
        return;
    }

    float waterD = texelFetch(WaterDepth, px, 0).r;
    vec3 pos = unproject(texCoord, waterD);
    vec4 b0 = texelFetch(G0, px, 0);
    vec4 b1 = texelFetch(G1, px, 0);
    if (under) b1.rgb = eyeTint; // one colour all round, or a line would show at the horizon
    float dist = length(pos);
    vec3 view = pos / dist;
    vec3 n = normalize(b0.xyz);
    float side = dot(n, view) > 0.0 ? -1.0 : 1.0;
    n *= side;
    vec3 flat_ = abs(n.y) > 0.5 ? vec3(0, sign(n.y), 0) : (abs(n.x) > abs(n.z) ? vec3(sign(n.x), 0, 0) : vec3(0, 0, sign(n.z)));
    vec3 light = toLinear(sample_lightmap(LightmapTex, vec2(b2.r, b1.a)).rgb);
    vec3 bed = sceneD > 0.0 ? unproject(texCoord, sceneD) : view * 300.0;
    float thickness = max(length(bed) - dist, 0.0);
    bool fall = b2.b > 0.9;
    bool film = !fall && b2.b > 0.7; // a wave running up the land
    float foam = b2.g > 0.49 ? b2.g * 2.0 - 1.0 : 0.0;
    float rim = b2.g > 0.49 ? 0.0 : b2.g / 0.45;
    float ocean = clamp((b2.a - 0.6) * 2.5, 0.0, 1.0);
    float peak = abs(b0.y) > 0.5 && !fall ? mix(0.52, film ? (b2.b - 0.72) / 0.16 : b2.b * 2.0, smoothstep(0.36, 0.6, b0.a)) : 0.0; // height within the ocean waves
    // Free-standing water ends before the scenery behind it.
    float exitD = texelFetch(ExitTex, px, 0).r;
    float exitDist = exitD > 0.0 && !under ? max(length(unproject(texCoord, exitD)) - dist, 0.0) : 1000.0;
    thickness = min(thickness, exitDist);

    // Transmission and refraction: look up the copied scene, nudged by the surface tilt. Deeper water bends more.
    vec2 uv = texCoord;
    if (on(F_REFRACTION)) {
        vec3 bend = flat_ - n;
        float reach = min(thickness, 4.0);
        vec2 to = project(pos + view * reach + bend * reach * 1.1);
        for (int i = 0; i < 3; i++) {
            // Nor may the sea show the wet sand beside it, or the other way round.
            float kind = textureLod(G2, to, 0.0).b;
            if (behindWater(to, waterD) && (kind > 0.7 && kind < 0.9) == film) { uv = to; break; }
            to = mix(texCoord, to, 0.4);
        }
        float d = textureLod(SceneDepth, uv, 0.0).r;
        bed = d > 0.0 ? unproject(uv, d) : view * 300.0;
        thickness = min(max(length(bed) - dist, 0.0), exitDist);
    }
    if (fall) thickness = min(thickness, 1.2);

    // A low sun is orange, so the water it lights up loses its blue.
    vec3 warmth = mix(mix(LightColor.rgb, vec3(1.0), 0.25) * mix(0.45, 1.0, smoothstep(0.05, 0.45, SunDir.y)), vec3(1.0), LightColor.w);
    vec3 body;
    if (on(F_TRANSMISSION)) {
        body = seen(uv);
        if (!under && !fall) {
            // Ground above the still sea is land a wave has flooded, seen through the film on it or through the sea beside it.
            // Wet ground is darker, and water this shallow still has to look like the sea it came from.
            float flooded = Beach.w > 0.5 && ocean > 0.0 && abs(b0.y) > 0.5 && length(bed) < 60.0 ? smoothstep(0.0, 0.09, bed.y - Beach2.y) : 0.0;
            body = lit(body, bed, pos.y, b1.a) * mix(1.0, mix(0.86, 1.0, smoothstep(0.0, 0.4, thickness)), flooded);
            thickness += flooded * mix(0.6, 1.8, smoothstep(0.0, 0.35, pos.y - bed.y));
        }
        if (under) {
            // Out through the surface: a touch brighter than the sky itself, and rippling with light.
            float lively = textureLod(SkyTex, wrapped(pos).xz / 64.0, clamp(log2(max(dist * 0.08, 1.0)), 0.0, 3.0)).r;
            body = body * vec3(0.95, 1.15, 1.05) * (0.95 + 0.55 * lively * LightDir.w);
            if (sceneD == 0.0) body += sunThrough(view, n) * Under.y;
        } else body = throughWater(body, thickness, b1.rgb, light * warmth, mix(scatterColor(b1.rgb), seaColor(b1.rgb, peak), fall ? 0.0 : ocean));
    } else {
        body = dye(toLinear(vec3(0.05, 0.60, 0.72))) * light;
    }

    // On open or stormy water, wave faces turned towards you show more of the sea's own colour than their backs.
    float rough = fall ? 0.0 : b0.a;
    if (!under && !fall) {
        body = waveLight(body, n, view, rough, peak, thickness, b1.rgb, light * warmth);
    }

    // Averaged tilt: single ripples must not flick between clear and mirror.
    float c = clamp(dot(normalize(mix(flat_, n, under ? 1.0 : fall ? 0.0 : mix(0.5, 0.9, smoothstep(0.36, 1.0, b0.a)))), -view), 0.0, 1.0);
    float fresnel = under ? aroundWindow(c) : mirrored(c, rough);
    if (!on(F_FRESNEL)) fresnel = 0.35;
    fresnel = clamp(fresnel * Sliders0.w, 0.0, 1.0);
    if (fall) fresnel = min(fresnel, 0.30); // falling water is too rough to mirror

    vec3 r = reflect(view, n);
    if (dot(r, flat_) < 0.02) r = normalize(r + flat_ * (0.03 - dot(r, flat_)));
    vec3 color = body;
    if (on(F_REFLECTION) || on(F_FRESNEL)) {
        // Fine ripples smear reflections mostly up and down, as seen on real water.
        vec3 right = normalize(vec3(-view.z, 0.0, view.x) + 1e-5);
        vec3 off = n - flat_;
        vec2 tilt = vec2(dot(off, right), -dot(off, vec3(right.z, 0.0, -right.x))) * vec2(0.03, 0.05) * mix(0.06, 1.0, smoothstep(0.05, 0.55, abs(dot(flat_, view))));
        vec3 miss = under ? veil(r, Under.x, b1.rgb, day, lamp) * (0.85 + 0.75 * textureLod(SkyTex, wrapped(pos).xz / 64.0, clamp(log2(max(dist * 0.08, 1.0)), 0.0, 3.0)).r * LightDir.w) : mix(light * 0.02, skyLook(r), smoothstep(0.15, 0.9, b1.a));
        if (!under) miss = skyInWater(miss, rough);
        vec4 hit = on(F_REFLECTION) || on(F_PLANAR) ? reflection(texCoord + tilt) : vec4(0.0);
        if (under) hit.rgb = throughSea(hit.rgb, 3.0, veil(r, Under.x, b1.rgb, day, lamp) * hit.a, b1.rgb);
        color = mix(body, hit.rgb + miss * (1.0 - hit.a), fresnel);
    }

    if (on(F_SPECULAR) && !under && !fall && LightDir.w > 0.0) {
        color += LightColor.rgb * glint(r, n, view, rough, dist, fresnel) * smoothstep(0.75, 0.97, b1.a) * (1.0 - rim) * (1.0 - foam * 0.7) * (film ? 0.12 : 1.0);
    }

    // Meniscus: water climbs a few centimetres up whatever it touches. The curved rim catches a little sky.
    if (on(F_MENISCUS) && !fall && !film) {
        float contact = max(rim, (1.0 - smoothstep(0.0, 0.09, thickness)) * step(0.5, abs(flat_.y)) * step(0.0, sceneD - 1e-9) * (1.0 - smoothstep(3.0, 7.0, dist)));
        contact *= 1.0 - smoothstep(5.0, 13.0, dist);
        color = mix(color, body * 1.15 + light * 0.10, contact * 0.30);
    }

    // The water shows through where the foam is thin.
    if (foam > 0.0 && !under) color = mix(color, foamColor(n, light, warmth), foam * 0.92);

    if (under) color = throughSea(color, dist, veil(view, Under.x, b1.rgb, day, lamp), b1.rgb);

    if (under) {
        fragColor = vec4(withBeams(toGamma(color), dist), 1.0);
        return;
    }

    // Same distance fog as the terrain around it.
    float env = linear_fog_value(dist, FogEnvironmentalStart, FogEnvironmentalEnd);
    float far = linear_fog_value(fog_cylindrical_distance(pos), FogRenderDistanceStart, FogRenderDistanceEnd);
    vec3 target = FogColor.rgb;
    if (on(F_SKYTEX)) target = mix(target, texelFetch(SkyTex, px, 0).rgb, max(smoothstep(0.9, 1.0, env), far));
    fragColor = vec4(mix(toGamma(color), target, max(env, far)), 1.0);
}
