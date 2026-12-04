// The creatures that cross the sky now and then: pictures only, far away, touching nothing.
// They are timed by the world's clock, so everyone on a server sees the same one in the same place.
// Their pictures are in textures/creatures.png (see tools/make_creatures.py), in this order:
// 0 serpent dragon, 1 winged dragon, 2 phoenix, 3 sky whale, 4 pegasus, 5 griffin.
uniform sampler2D colortex4;

const int CREATURE_KINDS = 6;
const float CREATURE_SIZE[6] = float[6](0.52, 0.42, 0.34, 0.62, 0.28, 0.30);    // half its length, as an angle
const float CREATURE_WINGS[6] = float[6](9.0, 0.46, 0.44, 9.0, 0.50, 0.50);      // where the wings begin, up from the cell's foot (9: none)
const float CREATURE_WAVE[6] = float[6](0.085, 0.012, 0.015, 0.035, 0.0, 0.0);   // how much the body ripples
const float CREATURE_BEAT[6] = float[6](1.6, 3.2, 5.0, 1.0, 6.5, 5.5);           // how fast it beats or ripples
const float CREATURE_GLOW[6] = float[6](0.10, 0.0, 1.6, 0.12, 0.10, 0.0);        // its own light

vec4 creaturePicture(int kind, vec2 q) {
    // q: x from -1 (its nose) to 1 (its tail), y from -0.5 (the cell's foot) to 0.5.
    float t = frameTimeCounter * CREATURE_BEAT[kind];
    float y = q.y + 0.5;
    y -= sin(q.x * 4.5 - t * 1.4) * CREATURE_WAVE[kind] * smoothstep(-1.1, 0.4, q.x);
    float wings = CREATURE_WINGS[kind];
    if (y > wings) {
        // The wing beat: the picture above the body is squeezed and let go.
        float beat = 0.5 + 0.5 * sin(t);
        y = wings + (y - wings) / mix(0.30, 1.0, beat * beat);
    }
    if (abs(q.x) > 1.0 || y < 0.0 || y > 1.0) return vec4(0.0);
    vec2 cell = vec2(float(kind % 2), float(kind / 2));
    vec2 at = (cell + vec2(q.x * 0.5 + 0.5, 1.0 - y)) * vec2(0.5, 1.0 / 3.0);
    return texture(colortex4, at);
}

vec3 skyCreature(vec3 col, vec3 d) {
    int slot = worldDay * 12 + worldTime / 2000;
    float who = hash12(vec2(float(slot % 4096), 71.0));
    if (who > CREATURE_RATE) return col;
    float u = float(worldTime % 2000) / 2000.0;
    int kind = int(hash12(vec2(float(slot % 4096), 19.0)) * float(CREATURE_KINDS));
    float turn = hash12(vec2(float(slot % 4096), 5.0)) < 0.5 ? 1.0 : -1.0;
    float around = hash12(vec2(float(slot % 4096), 3.0)) * 6.2831853 + turn * (u - 0.5) * 1.5;
    float height = 0.42 + hash12(vec2(float(slot % 4096), 11.0)) * 0.30 + sin(u * 3.14159) * 0.06;
    vec3 centre = vec3(cos(height) * cos(around), sin(height), cos(height) * sin(around));
    float size = CREATURE_SIZE[kind] * CREATURE_SCALE;
    if (dot(d, centre) < cos(size * 1.5)) return col;
    vec3 ahead = vec3(-sin(around), 0.0, cos(around)) * turn;
    vec3 up = normalize(cross(ahead, centre));
    if (up.y < 0.0) up = -up;
    // Measured as angles from its middle, so a huge one is not squashed at its ends.
    vec2 flat2 = vec2(-dot(d, ahead), dot(d, up));
    float away = acos(clamp(dot(d, centre), -1.0, 1.0));
    vec2 q = flat2 / max(length(flat2), 1e-5) * away / size;
    vec4 pic = creaturePicture(kind, q);
    if (pic.a <= 0.01) return col;
    vec3 body = toLinear(pic.rgb);
    vec3 lit = body * (ambientCol * 0.9 + lightCol * 0.55) + body * CREATURE_GLOW[kind] * mix(1.6, 0.7, dayF);
    // Far away: it takes on some of the sky's colour, and comes and goes out of the haze.
    lit = mix(lit, col, 0.14);
    float there = smoothstep(0.0, 0.10, u) * smoothstep(1.0, 0.90, u) * (1.0 - rainF * 0.8);
    return mix(col, lit, pic.a * there);
}
