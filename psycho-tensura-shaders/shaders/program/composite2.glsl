// The glow: bright parts of the picture, shrunk and blurred at five sizes side by side.
#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/util.glsl"

#ifdef VSH
#include "/program/fullscreen.vsh.glsl"
#endif

#ifdef FSH
const bool colortex0MipmapEnabled = true;
in vec2 uv;

vec3 glowTile(float lod, vec2 corner) {
    float scale = exp2(lod);
    vec2 px = 1.0 / vec2(viewWidth, viewHeight);
    vec2 c = (uv - corner) * scale;
    vec2 pad = px * scale * 2.0;
    if (c.x < -pad.x || c.y < -pad.y || c.x > 1.0 + pad.x || c.y > 1.0 + pad.y) return vec3(0.0);
    vec3 sum = vec3(0.0);
    float total = 0.0;
    for (int x = -3; x <= 3; x++) {
        for (int y = -3; y <= 3; y++) {
            float w = exp(-float(x * x + y * y) / 6.0);
            vec3 s = textureLod(colortex0, clamp(c + vec2(x, y) * px * scale, 0.0, 1.0), lod).rgb;
            if (any(isnan(s)) || any(isinf(s))) s = vec3(0.0);
            float l = luma(s);
            // Everything bright glows softly; what is brighter than white glows fully.
            s *= smoothstep(0.5, 2.6, l);
            sum += min(s, vec3(24.0)) * w;
            total += w;
        }
    }
    return sum / total;
}

/* RENDERTARGETS: 3 */
void main() {
    vec3 col = vec3(0.0);
#ifdef BLOOM
    col += glowTile(2.0, vec2(0.0, 0.0));
    col += glowTile(3.0, vec2(0.0, 0.26));
    col += glowTile(4.0, vec2(0.135, 0.26));
    col += glowTile(5.0, vec2(0.2075, 0.26));
    col += glowTile(6.0, vec2(0.135, 0.3325));
#endif
    gl_FragData[0] = vec4(col, 1.0);
}
#endif
