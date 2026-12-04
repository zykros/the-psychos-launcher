// Adds the glow, then turns light into the colours of the screen.
#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/util.glsl"

#ifdef VSH
#include "/program/fullscreen.vsh.glsl"
#endif

#ifdef FSH
in vec2 uv;

vec3 tileAt(float lod, vec2 corner) {
    return texture(colortex3, uv / exp2(lod) + corner).rgb;
}

/* RENDERTARGETS: 0 */
void main() {
    vec3 col = texture(colortex0, uv).rgb;
    if (any(isnan(col)) || any(isinf(col))) col = vec3(0.0);
#ifdef BLOOM
    vec3 glow = tileAt(2.0, vec2(0.0, 0.0)) * 0.9 + tileAt(3.0, vec2(0.0, 0.26)) + tileAt(4.0, vec2(0.135, 0.26)) * 1.1
              + tileAt(5.0, vec2(0.2075, 0.26)) * 1.2 + tileAt(6.0, vec2(0.135, 0.3325)) * 1.3;
    glow /= 5.5;
    col += glow * 0.30 * BLOOM_STRENGTH;
    // The soft haze of a painted background: lighten the picture by its own blur.
#ifdef SOFT
    vec3 hazy = glow * 0.22 * SOFT_GLOW;
#else
    vec3 hazy = glow * 0.55 * SOFT_GLOW;
#endif
    col = col + hazy * (1.0 - saturate(luma(col) * 0.5));
#endif

    float cave = 1.0 - smoothstep(0.0, 0.6, float(eyeBrightnessSmooth.y) / 240.0);
#ifdef SOFT
    col *= 0.95 * BRIGHTNESS * (1.0 + cave * 0.5);
#else
    col *= 0.60 * BRIGHTNESS * (1.0 + cave * 0.5);
#endif

    // Keeps colour in the highlights instead of washing them to white.
    float l = luma(col);
    vec3 byLight = col * ((1.0 + l / 16.0) / (1.0 + l));
    vec3 byChannel = col * (1.0 + col / 16.0) / (1.0 + col);
    col = mix(byLight, byChannel, 0.55);

    col = pow(max(col, 0.0), vec3(1.0 / 2.2));
    // A gentle curve, richer colour, cool shadows and warm lights.
#ifdef SOFT
    // Gentle and pastel: shadows lifted toward lavender, no hard contrast.
    col = mix(col, col * col * (3.0 - 2.0 * col), 0.24);
    float grey = luma(col);
    col = mix(vec3(grey), col, 1.24 * SATURATION);
    col = mix(col, vec3(1.0) - (vec3(1.0) - col) * (vec3(1.0) - vec3(0.022, 0.020, 0.045)), 1.0 - grey);
    col += vec3(0.010, 0.002, -0.006) * grey;
#else
    col = mix(col, col * col * (3.0 - 2.0 * col), 0.30);
    float grey = luma(col);
    col = mix(vec3(grey), col, 1.22 * SATURATION);
    col += vec3(-0.012, 0.0, 0.022) * (1.0 - grey) + vec3(0.012, 0.004, -0.012) * grey;
#endif
#ifdef VIGNETTE
    vec2 c = uv - 0.5;
    col *= 1.0 - dot(c, c) * 0.28;
#endif
    col = clamp(col, 0.0, 1.0);
    col += (dither(gl_FragCoord.xy + 13.0) - 0.5) / 255.0;
    gl_FragData[0] = vec4(col, luma(col));
}
#endif
