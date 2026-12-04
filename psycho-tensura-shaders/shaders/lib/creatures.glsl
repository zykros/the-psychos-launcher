// The creatures that cross the sky now and then: pictures only, far away, touching nothing.
// Each is a short flying animation of sixteen frames (see tools/make_creatures.py), played
// round and round. They are timed by the game's own running clock, which never stops, so they
// fly even where the sun stands still; each player's game picks its own.
// In textures/creatures.png, in this order:
// 0 serpent dragon, 1 winged dragon, 2 phoenix, 3 sky whale, 4 pegasus, 5 griffin.
uniform sampler2D colortex4;

const int CREATURE_KINDS = 6;
const float CREATURE_SIZE[6] = float[6](0.52, 0.46, 0.38, 0.62, 0.37, 0.38);    // half the width of its frame, as an angle
const float CREATURE_LOOP[6] = float[6](2.6, 2.2, 1.8, 4.0, 1.5, 1.8);          // seconds for its sixteen frames
const float CREATURE_GLOW[6] = float[6](0.10, 0.0, 1.6, 0.12, 0.10, 0.0);        // its own light
const float CREATURE_TALL = 0.7;                                                // a frame's height over its width

// One frame. q: x from -1 (its nose) to 1 (its tail), y from -0.7 to 0.7. Colour already times alpha.
vec4 creatureFrame(int kind, int frame, vec2 q) {
    vec2 inCell = clamp(vec2(q.x * 0.5 + 0.5, 0.5 - q.y / (2.0 * CREATURE_TALL)), 0.004, 0.996);
    vec2 cell = vec2(float((kind % 2) * 4 + frame % 4), float((kind / 2) * 4 + frame / 4));
    vec4 c = texture(colortex4, (cell + inCell) / vec2(8.0, 12.0));
    return vec4(c.rgb * c.a, c.a);
}

// The creature at a moment of its loop, one frame melting into the next.
vec4 creaturePicture(int kind, vec2 q, float beat) {
    if (abs(q.x) > 1.0 || abs(q.y) > CREATURE_TALL) return vec4(0.0);
    float f = fract(beat) * 16.0;
    int a = int(f) % 16;
    vec4 c = mix(creatureFrame(kind, a, q), creatureFrame(kind, (a + 1) % 16, q), smoothstep(0.25, 0.75, fract(f)));
    return vec4(c.rgb / max(c.a, 1e-4), c.a);
}

// Lays one creature over the sky. lead: how far ahead of the slot's middle it flies, in its own half-lengths (a companion trails).
vec3 oneCreature(vec3 col, vec3 d, int kind, int slot, float u, float scale, float lead, float drop, float phase) {
    float T = frameTimeCounter;
    float seed = float(slot % 4096);
    float turn = hash12(vec2(seed, 5.0)) < 0.5 ? 1.0 : -1.0;
    // Its way across: a long arc that wanders a little, rising and sinking as it goes.
    float along = (u - 0.5) * 1.5 + lead * CREATURE_SIZE[kind] * CREATURE_SCALE + sin(u * 6.2831853 + seed) * 0.05;
    float around = hash12(vec2(seed, 3.0)) * 6.2831853 + turn * along;
    float bob = sin(T * 0.45 + seed + phase * 6.0);
    float swell = sin(u * 9.0 + seed * 1.7 + phase * 3.0);
    float height = 0.42 + hash12(vec2(seed, 11.0)) * 0.30 + sin(u * 3.14159) * 0.06 + bob * 0.018 + swell * 0.035 - drop;
    vec3 centre = vec3(cos(height) * cos(around), sin(height), cos(height) * sin(around));
    float size = CREATURE_SIZE[kind] * CREATURE_SCALE * scale;
    if (dot(d, centre) < cos(size * 1.5)) return col;
    vec3 ahead = vec3(-sin(around), 0.0, cos(around)) * turn;
    vec3 up = normalize(cross(ahead, centre));
    if (up.y < 0.0) up = -up;
    // Measured as angles from its middle, so a huge one is not squashed at its ends.
    vec2 flat2 = vec2(-dot(d, ahead), dot(d, up));
    float away = acos(clamp(dot(d, centre), -1.0, 1.0));
    vec2 q = flat2 / max(length(flat2), 1e-5) * away / size;
    // Nose up as it climbs, down as it sinks.
    float tilt = cos(T * 0.45 + seed + phase * 6.0) * 0.04 + cos(u * 9.0 + seed * 1.7 + phase * 3.0) * 0.10;
    q = mat2(cos(tilt), sin(tilt), -sin(tilt), cos(tilt)) * q;
    vec4 pic = creaturePicture(kind, q, T / CREATURE_LOOP[kind] + phase);
    if (pic.a <= 0.01) return col;
    vec3 body = toLinear(pic.rgb);
    vec3 lit = body * (ambientCol * 0.9 + lightCol * 0.55) + body * CREATURE_GLOW[kind] * mix(1.6, 0.7, dayF);
    // Far away: it takes on some of the sky's colour, and comes and goes out of the haze.
    lit = mix(lit, col, 0.14 + (1.0 - scale) * 0.25);
    float there = smoothstep(0.0, 0.10, u) * smoothstep(1.0, 0.90, u) * (1.0 - rainF * 0.8);
    return mix(col, lit, pic.a * there);
}

vec3 skyCreature(vec3 col, vec3 d) {
    // A hundred seconds to each: the running clock starts again every hour, which is a whole number of them.
    int slot = int(frameTimeCounter / 100.0) + worldDay * 36;
    float seed = float(slot % 4096);
    if (hash12(vec2(seed, 71.0)) > CREATURE_RATE) return col;
    float u = fract(frameTimeCounter / 100.0);
    int kind = int(hash12(vec2(seed, 19.0)) * float(CREATURE_KINDS));
    // Now and then a smaller one follows behind, out of step.
    float company = hash12(vec2(seed, 41.0));
    if (company < 0.45) col = oneCreature(col, d, kind, slot, u, 0.55, -1.7, 0.07, 0.37);
    if (company < 0.15) col = oneCreature(col, d, kind, slot, u, 0.42, -2.7, -0.06, 0.71);
    return oneCreature(col, d, kind, slot, u, 1.0, 0.0, 0.0, 0.0);
}
