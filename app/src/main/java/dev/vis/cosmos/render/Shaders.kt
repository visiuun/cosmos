package dev.vis.cosmos.render

/** GLSL ES 3.00 sources. Colours are written premultiplied by alpha everywhere. */
object Shaders {
    private const val HEAD = "#version 300 es\nprecision highp float;\nprecision highp int;\n"

    /** Atmospheric refraction applied to an East-North-Up direction (Sæmundsson, standard conditions). */
    private const val REFRACT = """
vec3 refr(vec3 w) {
    float alt = degrees(asin(clamp(w.z, -1.0, 1.0)));
    if (alt < -2.0) return w;
    float r = 1.02 / tan(radians(alt + 10.3 / (alt + 5.11))) / 60.0;
    float a2 = radians(alt + r);
    float h = max(length(w.xy), 1e-6);
    return vec3(w.xy / h * cos(a2), sin(a2));
}
"""

    // ---------------------------------------------------------------- stars (point sprites)

    const val STAR_VS = HEAD + REFRACT + """
in vec3 aDir;
in float aMag;
in vec3 aColor;
uniform mat4 uViewProj;
uniform mat3 uModel;
uniform float uMagLimit;
uniform float uPointScale;
uniform float uRefract;
uniform float uHorizon;
uniform float uTime;
uniform float uTwinkle;
uniform float uBrightness;
out vec3 vColor;
out float vAlpha;
out float vSpike;
float hash(vec3 p) { return fract(sin(dot(p, vec3(12.9898, 78.233, 37.719))) * 43758.5453); }
void main() {
    vec3 w = uModel * aDir;
    if (uRefract > 0.5) w = refr(w);
    float rel = uMagLimit - aMag;
    gl_Position = uViewProj * vec4(w, 1.0);
    if (rel < 0.0) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        gl_PointSize = 1.0;
        vAlpha = 0.0; vColor = vec3(0.0); vSpike = 0.0;
        return;
    }
    float size = uPointScale * (2.2 + 1.6 * pow(rel, 1.05));
    float alpha = clamp(0.28 + rel * 0.32, 0.0, 1.0) * uBrightness;
    if (uTwinkle > 0.0) {
        float h = hash(aDir);
        float air = 1.0 - smoothstep(0.0, 0.8, w.z);
        alpha *= 1.0 - uTwinkle * (0.18 + 0.4 * air) * (0.5 + 0.5 * sin(uTime * (2.5 + h * 6.0) + h * 80.0));
    }
    if (uHorizon > 0.5) alpha *= smoothstep(-0.012, 0.015, w.z);
    gl_PointSize = clamp(size, 1.0, 72.0);
    vColor = aColor;
    vAlpha = alpha;
    vSpike = smoothstep(2.5, 6.0, rel);
}
"""

    const val STAR_FS = HEAD + """
in vec3 vColor;
in float vAlpha;
in float vSpike;
out vec4 o;
void main() {
    vec2 p = gl_PointCoord * 2.0 - 1.0;
    float r2 = dot(p, p);
    if (r2 > 1.0) discard;
    float core = exp(-r2 * 9.0);
    float halo = exp(-r2 * 3.0) * 0.4;
    float spikes = vSpike * (exp(-abs(p.x) * 30.0) + exp(-abs(p.y) * 30.0)) * (1.0 - r2) * 0.55;
    float i = (core * 1.5 + halo + spikes) * vAlpha;
    vec3 c = mix(vColor, vec3(1.0), core * 0.5);
    o = vec4(c * i, i);
}
"""

    // ---------------------------------------------------------------- wide anti-aliased lines

    const val LINE_VS = HEAD + REFRACT + """
in vec3 aA;
in vec3 aB;
in float aSide;
in float aEnd;
uniform mat4 uMVP;
uniform mat3 uModel;
uniform vec2 uViewport;
uniform float uWidth;
uniform float uGap;
uniform float uRefract;
uniform float uHorizon;
out float vSide;
out float vFade;
void main() {
    vec3 a = uModel * aA;
    vec3 b = uModel * aB;
    if (uRefract > 0.5) { a = refr(a); b = refr(b); }
    vec4 ca = uMVP * vec4(a, 1.0);
    vec4 cb = uMVP * vec4(b, 1.0);
    if (ca.w < 1e-4 || cb.w < 1e-4) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        vSide = 0.0; vFade = 0.0;
        return;
    }
    vec2 half_ = uViewport * 0.5;
    vec2 sa = ca.xy / ca.w * half_;
    vec2 sb = cb.xy / cb.w * half_;
    vec2 d = sb - sa;
    float len = max(length(d), 1e-4);
    vec2 dir = d / len;
    vec2 n = vec2(-dir.y, dir.x);
    float gap = min(uGap, len * 0.4);
    vec4 c = aEnd < 0.5 ? ca : cb;
    vec2 s = aEnd < 0.5 ? sa + dir * gap : sb - dir * gap;
    float hw = uWidth * 0.5 + 1.0;
    s += n * aSide * hw;
    gl_Position = vec4(s / half_ * c.w, c.z, c.w);
    vSide = aSide;
    vec3 p = aEnd < 0.5 ? a : b;
    vFade = uHorizon > 0.5 ? smoothstep(-0.02, 0.01, p.z) : 1.0;
}
"""

    const val LINE_FS = HEAD + """
uniform vec4 uColor;
uniform float uWidth;
in float vSide;
in float vFade;
out vec4 o;
void main() {
    float hw = uWidth * 0.5 + 1.0;
    float a = clamp(hw - abs(vSide) * hw, 0.0, 1.0) * uColor.a * vFade;
    o = vec4(uColor.rgb * a, a);
}
"""

    // ---------------------------------------------------------------- full-screen passes

    const val SCREEN_VS = HEAD + """
in vec2 aCorner;
out vec2 vNdc;
void main() {
    vNdc = aCorner;
    gl_Position = vec4(aCorner, 0.9999, 1.0);
}
"""

    /** Sky dome: atmosphere colour, twilight, Milky Way and ground, in one pass. */
    const val SKY_FS = HEAD + """
in vec2 vNdc;
uniform mat3 uCamToWorld;
uniform vec2 uTan;
uniform vec3 uSun;
uniform float uDay;
uniform float uTwilight;
uniform sampler2D uMilky;
uniform mat3 uWorldToGal;
uniform float uMilkyAmt;
uniform float uGround;
uniform float uAr;
uniform vec3 uGroundColor;
uniform float uSpace;
out vec4 o;
void main() {
    vec3 d = normalize(uCamToWorld * vec3(vNdc.x * uTan.x, vNdc.y * uTan.y, -1.0));
    float alt = d.z;
    float h = clamp(alt, 0.0, 1.0);
    vec3 night = mix(vec3(0.018, 0.026, 0.055), vec3(0.003, 0.005, 0.014), pow(h, 0.5));
    vec3 day = mix(vec3(0.62, 0.77, 0.94), vec3(0.13, 0.33, 0.72), pow(h, 0.45));
    vec3 sky = mix(night, day, uDay);
    vec2 sh = uSun.xy + vec2(1e-5);
    vec2 dh = d.xy + vec2(1e-5);
    float toward = max(dot(normalize(dh), normalize(sh)), 0.0);
    float band = exp(-max(alt, 0.0) * 7.0);
    sky += uTwilight * band * mix(vec3(0.05, 0.04, 0.10), vec3(0.95, 0.45, 0.18), pow(toward, 3.0)) * 0.75;
    float cs = max(dot(d, uSun), 0.0);
    sky += uDay * (vec3(1.0, 0.95, 0.8) * pow(cs, 400.0) * 1.2 + vec3(0.45, 0.38, 0.25) * pow(cs, 10.0) * 0.35);
    if (uSpace > 0.5) sky = vec3(0.0);

    vec3 g = uWorldToGal * d;
    float l = atan(g.y, g.x);
    float b = asin(clamp(g.z, -1.0, 1.0));
    vec2 uv = vec2(0.5 - l / 6.2831853, 0.5 - b / 3.1415927);
    vec2 uv2 = vec2(fract(uv.x + 0.5), uv.y);
    vec2 dx = dFdx(uv); vec2 dy = dFdy(uv);
    vec2 dx2 = dFdx(uv2); vec2 dy2 = dFdy(uv2);
    if (abs(dx2.x) < abs(dx.x)) dx = dx2;
    if (abs(dy2.x) < abs(dy.x)) dy = dy2;
    vec3 mw = textureGrad(uMilky, uv, dx, dy).rgb;
    // The panorama is a photograph full of faint stars; keep only the diffuse glow of the band.
    mw = max(mw - 0.07, 0.0) * 1.1;
    sky += mw * uMilkyAmt;

    float below = smoothstep(0.0, -0.006, alt);
    vec3 ground = uGroundColor * (0.55 + 0.45 * exp(alt * 25.0));
    vec3 haze = mix(night, day, uDay) * 0.6;
    ground = mix(ground, haze, exp(alt * 60.0) * 0.5);
    if (uAr > 0.5) {
        float a = below * uGround;
        o = vec4(ground * a, a);
    } else {
        vec3 col = mix(sky, ground, below * uGround);
        o = vec4(col, 1.0);
    }
}
"""

    /**
     * Anamorphic lens flare, like a 2x cinema lens: a long blue horizontal streak through the light,
     * a horizontally squeezed glare, faint rays, and oval ghosts mirrored through the frame centre.
     */
    const val FLARE_FS = HEAD + """
in vec2 vNdc;
uniform vec2 uSun;
uniform float uAspect;
uniform float uIntensity;
uniform float uGhosts;
out vec4 o;
// Ghost i sits at uSun * (1 - k) with radius s. Written as a function rather than const arrays, which
// some GLES translators turn into hidden uniforms.
vec2 ghost(int i) {
    if (i == 0) return vec2(0.30, 0.035);
    if (i == 1) return vec2(0.58, 0.09);
    if (i == 2) return vec2(0.85, 0.025);
    if (i == 3) return vec2(1.20, 0.14);
    if (i == 4) return vec2(1.50, 0.05);
    if (i == 5) return vec2(1.80, 0.20);
    return vec2(2.25, 0.07);
}
void main() {
    vec2 asp = vec2(uAspect, 1.0);
    vec2 d = (vNdc - uSun) * asp;
    float r = length(d);
    // The glare is squeezed horizontally: an anamorphic lens stretches out-of-focus light sideways.
    vec2 e = d * vec2(0.45, 1.0);
    float re = length(e);
    float ang = atan(d.y, d.x);
    vec3 col = vec3(0.0);
    col += vec3(1.0, 0.95, 0.88) * (exp(-re * 16.0) * 0.95 + exp(-re * 5.0) * 0.22 + 0.07 * exp(-re * 1.8));
    float rays = pow(abs(sin(ang * 6.0 + 0.4)), 64.0) * 0.18;
    col += vec3(1.0, 0.93, 0.82) * rays * exp(-r * 6.0);
    // The streak: a hot thin core, a wider soft sheath, and a faint haze band, all cool blue.
    float ax = abs(d.x);
    float ay = abs(d.y);
    col += vec3(0.80, 0.90, 1.0) * exp(-ay * 380.0) * exp(-ax * 0.7) * 1.6;
    col += vec3(0.28, 0.52, 1.0) * exp(-ay * 70.0) * exp(-ax * 0.45) * 0.9;
    col += vec3(0.12, 0.28, 0.90) * exp(-ay * 16.0) * exp(-ax * 0.7) * 0.22;
    // A thin secondary streak mirrored through the centre, as a real anamorphic element produces.
    vec2 m = (vNdc + uSun) * asp;
    col += vec3(0.25, 0.5, 1.0) * exp(-abs(m.y) * 300.0) * exp(-abs(m.x) * 2.5) * 0.12 * uGhosts;
    for (int i = 0; i < 7; i++) {
        vec2 g = ghost(i);
        vec2 c = uSun * (1.0 - g.x);
        vec2 q = (vNdc - c) * asp * vec2(0.5, 1.0);
        float s = g.y * (1.0 + 0.25 * length(uSun));
        float qd = length(q) - s;
        float body = 1.0 - smoothstep(-0.004, 0.006, qd);
        float edge = smoothstep(-s * 0.45, 0.0, qd) * body;
        vec3 tint = i == 3 ? vec3(0.95, 0.6, 0.4) : (i == 5 ? vec3(0.35, 0.85, 0.9) : vec3(0.35, 0.55, 1.0));
        col += tint * (body * 0.045 + edge * 0.07) * uGhosts;
    }
    col *= uIntensity;
    o = vec4(col, max(col.r, max(col.g, col.b)));
}
"""

    // ---------------------------------------------------------------- billboards

    const val BILLBOARD_VS = HEAD + """
in vec2 aCorner;
uniform mat4 uViewProj;
uniform vec3 uCenter;
uniform vec2 uViewport;
uniform float uRadiusPx;
out vec2 vUv;
void main() {
    vec4 c = uViewProj * vec4(uCenter, 1.0);
    vec2 off = aCorner * uRadiusPx * 2.0 / uViewport;
    gl_Position = vec4(c.xy + off * c.w, c.z, c.w);
    vUv = aCorner;
}
"""

    const val GLOW_FS = HEAD + """
in vec2 vUv;
uniform vec3 uColor;
uniform float uIntensity;
uniform float uCore;
out vec4 o;
void main() {
    float r2 = dot(vUv, vUv);
    if (r2 > 1.0) discard;
    float i = (exp(-r2 * 7.0) * 0.6 + exp(-r2 * 40.0) * uCore) * uIntensity * (1.0 - r2);
    o = vec4(uColor * i, i);
}
"""

    /** A lit, optionally textured sphere drawn on a billboard (the Moon and planets in the sky view). */
    const val DISC_FS = HEAD + """
in vec2 vUv;
uniform sampler2D uTex;
uniform float uHasTex;
uniform vec3 uColor;
uniform vec3 uLight;
uniform mat3 uViewToBody;
uniform float uAmbient;
uniform float uAlpha;
uniform float uSelfLit;
out vec4 o;
void main() {
    float r2 = dot(vUv, vUv);
    if (r2 > 1.0) discard;
    vec3 n = vec3(vUv, sqrt(1.0 - r2));
    vec3 b = uViewToBody * n;
    float lon = atan(b.y, b.x);
    float lat = asin(clamp(b.z, -1.0, 1.0));
    vec3 base = uHasTex > 0.5 ? texture(uTex, vec2(lon / 6.2831853 + 0.5, 0.5 - lat / 3.1415927)).rgb : uColor;
    float ndl = dot(n, uLight);
    float diff = mix(smoothstep(-0.03, 0.15, ndl) * (0.4 + 0.6 * max(ndl, 0.0)), 1.0, uSelfLit);
    float limb = mix(0.6 + 0.4 * n.z, 1.0, 1.0 - uSelfLit);
    vec3 col = base * (diff + uAmbient) * limb;
    float edge = 1.0 - smoothstep(0.92, 1.0, r2);
    float a = edge * uAlpha;
    o = vec4(col * a, a);
}
"""

    // ---------------------------------------------------------------- satellites

    const val SAT_VS = HEAD + REFRACT + """
in vec3 aPos;
in vec3 aVel;
in float aCat;
in float aFlags;
uniform mat4 uViewProj;
uniform mat3 uTemeToWorld;
uniform vec3 uOffset;
uniform float uScale;
uniform float uDt;
uniform int uMask;
uniform float uDirMode;
uniform vec4 uCatColors[8];
uniform float uPointSize;
uniform float uHorizon;
uniform float uBrightOnly;
uniform float uRefract;
uniform float uSelected;
out vec4 vColor;
void main() {
    int flags = int(aFlags + 0.5);
    int cat = int(aCat + 0.5);
    bool valid = (flags & 2) != 0;
    bool sunlit = (flags & 1) != 0;
    bool bright = (flags & 4) != 0;
    bool on = valid && ((uMask >> cat) & 1) == 1 && (uBrightOnly < 0.5 || bright || cat == 0);
    vec3 p = aPos + aVel * uDt;
    vec3 w = uTemeToWorld * p * uScale - uOffset;
    if (uDirMode > 0.5) {
        w = normalize(w);
        if (uRefract > 0.5) w = refr(w);
    }
    gl_Position = uViewProj * vec4(w, 1.0);
    vec4 c = uCatColors[cat];
    float a = sunlit ? 1.0 : 0.3;
    if (uHorizon > 0.5) a *= smoothstep(-0.004, 0.01, w.z);
    if (!on) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        a = 0.0;
    }
    float s = uPointSize * (bright ? 1.35 : 1.0) * (cat == 0 ? 2.0 : 1.0);
    gl_PointSize = max(s, 1.0);
    vColor = vec4(c.rgb, a * c.a);
}
"""

    const val SAT_FS = HEAD + """
in vec4 vColor;
out vec4 o;
void main() {
    vec2 p = gl_PointCoord * 2.0 - 1.0;
    float r2 = dot(p, p);
    if (r2 > 1.0) discard;
    float a = vColor.a * (1.0 - smoothstep(0.35, 1.0, r2)) + vColor.a * exp(-r2 * 6.0) * 0.4;
    vec3 c = mix(vColor.rgb, vec3(1.0), exp(-r2 * 10.0) * 0.6);
    o = vec4(c * a, a);
}
"""

    // ---------------------------------------------------------------- deep-sky markers

    const val DSO_VS = HEAD + REFRACT + """
in vec3 aDir;
in float aKind;
in float aMag;
uniform mat4 uViewProj;
uniform mat3 uModel;
uniform float uMagLimit;
uniform float uSize;
uniform float uRefract;
out float vKind;
out float vAlpha;
void main() {
    vec3 w = uModel * aDir;
    if (uRefract > 0.5) w = refr(w);
    gl_Position = uViewProj * vec4(w, 1.0);
    float on = step(aMag, uMagLimit);
    vAlpha = on * smoothstep(-0.01, 0.02, w.z) * clamp(0.45 + (uMagLimit - aMag) * 0.15, 0.0, 0.9);
    if (on < 0.5) gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
    gl_PointSize = uSize;
    vKind = aKind;
}
"""

    const val DSO_FS = HEAD + """
in float vKind;
in float vAlpha;
uniform vec3 uColor;
uniform float uSize;
out vec4 o;
void main() {
    vec2 p = gl_PointCoord * 2.0 - 1.0;
    float px = 2.0 / uSize;
    float a = 0.0;
    int k = int(vKind + 0.5);
    if (k == 0) {
        vec2 q = vec2(p.x, p.y * 1.9);
        float r = length(q);
        a = 1.0 - smoothstep(px * 1.6, px * 3.2, abs(r - 0.78));
    } else if (k == 1) {
        float r = length(p);
        float ang = atan(p.y, p.x);
        a = (1.0 - smoothstep(px * 1.6, px * 3.2, abs(r - 0.8))) * step(0.0, sin(ang * 8.0));
    } else if (k == 2) {
        float r = length(p);
        a = 1.0 - smoothstep(px * 1.6, px * 3.2, abs(r - 0.8));
        a = max(a, 1.0 - smoothstep(px * 1.6, px * 3.2, abs(r - 0.35)) * step(abs(p.x), 1.0));
        a *= 1.0 - step(0.0, -1.0);
        float cross_ = (1.0 - smoothstep(px * 1.2, px * 2.6, abs(p.x))) + (1.0 - smoothstep(px * 1.2, px * 2.6, abs(p.y)));
        a = max(a, cross_ * step(0.82, length(p)) * step(length(p), 1.0));
    } else if (k == 3) {
        vec2 q = abs(p);
        float dd = max(q.x, q.y);
        a = 1.0 - smoothstep(px * 1.6, px * 3.2, abs(dd - 0.72));
    } else {
        float r = length(p);
        a = (1.0 - smoothstep(px * 1.6, px * 3.2, abs(r - 0.7))) + exp(-r * r * 40.0);
    }
    a = clamp(a, 0.0, 1.0) * vAlpha;
    o = vec4(uColor * a, a);
}
"""

    // ---------------------------------------------------------------- planets and the Earth

    const val MESH_VS = HEAD + """
in vec3 aPos;
in vec2 aUv;
uniform mat4 uMVP;
uniform mat4 uModel;
out vec3 vN;
out vec3 vWorld;
out vec2 vUv;
out vec3 vLocal;
void main() {
    vec4 w = uModel * vec4(aPos, 1.0);
    vWorld = w.xyz;
    vN = normalize(mat3(uModel) * aPos);
    vUv = aUv;
    vLocal = aPos;
    gl_Position = uMVP * vec4(aPos, 1.0);
}
"""

    const val EARTH_FS = HEAD + """
in vec3 vN;
in vec3 vWorld;
in vec2 vUv;
uniform sampler2D uDay;
uniform sampler2D uNight;
uniform sampler2D uClouds;
uniform sampler2D uOcean;
uniform vec3 uSun;
uniform vec3 uCam;
uniform float uCloudShift;
uniform float uLights;
out vec4 o;
void main() {
    vec3 N = normalize(vN);
    vec3 L = normalize(uSun);
    vec3 V = normalize(uCam - vWorld);
    float ndl = dot(N, L);
    vec3 day = pow(texture(uDay, vUv).rgb, vec3(2.2));
    vec3 lights = pow(texture(uNight, vUv).rgb, vec3(2.2));
    vec2 cuv = vec2(vUv.x + uCloudShift, vUv.y);
    float cl = texture(uClouds, cuv).r;
    cl = smoothstep(0.08, 0.9, cl);
    float clShadow = texture(uClouds, cuv + vec2(0.0025, 0.0015)).r;
    float ocean = texture(uOcean, vUv).r;
    float lit = max(ndl, 0.0);
    float dayMix = smoothstep(-0.14, 0.18, ndl);
    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), 70.0) * ocean * (1.0 - cl) * 0.9;
    vec3 dcol = day * (0.03 + 1.15 * lit) * (1.0 - clShadow * 0.25);
    dcol = mix(dcol, vec3(0.95, 0.97, 1.0) * (0.04 + 1.05 * lit), cl * 0.88);
    dcol *= mix(vec3(1.0, 0.5, 0.3), vec3(1.0), smoothstep(-0.05, 0.35, ndl));
    vec3 ncol = lights * vec3(1.0, 0.78, 0.5) * 2.6 * (1.0 - cl * 0.85) * uLights + vec3(0.0015, 0.002, 0.006);
    vec3 col = mix(ncol, dcol, dayMix) + spec * vec3(1.0, 0.92, 0.8) * lit;
    float fres = pow(1.0 - max(dot(N, V), 0.0), 3.0);
    col += vec3(0.22, 0.5, 1.0) * fres * smoothstep(-0.35, 0.5, ndl) * 0.85;
    col = 1.0 - exp(-col * 1.7);
    col = pow(col, vec3(1.0 / 2.2));
    o = vec4(col, 1.0);
}
"""

    /** Atmospheric halo: the back faces of a shell slightly larger than the planet, drawn additively. */
    const val ATMOSPHERE_FS = HEAD + """
in vec3 vN;
in vec3 vWorld;
uniform vec3 uSun;
uniform vec3 uCam;
uniform vec3 uCenter;
uniform float uLimb;
uniform vec3 uTint;
out vec4 o;
void main() {
    vec3 N = normalize(vN);
    vec3 V = normalize(uCam - vWorld);
    float f = clamp(dot(-N, V), 0.0, 1.0);
    float i = pow(clamp(f / uLimb, 0.0, 1.0), 1.6) * (1.0 - smoothstep(uLimb, uLimb * 1.6, f));
    vec3 radial = normalize(vWorld - uCenter);
    float sunf = smoothstep(-0.35, 0.55, dot(radial, normalize(uSun)));
    float term = exp(-pow(dot(radial, normalize(uSun)) * 4.0, 2.0));
    vec3 col = mix(uTint, vec3(1.0, 0.5, 0.25), term * 0.6) * i * sunf * 1.4;
    o = vec4(col, 0.0);
}
"""

    /** Planets in the solar-system view: textured, lit from the Sun at the origin, optional ring shadow. */
    const val PLANET_FS = HEAD + """
in vec3 vN;
in vec3 vWorld;
in vec2 vUv;
uniform sampler2D uTex;
uniform vec3 uCam;
uniform vec3 uCenter;
uniform float uAmbient;
uniform float uRing;
uniform vec3 uRingNormal;
uniform vec2 uRingRadii;
uniform sampler2D uRingTex;
uniform float uSelf;
out vec4 o;
void main() {
    vec3 N = normalize(vN);
    vec3 L = normalize(-uCenter);
    vec3 V = normalize(uCam - vWorld);
    vec3 base = pow(texture(uTex, vUv).rgb, vec3(2.2));
    float ndl = dot(N, L);
    float lit = smoothstep(-0.05, 0.25, ndl) * max(ndl, 0.0) * 1.2 + uAmbient;
    if (uRing > 0.5) {
        float denom = dot(L, uRingNormal);
        if (abs(denom) > 1e-4) {
            float t = dot(uCenter - vWorld, uRingNormal) / denom;
            if (t > 0.0) {
                vec3 hit = vWorld + L * t;
                float r = length(hit - uCenter);
                if (r > uRingRadii.x && r < uRingRadii.y) {
                    float u = (r - uRingRadii.x) / (uRingRadii.y - uRingRadii.x);
                    lit *= 1.0 - texture(uRingTex, vec2(u, 0.5)).a * 0.75;
                }
            }
        }
    }
    vec3 col = mix(base * lit, base * 1.4, uSelf);
    float fres = pow(1.0 - max(dot(N, V), 0.0), 4.0);
    col += base * fres * 0.25 * max(ndl, 0.0);
    col = 1.0 - exp(-col * 1.6);
    col = pow(col, vec3(1.0 / 2.2));
    o = vec4(col, 1.0);
}
"""

    /** The Sun as a sphere: granulation noise, limb darkening and a hot rim. */
    const val SUN_FS = HEAD + """
in vec3 vN;
in vec3 vWorld;
in vec2 vUv;
in vec3 vLocal;
uniform sampler2D uTex;
uniform vec3 uCam;
uniform float uTime;
out vec4 o;
float hash(vec3 p) { return fract(sin(dot(p, vec3(127.1, 311.7, 74.7))) * 43758.5453); }
float noise(vec3 p) {
    vec3 i = floor(p); vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}
void main() {
    vec3 N = normalize(vN);
    vec3 V = normalize(uCam - vWorld);
    float mu = max(dot(N, V), 0.0);
    vec3 tex = texture(uTex, vUv).rgb;
    float n = noise(vLocal * 18.0 + vec3(uTime * 0.05)) * 0.5 + noise(vLocal * 40.0 - vec3(uTime * 0.08)) * 0.3;
    vec3 col = tex * (1.15 + n * 0.35);
    float limb = 0.35 + 0.65 * pow(mu, 0.55);
    col *= limb * vec3(1.15, 0.95, 0.75);
    col += vec3(1.0, 0.55, 0.2) * pow(1.0 - mu, 3.0) * 0.6;
    o = vec4(col, 1.0);
}
"""

    const val RING_VS = HEAD + """
in vec3 aPos;
in vec2 aUv;
uniform mat4 uMVP;
uniform mat4 uModel;
out vec3 vWorld;
out float vU;
void main() {
    vWorld = (uModel * vec4(aPos, 1.0)).xyz;
    vU = aUv.x;
    gl_Position = uMVP * vec4(aPos, 1.0);
}
"""

    const val RING_FS = HEAD + """
in vec3 vWorld;
in float vU;
uniform sampler2D uRingTex;
uniform vec3 uCenter;
uniform float uPlanetRadius;
uniform vec3 uCam;
out vec4 o;
void main() {
    vec4 t = texture(uRingTex, vec2(vU, 0.5));
    vec3 L = normalize(-uCenter);
    vec3 rel = vWorld - uCenter;
    float along = dot(rel, L);
    float shadow = 1.0;
    if (along < 0.0) {
        float perp = length(rel - L * along);
        shadow = smoothstep(uPlanetRadius * 0.97, uPlanetRadius * 1.03, perp);
    }
    vec3 col = pow(t.rgb, vec3(2.2)) * (0.15 + 0.95 * shadow);
    col = 1.0 - exp(-col * 1.6);
    col = pow(col, vec3(1.0 / 2.2));
    float a = t.a * 0.95;
    o = vec4(col * a, a);
}
"""
}
