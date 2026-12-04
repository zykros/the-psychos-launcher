// What the sun sees: the picture shadows are read from.
#define SHADOW_PASS
#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/shadow.glsl"

#ifdef VSH
#include "/lib/wave.glsl"
in vec2 mc_Entity;
in vec2 mc_midTexCoord;
out vec2 texcoord;
out vec4 glcolor;

void main() {
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    glcolor = gl_Color;
    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
#ifdef WAVING_PLANTS
    float sway = swayOf(mc_Entity.x, gl_MultiTexCoord0.t < mc_midTexCoord.t);
    if (sway > 0.0) {
        vec2 lm = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
        vec3 playerPos = (shadowModelViewInverse * viewPos).xyz;
        playerPos += windSway(playerPos + cameraPosition, sway) * smoothstep(0.1, 0.8, lm.y);
        viewPos = shadowModelView * vec4(playerPos, 1.0);
    }
#endif
    gl_Position = gl_ProjectionMatrix * viewPos;
    gl_Position.xyz = warpShadow(gl_Position.xyz);
    // Water casts no shadow: its bed is lit through it.
    if (mc_Entity.x == 10010.0) gl_Position = vec4(-10.0, -10.0, -10.0, 1.0);
}
#endif

#ifdef FSH
uniform sampler2D gtexture;
in vec2 texcoord;
in vec4 glcolor;

void main() {
    vec4 col = texture(gtexture, texcoord) * glcolor;
    if (col.a < 0.1) discard;
    gl_FragData[0] = vec4(mix(vec3(1.0), col.rgb, col.a), 1.0);
}
#endif
