// How far the wind moves a plant. where: its place in the world; top: 1 for the part that sways.
vec3 windSway(vec3 where, float amount) {
    float t = frameTimeCounter * WIND_SPEED;
    float gust = sin(where.x * 0.11 + where.z * 0.07 + t * 0.7) * 0.5 + 0.5;
    float a = sin(where.x * 0.9 + where.z * 0.6 + t * 1.9) + sin(where.x * 0.35 - where.z * 0.5 + t * 1.2) * 1.3;
    float b = sin(where.z * 0.8 + where.y * 0.4 + t * 1.6) + sin(where.x * 0.5 + where.z * 0.3 - t * 1.1);
    float c = sin(where.x * 1.7 + where.z * 2.1 + t * 2.6);
    return vec3(a * 0.034, c * 0.008, b * 0.030) * amount * (0.45 + gust * 0.8 + rainStrength * 0.8);
}

// What a block's number from block.properties means for the wind: 0 still, else how much it moves.
float swayOf(float id, bool topVertex) {
    if (id == 10001.0) return topVertex ? 1.0 : 0.0;   // grass, flowers, crops: only their tops
    if (id == 10003.0) return topVertex ? 0.6 : 0.0;   // tall plants, lower half
    if (id == 10004.0) return topVertex ? 1.2 : 0.6;   // tall plants, upper half
    if (id == 10005.0) return 0.42;                    // leaves
    if (id == 10006.0) return 0.55;                    // vines and hanging things
    return 0.0;
}
