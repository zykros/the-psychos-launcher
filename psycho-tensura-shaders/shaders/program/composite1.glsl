// Lays the shafts of light over the picture, smoothed.
#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/util.glsl"

#ifdef VSH
#include "/program/fullscreen.vsh.glsl"
#endif

#ifdef FSH
#include "/lib/atmos.glsl"
in vec2 uv;

/* RENDERTARGETS: 0 */
void main() {
    vec3 col = texture(colortex0, uv).rgb;
#ifdef SUN_RAYS
#if !defined NETHER && !defined END
    initAtmos();
    vec2 px = 1.0 / vec2(viewWidth, viewHeight);
    float rays = 0.0;
    for (int x = -1; x <= 2; x++) {
        for (int y = -1; y <= 2; y++) {
            rays += texture(colortex0, uv + (vec2(x, y) - 0.5) * px).a;
        }
    }
    rays /= 16.0;
    vec3 dir = normalize(mat3(gbufferModelViewInverse) * viewFromDepth(uv, 1.0));
    float toward = max(dot(dir, lightDirW), 0.0);
    float phase = 0.18 + pow(toward, 3.0) * 0.9 + pow(toward, 24.0) * 1.2;
    float thick = mix(0.10, 0.30, duskF) + (isEyeInWater == 1 ? 0.35 : 0.0) + nightF * 0.15;
    vec3 tint = isEyeInWater == 1 ? lightCol * vec3(0.4, 0.9, 1.0) : lightCol;
    col += tint * rays * phase * thick * SUN_RAY_STRENGTH;
#endif
#endif
    gl_FragData[0] = vec4(col, 1.0);
}
#endif
