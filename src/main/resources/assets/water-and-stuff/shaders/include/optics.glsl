#ifndef WATER_AND_STUFF_OPTICS_GLSL
#define WATER_AND_STUFF_OPTICS_GLSL

#include <water-and-stuff:water.glsl>
#include <minecraft:fog.glsl>

const vec3 DEFAULT_TINT = vec3(0.247, 0.463, 0.894);

/** Sky colour in a direction, built from the same colours vanilla uses for its sky and fog. */
vec3 skyLook(vec3 d, vec3 horizon) {
    float up = clamp(d.y, 0.0, 1.0);
    vec3 c = mix(horizon, SkyColor.rgb, SunDir.w * smoothstep(0.0, 0.45, up));
    float glow = pow(max(dot(normalize(vec3(d.x, 0.0, d.z) + 1e-4), vec3(sign(SunDir.x), 0, 0)), 0.0), 2.0) * (1.0 - up);
    c = mix(c, Sunset.rgb, clamp(Sunset.a * glow * 0.8, 0.0, 1.0));
    return toLinear(c);
}

vec3 skyLook(vec3 d) {
    return skyLook(d, FogColor.rgb);
}

vec3 tintRatio(vec3 tint) {
    return pow(max(tint, vec3(0.03)) / DEFAULT_TINT, vec3(Sliders0.y));
}

/** Absorption per block: with the standard colour red dies first, then green, then blue. The biome tint nudges it. */
vec3 absorption(vec3 tint) {
    return Soak.rgb / clamp(tintRatio(tint), 0.25, 4.0) / max(Sliders0.x, 0.05);
}

/** Storm strength, 0..1: storms turn the sea from blue-teal to a heavy green-grey. */
float gloom() {
    return clamp(Weather.y * 0.35 + Weather.z * 0.65, 0.0, 1.0);
}

/**
 * Gives one of the water's own colours the hue picked in the settings, as bright as that colour is next to the others.
 * With the standard turquoise it changes nothing.
 */
vec3 dye(vec3 c) {
    const float STANDARD = 0.0039 + 0.3935 + 0.4346; // must match Config.STANDARD_COLOR
    return mix(c, Tone.rgb * (c.r + c.g + c.b) / STANDARD, Tone.a * (1.0 - 0.3 * gloom()));
}

/** The colour of very deep water, matched to Sea of Thieves: a dark blue-teal. */
vec3 scatterColor(vec3 tint) {
    return dye(mix(vec3(0.0005, 0.040, 0.060), vec3(0.010, 0.050, 0.046), gloom())) * tintRatio(tint);
}

/** Light that shines through a thin wave crest: bright turquoise. */
vec3 crestColor(vec3 tint) {
    return dye(mix(vec3(0.012, 0.300, 0.330), vec3(0.070, 0.230, 0.180), gloom())) * tintRatio(tint);
}

/** The open sea by day, matched to the bright turquoise of Sea of Thieves: bluer in the troughs, greener towards the crests. */
vec3 seaColor(vec3 tint, float height) {
    vec3 c = mix(vec3(0.0003, 0.170, 0.300), vec3(0.0010, 0.300, 0.345), smoothstep(0.05, 0.45, height));
    c = mix(c, vec3(0.010, 0.480, 0.500), smoothstep(0.45, 1.0, height));
    return dye(mix(c, vec3(0.012, 0.075, 0.070) * (0.6 + 1.6 * height), gloom())) * tintRatio(tint);
}

/** Light travelling `dist` blocks through water: some is absorbed, and a little blue-teal is scattered in. */
vec3 throughWater(vec3 color, float dist, vec3 tint, vec3 light, vec3 own) {
    if (!on(F_ABSORPTION)) return color;
    vec3 fade = exp(-absorption(tint) * dist);
    return color * fade + own * light * (1.0 - exp(-dist * 0.17 / max(Sliders0.x, 0.05)));
}

vec3 throughWater(vec3 color, float dist, vec3 tint, vec3 light) {
    return throughWater(color, dist, tint, light, scatterColor(tint));
}

/** What a wave adds to the water's colour: brighter faces towards you, and crests that glow, most of all against the sun. */
vec3 waveLight(vec3 body, vec3 n, vec3 view, float rough, float peak, float thickness, vec3 tint, vec3 light) {
    body *= 1.0 + rough * clamp(-dot(n.xz, view.xz) * 2.2, -0.45, 0.6);
    if (peak > 0.0) {
        float through = pow(max(dot(view, normalize(LightDir.xyz * vec3(1.0, 0.35, 1.0))), 0.0), 3.0) * LightDir.w;
        float glow = smoothstep(0.50, 1.0, peak) * (0.25 + 0.9 * through) * clamp(0.6 - dot(n.xz, view.xz) * 2.0, 0.1, 1.5);
        body += crestColor(tint) * light * glow * (1.0 - exp(-thickness * 0.6));
    }
    return body;
}

/** Share of light mirrored from above (Schlick, F0 = 0.02). A choppy sea never lines up into one mirror, so it reflects less sky at low angles than a pond. */
float mirrored(float c, float rough) {
    float chop = smoothstep(0.36, 1.0, rough) * 0.30;
    return 0.02 + 0.98 * pow(1.0 - c, 5.0 * exp(-2.69 * chop)) / (1.0 + 22.7 * pow(chop, 1.5));
}

/** The same from below: past the critical angle light cannot escape and mirrors fully. */
float mirroredBelow(float c) {
    float sin2 = 1.777 * (1.0 - c * c);
    return sin2 >= 1.0 ? 1.0 : 0.02 + 0.98 * pow(1.0 - sqrt(1.0 - sin2), 5.0);
}

/** A blue sky reads as cyan in water, most of all in a choppy sea. Sunset colours are left alone; other water colours lend their own hue. */
vec3 skyInWater(vec3 sky, float rough) {
    vec3 own = Tone.rgb / max(max(Tone.r, Tone.g), max(Tone.b, 0.02));
    vec3 lean = mix(vec3(0.55, 1.05, 0.80), mix(vec3(0.85), own, 0.45), Tone.a);
    return sky * mix(vec3(1.0), lean, mix(0.6, 1.0, smoothstep(0.2, 0.6, rough)) * clamp((sky.b - sky.r) / (sky.b + 1e-3), 0.0, 1.0));
}

/** Sun and moon glints: a tight highlight, capped so ripples sparkle without flashing. */
float glint(vec3 r, vec3 n, vec3 view, float rough, float dist, float fresnel) {
    float s = max(dot(r, LightDir.xyz), 0.0);
    float g = pow(s, 1400.0) * 9.0 + pow(s, 180.0) * 0.35;
    if (rough > 0.36) {
        // At sea the sun is treated as a disc, not a point, and spread by the chop: a low sun lays a wide path of light.
        vec3 miss = dot(LightDir.xyz, r) * r - LightDir.xyz;
        vec3 l = normalize(LightDir.xyz + miss * min(0.06 / max(length(miss), 1e-4), 1.0));
        float nh = max(dot(n, normalize(l - view)), 0.05);
        float spread = 0.0025 + 0.030 * smoothstep(10.0, 140.0, dist);
        g = mix(g, exp((1.0 - 1.0 / (nh * nh)) / spread) * 0.022 / spread, smoothstep(0.36, 0.6, rough));
    }
    return min(g * (0.25 + fresnel), mix(2.5, mix(1.2, 0.6, LightColor.w), smoothstep(0.36, 0.6, rough))) * LightDir.w;
}

/** Foam: white and matte, softly shaded by the wave it sits on. A low sun only tints it; it stays bright all day. */
vec3 foamColor(vec3 n, vec3 light, vec3 warmth) {
    float sunny = LightDir.w * max(dot(n, LightDir.xyz), 0.0);
    return vec3(0.93, 0.99, 0.99) * light * mix(warmth, vec3(1.0), 0.7) * mix(vec3(1.0), vec3(0.62, 0.80, 0.74), gloom()) * (0.80 + 0.20 * sunny);
}

#endif
