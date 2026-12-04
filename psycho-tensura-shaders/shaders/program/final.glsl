#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/util.glsl"

#ifdef VSH
#include "/program/fullscreen.vsh.glsl"
#endif

#ifdef FSH
in vec2 uv;

void main() {
    vec3 col = texture(colortex0, uv).rgb;
#ifdef FXAA
    // Smooths stair-stepped edges: where brightness jumps, blend along the edge.
    vec2 px = 1.0 / vec2(viewWidth, viewHeight);
    float m = texture(colortex0, uv).a;
    float nw = texture(colortex0, uv + vec2(-1.0, -1.0) * px).a;
    float ne = texture(colortex0, uv + vec2(1.0, -1.0) * px).a;
    float sw = texture(colortex0, uv + vec2(-1.0, 1.0) * px).a;
    float se = texture(colortex0, uv + vec2(1.0, 1.0) * px).a;
    float lo = min(m, min(min(nw, ne), min(sw, se)));
    float hi = max(m, max(max(nw, ne), max(sw, se)));
    vec2 dir = vec2(-((nw + ne) - (sw + se)), (nw + sw) - (ne + se));
    float reduce = max((nw + ne + sw + se) * 0.03125, 0.0078125);
    dir = clamp(dir / (min(abs(dir.x), abs(dir.y)) + reduce), -8.0, 8.0) * px;
    vec3 a = 0.5 * (texture(colortex0, uv + dir * (1.0 / 3.0 - 0.5)).rgb + texture(colortex0, uv + dir * (2.0 / 3.0 - 0.5)).rgb);
    vec3 b = a * 0.5 + 0.25 * (texture(colortex0, uv - dir * 0.5).rgb + texture(colortex0, uv + dir * 0.5).rgb);
    float lb = luma(b);
    col = (lb < lo || lb > hi) ? a : b;
#endif
    gl_FragColor = vec4(col, 1.0);
}
#endif
