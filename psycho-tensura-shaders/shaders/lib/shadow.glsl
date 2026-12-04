// The sun's shadow, read from the shadow picture. Needs initAtmos().
const float SHADOW_WARP = 0.88;

vec3 warpShadow(vec3 clip) {
    float f = length(clip.xy) * SHADOW_WARP + (1.0 - SHADOW_WARP);
    return vec3(clip.xy / f, clip.z * 0.25);
}

#ifndef SHADOW_PASS
uniform sampler2DShadow shadowtex0;
uniform sampler2DShadow shadowtex1;
uniform sampler2D shadowcolor0;

// What part of the light reaches a spot: white in the open, black in shade,
// coloured behind stained glass.
vec3 shadowAt(vec3 playerPos, vec3 n, float jitter, int taps) {
#if defined NETHER || defined END
    return vec3(1.0);
#else
    float dist = length(playerPos);
    float fade = smoothstep(shadowDistance * 0.82, shadowDistance * 0.98, dist);
    if (fade >= 1.0) return vec3(1.0);
    vec3 sv = mat3(shadowModelView) * playerPos + shadowModelView[3].xyz;
    vec3 clip = vec3(shadowProjection[0].x, shadowProjection[1].y, shadowProjection[2].z) * sv + shadowProjection[3].xyz;
    float f = length(clip.xy) * SHADOW_WARP + (1.0 - SHADOW_WARP);
    float texel = 2.0 * shadowDistance / float(shadowMapResolution) * f * f / (1.0 - SHADOW_WARP);
    // Step off the surface, by more where the shadow picture is coarse.
    vec3 off = mat3(shadowModelView) * n * (texel * 1.6 + 0.02);
    clip.xy += vec2(shadowProjection[0].x, shadowProjection[1].y) * off.xy;
    clip.z += shadowProjection[2].z * off.z;
    vec3 sp = warpShadow(clip) * 0.5 + 0.5;
    sp.z -= 0.00012;
#ifdef SOFT
    float spread = SHADOW_SOFTNESS * 2.6 / float(shadowMapResolution);
#else
    float spread = SHADOW_SOFTNESS * 1.3 / float(shadowMapResolution);
#endif
    float angle = jitter * 6.2831853;
    float open = 0.0;
    for (int i = 0; i < taps; i++) {
        float r = sqrt((float(i) + 0.5) / float(taps));
        float a = angle + float(i) * 2.39996;
        open += texture(shadowtex1, vec3(sp.xy + vec2(cos(a), sin(a)) * r * spread, sp.z));
    }
    open /= float(taps);
#ifdef SOFT
    open = open * open * (3.0 - 2.0 * open);
#else
    // A crisp edge, as if cut from paper.
    open = smoothstep(0.30, 0.70, open);
#endif
    vec3 vis = vec3(open);
    if (open > 0.0) {
        float clear = texture(shadowtex0, sp);
        if (clear < 1.0) {
            vec3 tint = texture(shadowcolor0, sp.xy).rgb;
            vis *= mix(tint * tint * 1.4, vec3(1.0), clear);
        }
    }
    return mix(vis, vec3(1.0), fade);
#endif
}

// One plain look at the shadow picture: is this spot in the air sunlit?
float shadowRaw(vec3 playerPos) {
    vec3 sv = mat3(shadowModelView) * playerPos + shadowModelView[3].xyz;
    vec3 clip = vec3(shadowProjection[0].x, shadowProjection[1].y, shadowProjection[2].z) * sv + shadowProjection[3].xyz;
    vec3 sp = warpShadow(clip) * 0.5 + 0.5;
    return texture(shadowtex1, sp);
}
#endif
