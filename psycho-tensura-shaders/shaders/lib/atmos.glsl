// The time of day, the colour of the light, the sky and its clouds.
// Needs uniforms.glsl and util.glsl. Call initAtmos() first.

vec3 sunDirW, moonDirW, lightDirW;
float sunH, dayF, duskF, nightF, rainF;
vec3 lightCol, ambientCol;

void initAtmos() {
    sunDirW = normalize(mat3(gbufferModelViewInverse) * sunPosition);
    moonDirW = normalize(mat3(gbufferModelViewInverse) * moonPosition);
    lightDirW = normalize(mat3(gbufferModelViewInverse) * shadowLightPosition);
    sunH = sunDirW.y;
    dayF = smoothstep(-0.10, 0.22, sunH);
    duskF = smoothstep(0.40, 0.03, abs(sunH + 0.02));
    nightF = 1.0 - smoothstep(-0.22, 0.02, sunH);
    rainF = rainStrength;
#if defined NETHER
    lightCol = vec3(0.0);
    ambientCol = mix(toLinear(fogColor), vec3(0.30, 0.22, 0.26), 0.55) * 1.5 + vec3(0.10, 0.08, 0.12);
#elif defined END
    lightCol = vec3(0.0);
    ambientCol = vec3(0.34, 0.26, 0.52);
#else
    vec3 sunC = mix(toLinear(vec3(1.0, 0.50, 0.22)) * 2.6, toLinear(vec3(1.0, 0.95, 0.82)) * 2.5, smoothstep(0.0, 0.42, sunH));
    vec3 moonC = toLinear(vec3(0.42, 0.60, 1.0)) * 0.55;
    float handover = smoothstep(0.0, 0.07, abs(sunH));
    lightCol = (sunH > 0.0 ? sunC : moonC) * handover * (1.0 - rainF * 0.9);
    vec3 amb = mix(toLinear(vec3(0.24, 0.32, 0.60)) * 1.1, toLinear(vec3(0.60, 0.72, 1.0)) * 1.25, dayF);
    amb = mix(amb, toLinear(vec3(0.70, 0.52, 0.80)) * 0.8, duskF * 0.8);
#ifdef SOFT
    // A bright lavender sky light: shade stays open and soft.
    amb = mix(toLinear(vec3(0.24, 0.28, 0.52)) * 0.62, toLinear(vec3(0.72, 0.74, 1.0)) * 1.25, dayF);
    amb = mix(amb, toLinear(vec3(0.86, 0.60, 0.84)) * 0.85, duskF * 0.8);
    lightCol *= mix(vec3(0.65), vec3(1.30, 1.20, 1.0), dayF);
#endif
    ambientCol = mix(amb, vec3(luma(amb)) * 0.8, rainF * 0.7);
#endif
}

// The sky's own colour in a direction, without sun, moon, stars or clouds.
vec3 skyGradient(vec3 d) {
#if defined NETHER
    return toLinear(fogColor);
#elif defined END
    float up = d.y * 0.5 + 0.5;
    return mix(vec3(0.020, 0.010, 0.045), vec3(0.09, 0.04, 0.16), pow(1.0 - abs(d.y), 3.0)) + vec3(0.02, 0.0, 0.04) * up;
#else
    float h = max(d.y, 0.0);
    float horizon = pow(1.0 - h, 3.2);
    vec3 day = mix(toLinear(vec3(0.16, 0.42, 0.92)), toLinear(vec3(0.62, 0.86, 1.0)), horizon);
    day = mix(day, toLinear(vec3(0.86, 0.95, 1.0)), pow(1.0 - h, 14.0) * 0.6);
#ifdef SOFT
    // A pale periwinkle sky that melts into a milky horizon.
    horizon = pow(1.0 - h, 2.4);
    day = mix(toLinear(vec3(0.50, 0.54, 0.94)), toLinear(vec3(0.82, 0.80, 1.0)), horizon) * 1.7;
    day = mix(day, toLinear(vec3(0.92, 0.89, 1.0)) * 1.9, pow(1.0 - h, 7.0) * 0.85);
#endif
    vec3 night = mix(vec3(0.006, 0.011, 0.040), vec3(0.022, 0.055, 0.135), horizon);
    night += vec3(0.0, 0.03, 0.045) * pow(1.0 - h, 10.0);
#ifdef SOFT
    night *= 0.55;
#endif
    vec3 col = mix(night, day, dayF);

    vec2 flat_ = normalize(d.xz + 1e-5);
    vec2 sunFlat = normalize(sunDirW.xz + 1e-5);
    float toSun = pow(clamp(dot(flat_, sunFlat) * 0.5 + 0.5, 0.0, 1.0), 1.6);
    vec3 duskTop = toLinear(vec3(0.22, 0.25, 0.60));
    vec3 duskMid = mix(toLinear(vec3(0.58, 0.44, 0.78)), toLinear(vec3(1.0, 0.50, 0.50)), toSun);
    vec3 duskLow = mix(toLinear(vec3(0.72, 0.56, 0.82)), toLinear(vec3(1.0, 0.70, 0.26)), toSun);
    vec3 dusk = mix(duskTop, duskMid, smoothstep(0.0, 0.7, horizon));
    dusk = mix(dusk, duskLow, smoothstep(0.55, 1.0, horizon));
#ifdef SOFT
    // Dusk is one soft wash of pink and peach, brightest toward the sun.
    duskTop = toLinear(vec3(0.62, 0.50, 0.80));
    duskMid = mix(toLinear(vec3(0.86, 0.66, 0.86)), toLinear(vec3(1.0, 0.72, 0.74)), toSun);
    duskLow = mix(toLinear(vec3(0.90, 0.76, 0.90)), toLinear(vec3(1.0, 0.86, 0.72)), toSun);
    dusk = mix(duskTop, duskMid, smoothstep(0.0, 0.6, horizon));
    dusk = mix(dusk, duskLow, smoothstep(0.45, 1.0, horizon));
#endif
#ifdef SOFT
    dusk *= 1.8;
#endif
    dusk *= mix(0.35, 1.0, smoothstep(-0.2, 0.05, sunH));
    col = mix(col, dusk, duskF);

    col = mix(col, vec3(luma(col)) * mix(0.55, 0.8, dayF), rainF * 0.85);
    // Below the horizon: a soft floor, so the world's edge is never a hard line.
#ifndef SOFT
    col = mix(col, col * 0.75, smoothstep(0.0, -0.5, d.y));
#endif
    return col;
#endif
}

// The warm glow round the sun, also used to tint fog toward it.
vec3 sunGlow(vec3 d) {
#if defined NETHER || defined END
    return vec3(0.0);
#else
    float s = max(dot(d, sunDirW), 0.0);
    float up = smoothstep(-0.12, 0.05, sunH) * (1.0 - rainF);
    vec3 warm = mix(toLinear(vec3(1.0, 0.45, 0.18)), toLinear(vec3(1.0, 0.92, 0.75)), smoothstep(0.0, 0.4, sunH));
#ifdef SOFT
    return warm * (pow(s, 3.0) * 0.22 + pow(s, 14.0) * 0.30 + pow(s, 60.0) * 0.45) * up;
#else
    return warm * (pow(s, 6.0) * 0.20 + pow(s, 40.0) * 0.55) * up;
#endif
#endif
}

#if !defined NETHER && !defined END
float cloudField(vec2 p) {
    float t = frameTimeCounter * 0.012;
    p += vec2(t, t * 0.35);
    float big = vnoise(p * 0.55) * 0.55 + vnoise(p * 1.25 + 17.0) * 0.27;
    // Rounded bumps with sharp creases between them eat into the edge: this is what makes
    // the outline a row of puffs, and cuts thin threads of cloud into separate tufts.
    float puffs = abs(vnoise(p * 2.7 + vec2(t * 0.6, 0.0)) * 2.0 - 1.0) * 0.65 + abs(vnoise(p * 6.3 + 5.0) * 2.0 - 1.0) * 0.35;
    return big + 0.10 - (1.0 - puffs) * 0.16;
}

// Only the big shapes, for shading: the fine detail would speckle the cloud.
float cloudShape(vec2 p) {
    float t = frameTimeCounter * 0.012;
    p += vec2(t, t * 0.35);
    return vnoise(p * 0.55) * 0.55 + vnoise(p * 1.25 + 17.0) * 0.27;
}

// Painted clouds: a short walk through a slab of sky, flat below and domed above,
// shaded in three flat tones.
vec4 clouds(vec3 d, float jitter, int steps) {
    if (d.y < 0.015) return vec4(0.0);
    float cover = mix(0.50 + nightF * 0.08, 0.34, rainF) / CLOUD_COVER;
    vec2 sunFlat = lightDirW.xz;
    vec3 lit = mix(vec3(0.10, 0.13, 0.26), vec3(2.35, 2.32, 2.25), dayF);
    vec3 mid = mix(vec3(0.05, 0.07, 0.16), toLinear(vec3(0.80, 0.88, 1.0)) * 1.7, dayF);
    vec3 dark = mix(vec3(0.02, 0.03, 0.08), toLinear(vec3(0.50, 0.64, 0.92)) * 1.35, dayF);
    vec3 duskLit = toLinear(vec3(1.0, 0.72, 0.50)) * 2.4;
    vec3 duskMid = toLinear(vec3(0.95, 0.50, 0.52)) * 1.3;
    vec3 duskDark = toLinear(vec3(0.42, 0.34, 0.62)) * 0.8;
    float dk = duskF * smoothstep(-0.25, 0.0, sunH);
    lit = mix(lit, duskLit, dk);
    mid = mix(mid, duskMid, dk);
    dark = mix(dark, duskDark, dk);
#ifdef SOFT
    lit = mix(vec3(0.10, 0.13, 0.26), toLinear(vec3(1.0, 0.98, 0.97)) * 3.0, dayF);
    mid = mix(vec3(0.05, 0.07, 0.16), toLinear(vec3(0.86, 0.83, 1.0)) * 2.4, dayF);
    dark = mix(vec3(0.02, 0.03, 0.08), toLinear(vec3(0.66, 0.64, 0.92)) * 1.9, dayF);
    lit = mix(lit, toLinear(vec3(1.0, 0.82, 0.76)) * 3.2, dk);
    mid = mix(mid, toLinear(vec3(1.0, 0.68, 0.78)) * 2.5, dk);
    dark = mix(dark, toLinear(vec3(0.74, 0.54, 0.84)) * 1.8, dk);
#endif
    float grey = rainF * 0.8;
    lit = mix(lit, vec3(luma(mid)) * 0.75, grey);
    mid = mix(mid, vec3(luma(mid)) * 0.6, grey);
    dark = mix(dark, vec3(luma(dark)) * 0.5, grey);

    // Low in the sky the slab is made thinner: seen from the side, its slices would
    // otherwise pull apart into stripes.
    float thick = mix(0.10, 0.55, smoothstep(0.06, 0.50, d.y));
    vec2 flatWay = d.xz / (d.y + 0.07);
    vec4 sum = vec4(0.0);
    float inv = 1.0 / float(steps);
    float below = 0.0;
    for (int i = 0; i < steps; i++) {
        float t = (float(i) + 0.5) * inv;
        vec2 p = flatWay * (1.6 + t * thick);
        float f = cloudField(p);
        float edge = f - (cover + t * t * 0.30);
        if (edge > 0.0) {
#ifdef SOFT
            float a = smoothstep(0.0, 0.14, edge) * 0.5;
#else
            float a = smoothstep(0.0, 0.03, edge);
#endif
            // Where exactly between the last slice and this one the cloud begins: without
            // this each slice shows as a step in the shading.
            float lo = below, hi = t;
            for (int k = 0; k < 3; k++) {
                float m = (lo + hi) * 0.5;
                if (cloudField(flatWay * (1.6 + m * thick)) - (cover + m * m * 0.30) > 0.0) hi = m; else lo = m;
            }
            float at = sum.a < 0.01 ? hi : t;
            float toward = cloudShape(p + sunFlat * 0.30) - cloudShape(p);
            float tone = 0.50 + at * 0.55 + (1.0 - smoothstep(0.0, 0.10, edge)) * 0.25 - toward * 3.2;
#ifdef SOFT
            // Soft cotton: the tones run into one another.
            vec3 c = mix(dark, mid, smoothstep(0.15, 0.50, tone));
            c = mix(c, lit, smoothstep(0.42, 0.90, tone));
#else
            vec3 c = mix(dark, mid, smoothstep(0.33, 0.38, tone));
            c = mix(c, lit, smoothstep(0.62, 0.68, tone));
#endif
            sum.rgb += c * a * (1.0 - sum.a);
            sum.a += a * (1.0 - sum.a);
            if (sum.a > 0.97) break;
        }
        below = t;
    }
    sum *= smoothstep(0.015, 0.16, d.y);
    return sum;
}

#ifdef CONSTELLATIONS
#include "/lib/constellations.glsl"

// One star picture, drawn round a spot in the turning sky. Its top points at the top of the sky.
vec3 starPicture(vec3 sd, vec3 centre, int which) {
    const float size = 0.23;
    if (dot(sd, centre) < 0.925) return vec3(0.0);
    vec3 up = normalize(vec3(-1.0, 0.0, 0.0) - centre * -centre.x);
    vec3 right = cross(up, centre);
    vec2 q = vec2(dot(sd, right), dot(sd, up)) / size;
    float lines = 0.0;
    vec3 glow = vec3(0.0);
    int first = CONSTELLATION_START[which];
    int last = CONSTELLATION_START[which + 1];
    for (int i = 0; i < CONSTELLATION_LONGEST; i++) {
        int k = first + i;
        if (k >= last) break;
        vec3 star = CONSTELLATION_STARS[k];
        vec2 rel = q - star.xy;
        float r = length(rel);
        float twinkle = 0.8 + 0.2 * sin(frameTimeCounter * 2.3 + float(k) * 1.7);
        float spikes = smoothstep(0.012, 0.0, abs(rel.x)) * smoothstep(0.16, 0.0, abs(rel.y)) + smoothstep(0.012, 0.0, abs(rel.y)) * smoothstep(0.16, 0.0, abs(rel.x));
        glow += mix(vec3(0.75, 0.88, 1.0), vec3(1.0, 0.93, 0.8), fract(float(k) * 0.618)) * (smoothstep(0.045, 0.0, r) * 3.0 + exp(-r * 22.0) * 0.5 + spikes * 0.8) * twinkle;
        if (star.z > 0.5) {
            vec2 e = CONSTELLATION_STARS[k + 1].xy - star.xy;
            float h = clamp(dot(rel, e) / dot(e, e), 0.0, 1.0);
            lines = max(lines, smoothstep(0.020, 0.004, length(rel - e * h)));
        }
    }
    return vec3(0.45, 0.65, 1.0) * lines * (0.16 + 0.04 * sin(frameTimeCounter * 0.8)) + glow;
}
#endif

vec3 stars(vec3 d) {
    vec3 col = vec3(0.0);
    float vis = nightF * (1.0 - rainF) * smoothstep(-0.06, 0.22, d.y);
    if (vis <= 0.0) return col;
    // The stars turn with the sun and moon: this is the direction in the sky's own turning frame.
    vec3 axis = normalize(cross(sunDirW, vec3(1.0, 0.0, 0.0)));
    if (axis.z < 0.0) axis = -axis;
    vec3 sd = vec3(dot(d, sunDirW), dot(d, cross(axis, sunDirW)), dot(d, axis));

    // The river of stars: a bright band of pink and blue cloud with dark lanes.
    float across = dot(sd, normalize(vec3(0.30, 0.55, -0.78)));
    float band = exp(-across * across * 11.0);
    float cloudy = vnoise(sd.xy * 7.0 + 3.0) * 0.5 + vnoise(sd.yz * 7.0 + 11.0) * 0.5;
    float fine = vnoise(sd.xy * 23.0 + 5.0) * 0.5 + vnoise(sd.zx * 23.0 + 9.0) * 0.5;
    float lanes = smoothstep(0.22, 0.70, vnoise(sd.yz * 11.0 + 40.0) * 0.6 + fine * 0.4 + abs(across) * 0.8);
    vec3 river = mix(vec3(0.16, 0.26, 0.80), vec3(0.95, 0.50, 0.75), smoothstep(0.35, 0.75, cloudy));
    river = mix(river, vec3(1.0, 0.88, 0.75), exp(-across * across * 90.0) * 0.7);
    col += river * band * (0.25 + cloudy * 0.9) * mix(0.45, 1.0, lanes) * 0.22;
    // Faint coloured clouds elsewhere, so no part of the sky is empty.
    col += mix(vec3(0.10, 0.30, 0.55), vec3(0.45, 0.20, 0.60), fine) * smoothstep(0.50, 0.85, cloudy) * 0.030;

    for (int layer = 0; layer < 4; layer++) {
        float scale = layer == 0 ? 55.0 : (layer == 1 ? 110.0 : (layer == 2 ? 210.0 : 360.0));
        vec3 p = sd * scale;
        vec3 cell = floor(p);
        float h = hash13(cell + float(layer) * 31.0);
        float chance = (layer == 0 ? 0.13 : (layer == 1 ? 0.25 : (layer == 2 ? 0.40 : 0.50))) + band * 0.30;
        if (h < chance) {
            vec3 centre = cell + 0.5 + (vec3(hash13(cell + 1.7), hash13(cell + 5.3), hash13(cell + 9.1)) - 0.5) * 0.6;
            float dist = length(p - centre);
            float pick = fract(h * 613.0);
            float size = mix(0.07, 0.19, pick * pick);
            float twinkle = 0.72 + 0.28 * sin(frameTimeCounter * (1.5 + fract(h * 91.0) * 3.5) + h * 400.0);
            float hue = fract(h * 37.0);
            vec3 tint = hue < 0.6 ? mix(vec3(0.70, 0.84, 1.0), vec3(1.0), hue / 0.6) : mix(vec3(1.0, 0.92, 0.72), vec3(1.0, 0.70, 0.62), (hue - 0.6) / 0.4);
            float power = layer == 0 ? 3.4 : (layer == 1 ? 1.9 : (layer == 2 ? 1.0 : 0.55));
            col += tint * (smoothstep(size, 0.0, dist) * power + (layer == 0 ? exp(-dist * 9.0) * 0.35 * pick : 0.0)) * twinkle;
        }
    }

#ifdef CONSTELLATIONS
    // Four star pictures a night, a different four each night, each in its own quarter of the sky.
    float night = float(worldDay);
    int base = int(hash12(vec2(night, 7.0)) * float(CONSTELLATIONS_COUNT));
    int stride = hash12(vec2(night, 13.0)) < 0.5 ? 5 : 7;
    for (int slot = 0; slot < 4; slot++) {
        vec2 where = vec2(slot < 2 ? 0.70 : -0.66, (slot & 1) == 0 ? 0.52 : -0.50);
        where += (vec2(hash12(vec2(night, float(slot))), hash12(vec2(night, float(slot) + 20.0))) - 0.5) * 0.24;
        int which = (base + slot * stride) % CONSTELLATIONS_COUNT;
        col += starPicture(sd, normalize(vec3(-1.0, where)), which);
    }
#endif

#ifdef SHOOTING_STARS
    float slot = floor(frameTimeCounter / 4.0);
    float when = fract(frameTimeCounter / 4.0);
    if (hash12(vec2(slot, 3.0)) > 0.35 && when < 0.16) {
        vec3 from = normalize(vec3(hash12(vec2(slot, 1.0)) - 0.5, 0.45 + hash12(vec2(slot, 2.0)) * 0.4, hash12(vec2(slot, 4.0)) - 0.5));
        vec3 way = normalize(vec3(hash12(vec2(slot, 5.0)) - 0.5, -0.35, hash12(vec2(slot, 6.0)) - 0.5));
        float along = when / 0.16;
        vec3 head = normalize(from + way * along * 0.55);
        vec3 rel = d - head;
        float back = dot(rel, -way);
        float off = length(rel + way * back);
        col += vec3(0.85, 0.95, 1.0) * smoothstep(0.0045, 0.0, off) * smoothstep(0.16, 0.0, back) * step(0.0, back) * 5.0 * sin(along * 3.14159);
    }
#endif
    return col * vis;
}

vec3 moon(vec3 d) {
#ifdef BIG_MOON
    const float size = 0.085;
#else
    const float size = 0.05;
#endif
    vec3 col = vec3(0.0);
    float show = smoothstep(-0.08, 0.05, moonDirW.y) * (1.0 - rainF);
    float c = dot(d, moonDirW);
    if (c > 0.0) {
        vec3 right = normalize(cross(moonDirW, vec3(0.0, 1.0, 0.001)));
        vec3 up = cross(right, moonDirW);
        vec2 q = vec2(dot(d, right), dot(d, up)) / size;
        float r = length(q);
        float glow = exp(-r * 1.6) * 0.20 + exp(-r * 0.45) * 0.045;
        col += toLinear(vec3(0.55, 0.72, 1.0)) * glow;
        if (r < 1.0) {
            vec3 n = vec3(q, sqrt(1.0 - r * r));
            float turn = float(moonPhase) / 8.0 * 6.2831853;
            vec3 l = vec3(sin(turn), 0.0, cos(turn));
            float litSide = smoothstep(-0.03, 0.03, dot(n, l));
            float seas = smoothstep(0.50, 0.58, vnoise(q * 2.3 + 40.0) * 0.6 + vnoise(q * 5.0 + 9.0) * 0.4);
            vec3 face = mix(toLinear(vec3(0.96, 0.97, 1.0)), toLinear(vec3(0.74, 0.80, 0.94)), seas);
            col = mix(col, face * mix(0.04, 1.9, litSide), smoothstep(1.0, 0.97, r));
        }
    }
    return col * show;
}

vec3 sunDisc(vec3 d) {
    float c = dot(d, sunDirW);
    float disc = smoothstep(0.9988, 0.9992, c);
    float show = smoothstep(-0.06, 0.02, sunH) * (1.0 - rainF) * smoothstep(-0.02, 0.0, d.y);
    vec3 warm = mix(toLinear(vec3(1.0, 0.50, 0.20)), toLinear(vec3(1.0, 0.97, 0.88)), smoothstep(0.0, 0.35, sunH));
    return warm * disc * 14.0 * show;
}
#endif

#ifdef SKY_CREATURES
#if !defined NETHER && !defined END && defined DEFERRED_PASS
#include "/lib/creatures.glsl"
#endif
#endif

// The whole sky in a direction. fine: draw discs, stars and full clouds.
vec3 skyAll(vec3 d, float jitter, bool fine) {
    vec3 col = skyGradient(d) + sunGlow(d);
#if !defined NETHER && !defined END
    if (fine) {
        col += stars(d) + moon(d) + sunDisc(d);
    }
#ifdef CLOUDS
    vec4 c = clouds(d, jitter, fine ? CLOUD_STEPS : 5);
    col = mix(col, c.rgb / max(c.a, 1e-4), c.a);
#endif
#ifdef SKY_CREATURES
#ifdef DEFERRED_PASS
    // In front of the clouds: they are big, so they are near.
    if (fine) col = skyCreature(col, d);
#endif
#endif
#elif defined END
    if (fine) {
        vec3 p = d * 120.0;
        vec3 cell = floor(p);
        float h = hash13(cell);
        col += vec3(0.8, 0.6, 1.0) * step(0.992, h) * smoothstep(0.3, 0.0, length(fract(p) - 0.5)) * 1.5;
        col += vec3(0.10, 0.03, 0.18) * smoothstep(0.45, 0.8, vnoise(d.xz * 6.0 / (abs(d.y) + 0.4) + frameTimeCounter * 0.01));
    }
#endif
    return col;
}

// Haze: far things take the colour of the sky behind them.
vec3 applyFog(vec3 col, vec3 playerPos) {
    float dist = length(playerPos);
    vec3 d = playerPos / max(dist, 1e-4);
#if defined NETHER
    float f = 1.0 - exp(-dist * 0.012);
    f = max(f, smoothstep(far * 0.6, far, dist));
    return mix(col, toLinear(fogColor) * 1.2, f);
#elif defined END
    float f = 1.0 - exp(-dist * 0.004);
    return mix(col, skyGradient(d), f);
#else
    float cave = smoothstep(0.0, 0.5, float(eyeBrightnessSmooth.y) / 240.0);
#ifdef SOFT
    float density = mix(0.0034, 0.0060, duskF) + rainF * 0.008;
#else
    float density = mix(0.0016, 0.0032, duskF) + rainF * 0.008;
#endif
    float f = 1.0 - exp(-dist * density);
    f = max(f, smoothstep(far * 0.75, far * 0.99, length(playerPos.xz)));
    vec3 flat_ = normalize(vec3(d.x, max(d.y * 0.4, 0.0) + 0.03, d.z));
    vec3 hazeCol = skyGradient(flat_) + sunGlow(d) * 0.6;
    return mix(col, hazeCol * mix(0.04, 1.0, cave), f);
#endif
}
