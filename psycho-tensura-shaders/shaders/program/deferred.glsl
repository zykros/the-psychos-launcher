// Lights the solid world, paints the sky behind it and inks the outlines.
#define DEFERRED_PASS
#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/util.glsl"

#ifdef VSH
#include "/program/fullscreen.vsh.glsl"
#endif

#ifdef FSH
#include "/lib/atmos.glsl"
#include "/lib/shadow.glsl"
#include "/lib/lighting.glsl"

in vec2 uv;

float edgeOf(float lap, float z) { return abs(lap) * z / near; }

/* RENDERTARGETS: 0 */
void main() {
    initAtmos();
    float depth = texture(depthtex0, uv).r;
    vec3 viewPos = viewFromDepth(uv, depth);
    vec3 playerPos = playerFromView(viewPos);
    vec3 dir = normalize(mat3(gbufferModelViewInverse) * viewPos);
    float jitter = dither(gl_FragCoord.xy);
    vec4 info = texture(colortex2, uv);
    int mat = int(info.a * 255.0 + 0.5);
    vec3 albedo = texture(colortex0, uv).rgb;
    vec3 col;

    if (depth >= 1.0) {
        col = skyAll(dir, jitter, true);
    } else if (mat == MAT_PRELIT) {
        // Something that lit itself (a see-through creature, a particle drawn early): as it is.
        col = albedo;
    } else if (mat == MAT_BEAM) {
        // A beam is light: it is laid over the haze behind it, so it is never darker than the sky.
        col = albedo + skyAll(dir, jitter, false) * 0.75;
    } else {
        vec4 g = texture(colortex1, uv);
        vec3 n = decodeNormal(g.xy);
        vec3 base = toLinear(albedo);
        col = lightScene(base, n, g.zw, playerPos, mat, info.r, jitter);
#ifndef SOFT
#ifdef RIM_LIGHT
        if (mat == MAT_ENTITY) {
            float rim = pow(1.0 - saturate(dot(n, -dir)), 3.0) * smoothstep(-0.1, 0.4, dot(n, lightDirW));
            col += base * (lightCol + ambientCol) * smoothstep(0.35, 0.45, rim) * 0.5 * g.w;
        }
#endif
#endif
        col = applyFog(col, playerPos);
    }

#ifndef SOFT
#ifdef OUTLINES
    // An ink line wherever depth breaks: the raw depth runs straight along any flat
    // surface, so what is left over when the neighbours are averaged is an edge.
    vec2 px = OUTLINE_WIDTH * max(viewHeight / 1080.0, 1.0) / vec2(viewWidth, viewHeight);
    float dl = texture(depthtex0, uv - vec2(px.x, 0.0)).r;
    float dr = texture(depthtex0, uv + vec2(px.x, 0.0)).r;
    float du = texture(depthtex0, uv + vec2(0.0, px.y)).r;
    float dd = texture(depthtex0, uv - vec2(0.0, px.y)).r;
    float nearest = min(min(min(dl, dr), min(du, dd)), depth);
    if (nearest < 1.0) {
        float z = near * far / (far - nearest * (far - near));
        float lap = max(abs(dl + dr - 2.0 * depth), abs(du + dd - 2.0 * depth));
        float edge = smoothstep(0.035, 0.11, edgeOf(lap, z));
        vec2 at = uv;
        if (nearest == dl) at = uv - vec2(px.x, 0.0);
        else if (nearest == dr) at = uv + vec2(px.x, 0.0);
        else if (nearest == du) at = uv + vec2(0.0, px.y);
        else if (nearest == dd) at = uv - vec2(0.0, px.y);
        vec4 there = texture(colortex2, at);
        int matThere = int(there.a * 255.0 + 0.5);
#ifdef OUTLINE_CREASES
        if (depth < 1.0 && mat != MAT_PRELIT && mat != MAT_BEAM && mat != MAT_PLANT && mat != MAT_LEAVES) {
            vec3 n0 = decodeNormal(texture(colortex1, uv).xy);
            vec3 n1 = decodeNormal(texture(colortex1, uv + vec2(px.x, 0.0)).xy);
            vec3 n2 = decodeNormal(texture(colortex1, uv + vec2(0.0, px.y)).xy);
            float crease = smoothstep(0.25, 0.6, 2.0 - dot(n0, n1) - dot(n0, n2));
            edge = max(edge, crease * 0.38 * (1.0 - smoothstep(12.0, 40.0, z)));
        }
#endif
        // Leaves and grass would turn to scribble: go lightly on them.
        if (matThere == MAT_PLANT || matThere == MAT_LEAVES) edge *= 0.30;
        if (matThere == MAT_PRELIT || matThere == MAT_BEAM) edge = 0.0;
        edge *= 1.0 - smoothstep(48.0, 150.0, z);
        vec3 ink = toLinear(texture(colortex0, at).rgb);
        if (matThere == MAT_PRELIT || matThere == MAT_BEAM) ink = vec3(0.0);
        ink = ink * ink * 0.35 * (ambientCol + lightCol * 0.35 + 0.05);
        col = mix(col, ink, edge * OUTLINE_STRENGTH);
    }
#endif
#endif

#ifdef SOFT
#ifdef CREATURE_EDGES
    // With no ink lines a creature the colour of the sky melts into it: a thin soft
    // shadow round creatures only gives them their shape back.
    {
        vec2 px = max(viewHeight / 1080.0, 1.0) / vec2(viewWidth, viewHeight);
        float dl = texture(depthtex0, uv - vec2(px.x, 0.0)).r;
        float dr = texture(depthtex0, uv + vec2(px.x, 0.0)).r;
        float du = texture(depthtex0, uv + vec2(0.0, px.y)).r;
        float dd = texture(depthtex0, uv - vec2(0.0, px.y)).r;
        float nearest = min(min(min(dl, dr), min(du, dd)), depth);
        if (nearest < 1.0) {
            vec2 at = uv;
            if (nearest == dl) at = uv - vec2(px.x, 0.0);
            else if (nearest == dr) at = uv + vec2(px.x, 0.0);
            else if (nearest == du) at = uv + vec2(0.0, px.y);
            else if (nearest == dd) at = uv - vec2(0.0, px.y);
            if (int(texture(colortex2, at).a * 255.0 + 0.5) == MAT_ENTITY) {
                float z = near * far / (far - nearest * (far - near));
                float lap = max(abs(dl + dr - 2.0 * depth), abs(du + dd - 2.0 * depth));
                float edge = smoothstep(0.035, 0.11, edgeOf(lap, z)) * (1.0 - smoothstep(40.0, 110.0, z));
                vec3 ink = toLinear(texture(colortex0, at).rgb);
                ink = ink * 0.30 * (ambientCol + lightCol * 0.35 + 0.05);
                col = mix(col, ink, edge * 0.55);
            }
        }
    }
#endif
#endif

    gl_FragData[0] = vec4(col, 1.0);
}
#endif
