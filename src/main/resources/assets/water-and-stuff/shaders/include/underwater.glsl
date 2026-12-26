#ifndef WATER_AND_STUFF_UNDERWATER_GLSL
#define WATER_AND_STUFF_UNDERWATER_GLSL

// The view from under water. Three ideas borrowed from games that do it well: water glows in its own colour with distance
// instead of just hiding things, how far you see has nothing to do with how deep the sun reaches, and the light comes
// from above in beams that follow the surface.
#include <water-and-stuff:optics.glsl>

/** Where the light seems to come from. Water bends a low sun upwards, so beams never lie flat. */
vec3 lightFrom() {
    return normalize(vec3(LightDir.x, max(LightDir.y, 0.45), LightDir.z));
}

/** How much daylight is left this deep: red goes first. It never fades to nothing, so the deep stays blue, not black. */
vec3 sunAtDepth(float depth) {
    return mix(vec3(0.02, 0.10, 0.16), vec3(1.0), exp(-max(depth, 0.0) * vec3(0.110, 0.034, 0.024)));
}

/** The glow of endless water in a direction: bright overhead and towards the sun, deep blue below. */
vec3 veil(vec3 dir, float depth, vec3 tint, vec3 day, vec3 lamp) {
    vec3 c = mix(vec3(0.0010, 0.066, 0.135), vec3(0.0040, 0.205, 0.300), smoothstep(-0.9, 0.12, dir.y));
    c = mix(c, vec3(0.030, 0.500, 0.560), smoothstep(-0.05, 0.95, dir.y));
    float towards = max(dot(dir, lightFrom()), 0.0);
    c += vec3(0.050, 0.300, 0.290) * (pow(towards, 4.0) * 0.55 + pow(towards, 24.0) * 0.8) * LightDir.w;
    vec3 light = pow(day, vec3(0.75)) * Under.y * sunAtDepth(depth) + lamp * 0.35 + vec3(0.018, 0.022, 0.026);
    return dye(c) * tintRatio(tint) * light * Under.w;
}

/** What `dist` blocks of water between the eye and something do to its colour. */
vec3 throughSea(vec3 color, float dist, vec3 glow, vec3 tint) {
    if (!on(F_ABSORPTION)) return color;
    return color * exp(-absorption(tint) * 0.36 * dist) + glow * (1.0 - exp(-dist * 0.040 / max(Sliders0.x, 0.05)));
}

/** Share of the surface that mirrors, seen from below: a bright round window overhead with a soft edge, a mirror around it. */
float aroundWindow(float c) {
    float sin2 = 1.777 * (1.0 - c * c);
    return mix(0.02, 0.96, smoothstep(0.72, 1.10, sin2));
}

/** The sun dancing in the window. */
vec3 sunThrough(vec3 view, vec3 n) {
    vec3 d = normalize(view + (vec3(0.0, -1.0, 0.0) - n) * 0.55);
    float s = max(dot(d, LightDir.xyz), 0.0);
    return LightColor.rgb * (pow(s, 220.0) * 2.2 + pow(s, 26.0) * 0.45) * LightDir.w;
}

#endif
