#version 330
#extension GL_ARB_separate_shader_objects : require

// Screen-space reflections at half resolution: follow the mirrored ray across the picture we already have and see what
// it runs into. rgb = reflected colour * confidence, a = confidence; a = -1 marks "no water here".
#include <water-and-stuff:optics.glsl>

uniform sampler2D SceneColor;
uniform sampler2D SceneDepth;
uniform sampler2D WaterDepth;
uniform sampler2D G0;
uniform sampler2D G2;
uniform sampler2D MirrorTex;
uniform sampler2D SolidTex;
uniform sampler2D SolidColor;
uniform sampler2D HistoryTex;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const float BEYOND = 0.12;

/** 1 / distance along the view axis. */
float invW(vec2 uv, float ndcZ) {
    return InvViewProj[0][3] * (uv.x * 2.0 - 1.0) + InvViewProj[1][3] * (uv.y * 2.0 - 1.0) + InvViewProj[2][3] * ndcZ + InvViewProj[3][3];
}

/** What to show when the ray finds nothing: the mirrored camera's picture on Ultra, otherwise nothing (= sky). */
vec4 missed(vec2 uv, vec3 pos, vec3 flat_, vec3 n) {
    if (!on(F_PLANAR) || flat_.y < 0.5 || abs(pos.y - Planar.x) > 0.4) return vec4(0.0);
    vec4 m = textureLod(MirrorTex, clamp(uv + n.xz * vec2(0.04, 0.08), 0.0, 1.0), 0.0);
    return vec4(toLinear(m.rgb) * m.a, m.a);
}

vec4 trace(ivec2 px, vec2 uv0, vec3 pos) {
    vec3 view = normalize(pos);
    // Average the surface over a few pixels: neighbouring rays then agree, and the picture bends instead of shredding.
    ivec2 last = ivec2(Screen.xy) - 1;
    vec3 n = normalize(texelFetch(G0, px, 0).xyz * 2.0 + texelFetch(G0, min(px + ivec2(3, 1), last), 0).xyz + texelFetch(G0, max(px - ivec2(3, 1), ivec2(0)), 0).xyz
        + texelFetch(G0, ivec2(px.x, min(px.y + 3, last.y)), 0).xyz + texelFetch(G0, ivec2(px.x, max(px.y - 3, 0)), 0).xyz + vec3(0.0, 1e-5, 0.0));
    if (dot(n, view) > 0.0) n = -n;
    vec3 flat_ = abs(n.y) > 0.5 ? vec3(0, sign(n.y), 0) : n;
    // At a low angle many waves share one pixel and mostly cancel out, so the mirror image gets steadier there.
    float calm = mix(0.035, 0.38, smoothstep(0.05, 0.55, abs(dot(flat_, view))));
    calm = mix(calm, 0.6, smoothstep(0.36, 1.0, texelFetch(G0, px, 0).a) * 0.7); // only storms break the mirror up;
    vec3 soft = normalize(mix(flat_, n, calm));
    vec3 r = reflect(view, soft);
    vec3 off = soft - flat_;
    if (!on(F_REFLECTION)) { return missed(uv0, pos, flat_, off); }
    if (dot(r, flat_) < 0.01) r = normalize(r + flat_ * (0.02 - dot(r, flat_)));

    float len = 140.0;
    vec4 a = ViewProj * vec4(pos + n * 0.02, 1.0);
    vec4 d = ViewProj * vec4(r, 0.0);
    if (d.w < 0.0) len = min(len, (a.w - 0.12) / -d.w); // stop before passing behind the camera
    if (len <= 0.0) { return vec4(0); }
    vec4 b = a + d * len;
    vec3 s0 = vec3(a.xy / a.w * 0.5 + 0.5, a.z / a.w);
    vec3 s1 = vec3(b.xy / b.w * 0.5 + 0.5, b.z / b.w);
    vec3 ray = s1 - s0;
    // Clip to the picture so no step is wasted outside it.
    float tEnd = 1.0;
    // Rays may run a little past the border; the edge pixels stand in for what is out there and fade away.
    if (ray.x != 0.0) tEnd = min(tEnd, ((ray.x > 0.0 ? 1.0 + BEYOND : -BEYOND) - s0.x) / ray.x);
    if (ray.y != 0.0) tEnd = min(tEnd, ((ray.y > 0.0 ? 1.0 + BEYOND : -BEYOND) - s0.y) / ray.y);
    ray *= max(tEnd, 0.0);

    float pixels = length(ray.xy * Screen.xy);
    int steps = int(clamp(pixels / 4.0, 4.0, float(Mode.w)));
    float prev = 0.0, hit = -1.0;
    for (int i = 0; i < steps; i++) {
        float t = (float(i) + 0.7) / float(steps);
        vec3 s = s0 + ray * t;
        float sd = textureLod(SolidTex, s.xy, 0.0).a;
        float sz = ndcDepth(sd);
        if (sd > 0.0 && sz > s.z) {
            float rw = 1.0 / invW(s.xy, s.z), sw = 1.0 / invW(s.xy, sz);
            vec3 before = s0 + ray * prev;
            float stepW = abs(rw - 1.0 / invW(before.xy, before.z));
            if (rw - sw < max(2.5, stepW * 1.3)) {
                float lo = prev, hi = t;
                for (int k = 0; k < 5; k++) {
                    float m = (lo + hi) * 0.5;
                    vec3 q = s0 + ray * m;
                    if (ndcDepth(textureLod(SolidTex, q.xy, 0.0).a) > q.z) hi = m; else lo = m;
                }
                // Looking up from below, small things drift close to the eye. Accept only a ray that truly meets a surface.
                if (Mode.y == 1) {
                    vec3 q = s0 + ray * hi;
                    if (1.0 / invW(q.xy, q.z) - 1.0 / invW(q.xy, ndcDepth(textureLod(SolidTex, q.xy, 0.0).a)) > 0.4) { prev = t; continue; }
                }
                hit = hi;
                break;
            }
        }
        prev = t;
    }
    if (hit < 0.0) { return missed(uv0, pos, flat_, off); }
    vec2 uv = s0.xy + ray.xy * hit;
    vec4 solid = textureLod(SolidTex, uv, 0.0);
    // Ignore hits on things that are really under the water surface.
    vec3 at = unproject(uv, solid.a);
    if (Mode.y == 0 && flat_.y > 0.5 && at.y < pos.y - 0.12) return missed(uv0, pos, flat_, off);
    vec2 out_ = max(-uv, uv - 1.0);
    vec2 edge = 1.0 - smoothstep(vec2(-0.10), vec2(BEYOND), out_);
    float conf = edge.x * edge.y;
    vec3 c = textureLod(SolidColor, uv, 0.0).rgb;
    // Sharper detail where the full-size picture really shows the thing that was hit, and not a gap in it.
    if (textureLod(SceneDepth, uv, 0.0).r > solid.a * 0.8) c = mix(c, toLinear(textureLod(SceneColor, uv, 0.0).rgb), 0.8);
    vec4 result = vec4(c * conf, conf);
    return conf < 1.0 ? result + missed(uv0, pos, flat_, off) * (1.0 - conf) : result;
}

/** Last frame's reflection at the same spot of water. a = -1 when that spot was not in view. */
vec4 remembered(vec3 pos) {
    vec4 c = PrevViewProj * vec4(pos, 1.0);
    if (c.w <= 0.0) return vec4(0, 0, 0, -1);
    vec2 uv = c.xy / c.w * 0.5 + 0.5;
    if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) return vec4(0, 0, 0, -1);
    ivec2 size = textureSize(HistoryTex, 0);
    vec2 p = uv * vec2(size) - 0.25; // half-size pixels sample the first of their four, not the middle
    if (all(lessThan(abs(p - gl_FragCoord.xy + 0.5), vec2(0.02)))) p = gl_FragCoord.xy - 0.5; // standing still: exact copy
    ivec2 i = ivec2(floor(p));
    vec2 f = p - vec2(i);
    vec4 sum = vec4(0.0);
    float w = 0.0;
    for (int k = 0; k < 4; k++) {
        ivec2 o = ivec2(k & 1, k >> 1);
        vec4 s = texelFetch(HistoryTex, clamp(i + o, ivec2(0), size - 1), 0);
        float q = (o.x == 1 ? f.x : 1.0 - f.x) * (o.y == 1 ? f.y : 1.0 - f.y) * step(-0.5, s.a);
        sum += s * q;
        w += q;
    }
    return w > 0.3 ? sum / w : vec4(0, 0, 0, -1);
}

void main() {
    ivec2 px = min(ivec2(gl_FragCoord.xy) * 2, ivec2(Screen.xy) - 1);
    if (texelFetch(G2, px, 0).a < 0.5) {
        fragColor = vec4(0, 0, 0, -1);
        return;
    }
    vec2 uv0 = (vec2(px) + 0.5) * Screen.zw;
    vec3 pos = unproject(uv0, texelFetch(WaterDepth, px, 0).r);
    vec4 now = trace(px, uv0, pos);
    if (Planar.z > 0.0) {
        vec4 old = remembered(pos);
        if (old.a > -0.5) now = mix(now, old, Planar.z);
    }
    fragColor = now;
}
