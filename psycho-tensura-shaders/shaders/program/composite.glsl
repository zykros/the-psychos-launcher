// After everything see-through is drawn: paints the water, the murk for a
// swimmer, and measures the shafts of light (kept in the last channel).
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

float waveHeight(vec2 p) {
    float t = frameTimeCounter;
    return vnoise(p * 0.45 + vec2(t * 0.35, t * 0.12)) * 0.6 + vnoise(p * 1.1 - vec2(t * 0.22, t * 0.4)) * 0.3
         + vnoise(p * 2.6 + vec2(-t * 0.5, t * 0.3)) * 0.1;
}

// Follows a mirrored ray across the picture until it meets something.
bool mirror(vec3 from, vec3 way, float jitter, out vec2 hit) {
    float stride = 0.5;
    vec3 p = from + way * stride * (0.4 + jitter);
    for (int i = 0; i < 18; i++) {
        vec4 clip = gbufferProjection * vec4(p, 1.0);
        vec2 at = clip.xy / clip.w * 0.5 + 0.5;
        if (clip.w <= 0.0 || at.x < 0.0 || at.x > 1.0 || at.y < 0.0 || at.y > 1.0) return false;
        float d = texture(depthtex1, at).r;
        float there = -viewFromDepth(at, d).z;
        float gap = -p.z - there;
        if (gap > 0.0) {
            if (d < 1.0 && gap < stride * 2.0 + 1.0) {
                hit = at;
                return d > 0.56;   // never the hand
            }
            return false;
        }
        stride *= 1.32;
        p += way * stride;
    }
    return false;
}

/* RENDERTARGETS: 0 */
void main() {
    initAtmos();
    float d0 = texture(depthtex0, uv).r;
    vec3 view0 = viewFromDepth(uv, d0);
    vec3 player0 = playerFromView(view0);
    float dist0 = length(view0);
    vec3 dir = normalize(mat3(gbufferModelViewInverse) * view0);
    float jitter = dither(gl_FragCoord.xy);
    vec4 info = texture(colortex2, uv);
    int mat = int(info.a * 255.0 + 0.5);
    vec3 col = texture(colortex0, uv).rgb;

    if (mat == MAT_WATER && d0 < 1.0) {
        vec4 g = texture(colortex1, uv);
        vec3 n = decodeNormal(g.xy);
        vec2 lm = g.zw;
        vec3 world = player0 + cameraPosition;
        vec3 wn = n;
        if (n.y > 0.9 && WATER_WAVES > 0.0) {
            float e = 0.12;
            float h = waveHeight(world.xz);
            vec2 slope = vec2(waveHeight(world.xz + vec2(e, 0.0)) - h, waveHeight(world.xz + vec2(0.0, e)) - h) / e;
            wn = normalize(vec3(-slope.x * 0.16 * WATER_WAVES, 1.0, -slope.y * 0.16 * WATER_WAVES));
        }
        // What lies under the water, seen a little bent.
        vec2 bent = uv + wn.xz * 0.035 / (1.0 + dist0 * 0.08);
        float dB = texture(depthtex1, bent).r;
        if (dB <= d0 || int(texture(colortex2, bent).a * 255.0 + 0.5) != MAT_WATER) {
            bent = uv;
            dB = texture(depthtex1, uv).r;
        }
        vec3 behind = texture(colortex0, bent).rgb;
        vec3 bed = playerFromView(viewFromDepth(bent, dB));
        float through = max(length(bed) - dist0, 0.0);
        float deep = max(player0.y - bed.y, 0.0);

        vec3 vis = shadowAt(player0, n, jitter, 4);
        float skyl = lm.y * lm.y;
        vec3 light = ambientCol * skyl + lightCol * vis * 0.6 * smoothstep(0.0, 0.3, lm.y) + toLinear(vec3(1.0, 0.68, 0.38)) * lm.x * lm.x * lm.x + 0.02;

        if (isEyeInWater == 1) {
            col = behind;
        } else {
            // Clear and turquoise in the shallows, deep blue where the bed falls away.
            vec3 tint = toLinear(info.rgb);
            vec3 shallow = mix(tint, vec3(0.10, 0.62, 0.62), 0.55);
            vec3 abyss = mix(tint, vec3(0.03, 0.16, 0.50), 0.55);
            vec3 body = mix(shallow, abyss, smoothstep(1.0, 9.0, through)) * light * 0.75;
            vec3 keep = exp(-through * vec3(0.34, 0.11, 0.09));
            col = mix(body, behind * mix(vec3(1.0), shallow * 2.2, 0.35), keep);

            float facing = saturate(dot(wn, -dir));
            float fres = 0.03 + 0.97 * pow(1.0 - facing, 5.0);
            vec3 r = reflect(dir, wn);
            r.y = abs(r.y);
            vec3 mirrored = skyAll(r, jitter, false) * skyl;
#ifdef WATER_REFLECTIONS
            vec2 hit;
            if (mirror(view0, normalize(mat3(gbufferModelView) * r), jitter, hit)) {
                vec2 fromEdge = min(hit, 1.0 - hit);
                float sure = smoothstep(0.0, 0.08, min(fromEdge.x, fromEdge.y));
                mirrored = mix(mirrored, texture(colortex0, hit).rgb, sure);
            }
#endif
            // Far water seen flat-on would be a pure mirror of the bright horizon, a white band
            // lying on the land: it keeps some of its own colour instead.
            mirrored = mix(mirrored, mirrored * (0.35 + abyss * 2.0), 0.6) * 0.8;
            col = mix(col, mirrored, min(fres, 0.5));

            // The sun on the water: a path of hard little sparkles.
            float glint = pow(max(dot(r, lightDirW), 0.0), 260.0);
            float spark = smoothstep(0.55, 0.62, vnoise(world.xz * 5.0 + frameTimeCounter * vec2(0.9, -0.6)) * 0.6 + vnoise(world.xz * 11.0 - frameTimeCounter * 0.7) * 0.4);
            float broad = pow(max(dot(r, lightDirW), 0.0), 22.0);
            col += lightCol * vis * (smoothstep(0.25, 0.4, glint) * 3.0 + broad * spark * 2.2);
#ifdef WATER_FOAM
            if (n.y > 0.9) {
                float wobble = vnoise(world.xz * 2.2 + frameTimeCounter * 0.25) * 0.22 + sin(frameTimeCounter * 0.9 + world.x + world.z) * 0.04;
                float foam = 1.0 - smoothstep(0.14 + wobble, 0.20 + wobble, deep);
                foam = max(foam, (1.0 - smoothstep(0.42 + wobble, 0.46 + wobble, deep)) * step(0.36 + wobble, deep) * 0.45);
                col = mix(col, vec3(0.95, 1.0, 1.0) * (light * 0.9 + 0.02), foam * 0.85);
            }
#endif
        }
        col = applyFog(col, player0);
    }

    if (isEyeInWater == 1) {
        float light = float(eyeBrightnessSmooth.y) / 240.0;
        vec3 murk = vec3(0.03, 0.30, 0.42) * (ambientCol + lightCol * 0.4) * (0.15 + light) * 0.6;
        col = mix(murk, col * vec3(0.55, 0.92, 1.0), exp(-dist0 * 0.045));
    } else if (isEyeInWater == 2) {
        col = mix(vec3(2.6, 0.55, 0.05), col, exp(-dist0 * 1.2));
    } else if (isEyeInWater == 3) {
        col = mix(vec3(0.9, 0.95, 1.0) * (ambientCol + lightCol * 0.3), col, exp(-dist0 * 0.9));
    }

    float rays = 0.0;
#ifdef SUN_RAYS
#if !defined NETHER && !defined END
    float reach = min(dist0, shadowDistance * 0.7);
    const int steps = 10;
    for (int i = 0; i < steps; i++) {
        vec3 p = normalize(player0) * reach * (float(i) + jitter) / float(steps);
        rays += shadowRaw(p);
    }
    rays = rays / float(steps) * reach / (shadowDistance * 0.7);
#endif
#endif
    gl_FragData[0] = vec4(col, rays);
}
#endif
