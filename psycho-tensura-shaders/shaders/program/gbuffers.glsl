// Every program that draws the world's shapes. The small files beside the pack's
// root say which one (GB_...) and whether this is the vertex or the fragment half.
#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/util.glsl"

// A creature some mod draws in the see-through way (many of Tensura's are, though nothing of them is see-through).
#ifdef GB_ENTITY_CLEAR
#define GB_TRANSLUCENT
#endif

// These light themselves.
#if defined GB_WATER || defined GB_PARTICLE || defined GB_WEATHER || defined GB_TRANSLUCENT
#define FORWARD
#endif

#ifdef VSH
#include "/lib/wave.glsl"

out vec2 texcoord;
out vec2 lmcoord;
out vec4 glcolor;
out vec3 normalW;
out vec3 playerPos;
flat out int mat;

#if defined GB_TERRAIN || defined GB_WATER
in vec2 mc_Entity;
in vec2 mc_midTexCoord;
#endif

void main() {
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    lmcoord = clamp(((gl_TextureMatrix[1] * gl_MultiTexCoord1).xy - 1.0 / 32.0) * (32.0 / 30.0), 0.0, 1.0);
    glcolor = gl_Color;
#if defined GB_BASIC || defined GB_PARTICLE || defined GB_WEATHER
    normalW = vec3(0.0, 1.0, 0.0);
#else
    normalW = mat3(gbufferModelViewInverse) * normalize(gl_NormalMatrix * gl_Normal);
#endif
    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    playerPos = (gbufferModelViewInverse * viewPos).xyz;
    mat = MAT_DEFAULT;
#if defined GB_ENTITY
    mat = MAT_ENTITY;
#elif defined GB_HAND
    mat = MAT_HAND;
#endif
#if defined GB_TERRAIN || defined GB_WATER
    float id = mc_Entity.x;
    if (id == 10001.0 || id == 10003.0 || id == 10004.0 || id == 10006.0) mat = MAT_PLANT;
    if (id == 10005.0) mat = MAT_LEAVES;
    if (id == 10010.0) mat = MAT_WATER;
    if (id == 10011.0) mat = MAT_LAVA;
    if (id == 10020.0) mat = 100;
    if (id == 10021.0) mat = 101;
#ifdef WAVING_PLANTS
    float sway = swayOf(id, gl_MultiTexCoord0.t < mc_midTexCoord.t);
    if (sway > 0.0) {
        playerPos += windSway(playerPos + cameraPosition, sway) * smoothstep(0.1, 0.8, lmcoord.y);
        viewPos = gbufferModelView * vec4(playerPos, 1.0);
    }
#endif
#endif
    gl_Position = gl_ProjectionMatrix * viewPos;
}
#endif

#ifdef FSH
uniform sampler2D gtexture;

in vec2 texcoord;
in vec2 lmcoord;
in vec4 glcolor;
in vec3 normalW;
in vec3 playerPos;
flat in int mat;

#ifdef FORWARD
#include "/lib/atmos.glsl"
#include "/lib/shadow.glsl"
#include "/lib/lighting.glsl"
#endif

#if defined GB_SKY

/* RENDERTARGETS: 0 */
void main() {
    discard;   // The sky is painted later, in one piece.
}

#elif defined GB_DAMAGE

/* RENDERTARGETS: 0 */
void main() {
    vec4 col = texture(gtexture, texcoord) * glcolor;
    if (col.a < alphaTestRef) discard;
    gl_FragData[0] = col;
}

#elif defined GB_EYES

// Glowing eyes and other things drawn as pure light over a creature.
/* RENDERTARGETS: 0,2 */
void main() {
    vec4 col = texture(gtexture, texcoord) * glcolor;
    gl_FragData[0] = vec4(col.rgb * 1.6, col.a);
    gl_FragData[1] = vec4(luma(col.rgb) * col.a, 0.0, 0.0, 0.0);
}

#elif defined GB_GLINT

/* RENDERTARGETS: 0 */
void main() {
    vec4 col = texture(gtexture, texcoord) * glcolor;
    gl_FragData[0] = vec4(col.rgb * 0.8, col.a);
}

#elif defined GB_BEAM

// Beacon beams and the like: light itself, never shaded.
/* RENDERTARGETS: 0,1,2 */
void main() {
    vec4 col = texture(gtexture, texcoord) * glcolor;
    if (col.a < 0.01) discard;
    gl_FragData[0] = vec4(toLinear(col.rgb) * 2.2, col.a);
    gl_FragData[1] = vec4(encodeNormal(vec3(0.0, 1.0, 0.0)), 1.0, 1.0);
    gl_FragData[2] = vec4(0.0, 0.0, 0.0, float(MAT_BEAM) / 255.0);
}

#elif defined FORWARD

/* RENDERTARGETS: 0,1,2 */
void main() {
#ifdef GB_WEATHER
    vec4 col = texture(gtexture, texcoord) * glcolor;
    col.a *= 0.55;
#else
    vec4 col = texture(gtexture, texcoord) * glcolor;
#endif
    vec3 n = normalize(normalW);
#ifdef GB_WATER
    if (mat == MAT_WATER) {
        // Water is painted afterwards, when what lies under it is known. Here only: where it is.
        gl_FragData[0] = vec4(0.0);
        gl_FragData[1] = vec4(encodeNormal(n), lmcoord);
        gl_FragData[2] = vec4(glcolor.rgb, float(MAT_WATER) / 255.0);
        return;
    }
#endif
    if (col.a < 0.004) discard;
    initAtmos();
    float glow = 0.0;
    int how = MAT_PLANT;
#ifdef GB_ENTITY_CLEAR
    col.rgb = mix(col.rgb, entityColor.rgb, entityColor.a);   // the red of a blow
    how = MAT_ENTITY;
#endif
#if defined GB_PARTICLE
    // Sparks and flames carry their own light.
    glow = smoothstep(0.90, 0.99, lmcoord.x) * 0.5;
    // So do fire-coloured ones wherever they are: a spark over lava must not look like soot.
    if (col.r > 0.7 && col.r > col.b * 1.6) glow = max(glow, 0.45);
#endif
    vec3 lit = lightScene(toLinear(col.rgb), n, lmcoord, playerPos, how, glow, dither(gl_FragCoord.xy));
    lit = applyFog(lit, playerPos);
    gl_FragData[0] = vec4(lit, col.a);
    gl_FragData[1] = vec4(encodeNormal(n), lmcoord);
    gl_FragData[2] = vec4(0.0, 0.0, 0.0, float(MAT_PRELIT) / 255.0);
}

#else

// The solid world: only what each surface is. The light comes in the next step.
/* RENDERTARGETS: 0,1,2 */
void main() {
#ifdef GB_BASIC
    vec4 col = glcolor;
#else
    vec4 col = texture(gtexture, texcoord) * glcolor;
    if (col.a < alphaTestRef) discard;
#endif
#ifdef GB_ENTITY
    col.rgb = mix(col.rgb, entityColor.rgb, entityColor.a);
#endif
    float bright = luma(col.rgb);
    float glow = 0.0;
    int m = mat;
    if (m == MAT_LAVA) glow = 1.0;
    if (m == 100) { glow = smoothstep(0.35, 0.75, bright); m = MAT_DEFAULT; }
    if (m == 101) { glow = smoothstep(0.45, 0.85, bright) * 0.45; m = MAT_DEFAULT; }
    // Anything the game itself draws fully bright (a blaze, a lantern of some other mod) glows a little.
    if (glow == 0.0 && lmcoord.x > 0.97 && m != MAT_HAND) glow = smoothstep(0.45, 0.9, bright) * 0.35;
    gl_FragData[0] = col;
    gl_FragData[1] = vec4(encodeNormal(normalize(normalW)), lmcoord);
    gl_FragData[2] = vec4(glow, 0.0, 0.0, float(m) / 255.0);
}

#endif
#endif
