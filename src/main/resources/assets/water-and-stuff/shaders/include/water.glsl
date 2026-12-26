#ifndef WATER_AND_STUFF_WATER_GLSL
#define WATER_AND_STUFF_WATER_GLSL

#include <minecraft:globals.glsl>

layout(std140) uniform Water {
    mat4 ViewProj;
    mat4 InvViewProj;
    vec4 LightDir;    // xyz towards the sun or moon, w strength (0 at dusk and in rain)
    vec4 LightColor;  // rgb, w = 1 for the moon
    vec4 SkyColor;    // rgb overhead, a = daylight
    vec4 Sunset;      // rgb, a strength
    vec4 SunDir;      // xyz, w = 1 where there is a sky
    vec4 Weather;     // time in seconds, rain, thunder
    vec4 Sliders0;    // clarity, biome tint, wave height, reflection strength
    vec4 Sliders1;    // caustics, foam, spray
    vec4 SimRect;     // ripple area: camera-relative centre xz, blocks per texel, valid
    vec4 SurfRect;    // surface map base height (camera-relative), time since the last ripple step, seconds since last frame
    vec4 CameraLight; // sky, block light at the eye, biome water colour there as one number
    vec4 Screen;      // size, 1/size
    mat4 PrevViewProj; // last frame's camera, for a position relative to this frame's
    vec4 Planar;      // mirror plane height, valid, share of last frame's reflections to keep
    vec4 Calm[8];      // boats and swimmers: camera-relative xz, radius kept calm, how far it has settled (0 = unused)
    vec4 Beach;        // another mod's waves: camera-relative corner xz, size in blocks, 1 = present
    vec4 Beach2;       // camera-relative height its map counts from, and of the still sea near you
    vec4 Tone;         // the water colour picked in the settings (linear), and how far it is from the standard turquoise
    vec4 Soak;         // how much red, green and blue one block of that water swallows
    vec4 Under;        // under water: how far the surface is above the eye, how open it is to the sky, sun beams, brightness
    vec4 Under2;       // steps per sun beam
    ivec4 Mode;       // effect flags, camera under water, boat mask present, SSR steps
};

#define F_TRANSMISSION 1
#define F_ABSORPTION 2
#define F_REFRACTION 4
#define F_REFLECTION 8
#define F_FRESNEL 16
#define F_SPECULAR 32
#define F_WAVES 64
#define F_RIPPLES 128
#define F_NORMALS 256
#define F_CAUSTICS 512
#define F_FOAM 1024
#define F_MENISCUS 2048
#define F_UNDERWATER 4096
#define F_PLANAR 8192
#define F_SKYTEX 16384

bool on(int flag) {
    return (Mode.x & flag) != 0;
}

const float TAU = 6.28318530718;

// Minecraft's colours are gamma encoded; light only adds up correctly in linear space.
vec3 toLinear(vec3 c) { return c * c; }
vec3 toGamma(vec3 c) { return sqrt(max(c, vec3(0.0))); }

float ndcDepth(float d) {
#ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    return d;
#else
    return d * 2.0 - 1.0;
#endif
}

/** Screen position plus depth back to a position relative to the camera. */
vec3 unproject(vec2 uv, float depth) {
    vec4 p = InvViewProj * vec4(uv * 2.0 - 1.0, ndcDepth(depth), 1.0);
    return p.xyz / p.w;
}

/** World position that repeats every 256 blocks, so it stays precise far from spawn. All noise tiles at 256. */
vec3 wrapped(vec3 rel) {
    return rel - CameraOffset + vec3(CameraBlockPos & 255);
}

float hash12(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

vec2 hash22(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    q += dot(q, q.yzx + 33.33);
    return fract((q.xx + q.yz) * q.zy);
}

/** Smooth noise that repeats after `period` cells. x = value 0..1, yz = slope. */
vec3 noised(vec2 p, vec2 period) {
    vec2 i = floor(p), f = p - i;
    vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    vec2 du = 30.0 * f * f * (f * (f - 2.0) + 1.0);
    float a = hash12(mod(i, period));
    float b = hash12(mod(i + vec2(1, 0), period));
    float c = hash12(mod(i + vec2(0, 1), period));
    float d = hash12(mod(i + vec2(1, 1), period));
    float k = a - b - c + d;
    return vec3(a + (b - a) * u.x + (c - a) * u.y + k * u.x * u.y, du * vec2(b - a + k * u.y, c - a + k * u.x));
}

#endif
