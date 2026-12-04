// How a surface is lit. Needs atmos.glsl and shadow.glsl.

vec3 lightScene(vec3 albedo, vec3 n, vec2 lm, vec3 playerPos, int mat, float emissive, float jitter) {
    bool soft = mat == MAT_PLANT || mat == MAT_LEAVES;
    float ndl = dot(n, lightDirW);
    // Smooth light, a little wrapped round so that no face is flat black.
    float diff = saturate(ndl * 0.92 + 0.08);
#ifndef SOFT
#ifdef CEL_SHADING
    diff = smoothstep(0.0, 0.10, ndl) * mix(0.84, 1.0, smoothstep(0.50, 0.58, ndl));
#else
    diff = max(ndl, 0.0);
#endif
#endif
    if (soft) diff = mix(0.78, 1.0, smoothstep(-0.2, 0.6, ndl));
    if (mat == MAT_HAND) diff = max(diff, 0.6);

    vec3 sun = vec3(0.0);
#if !defined NETHER && !defined END
    if (diff > 0.0 && lm.y > 0.02) {
        vec3 vis = mat == MAT_HAND ? vec3(smoothstep(0.3, 0.8, float(eyeBrightnessSmooth.y) / 240.0))
                                   : shadowAt(playerPos, soft ? mix(n, lightDirW, 0.5) : n, jitter, SHADOW_TAPS);
        sun = lightCol * diff * vis * smoothstep(0.02, 0.25, lm.y);
    }
#endif

    // The sky's own light: bluish, a little stronger from above, each side of a block its own shade.
    float side = 0.80 + 0.20 * n.y - 0.07 * abs(n.z) + 0.02 * abs(n.x);
#ifdef SOFT
    // A creature's underside is clearly darker than its back, so its shape reads.
    if (mat == MAT_ENTITY) side = 0.66 + 0.34 * n.y - 0.05 * abs(n.z);
#endif
#if defined NETHER || defined END
    vec3 sky = ambientCol * side;
#else
    float sl = lm.y * lm.y * (0.4 + 0.6 * lm.y);
    vec3 sky = ambientCol * sl * side;
#endif

    float bl = lm.x;
#ifdef HELD_LIGHT
    float held = float(max(heldBlockLightValue, heldBlockLightValue2)) / 15.0;
    if (held > 0.0) bl = max(bl, held * saturate(1.0 - length(playerPos) / (held * 14.0)));
#endif
    vec3 torch = toLinear(vec3(1.0, 0.68, 0.38)) * (bl * bl * bl * 2.4 + bl * 0.12);

    vec3 least = vec3(0.022, 0.026, 0.040) * (0.6 + screenBrightness) * side;
    least += vec3(0.35, 0.40, 0.45) * nightVision;

    vec3 col = albedo * (sun + sky + torch + least);
    col += albedo * emissive * 3.2;
    return col * (1.0 - blindness * 0.8) * (1.0 - darknessFactor * 0.6);
}
