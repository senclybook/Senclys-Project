// 清澈航天工业水体：丝滑多向噪声微浪法线（零棋盘点状摩尔纹）+ Schlick Fresnel 天空/体积云反射

float waterWaveHeight(vec2 p, float t) {
    vec2 p1 = p * 0.85 + vec2(t * 0.55, t * 0.28);
    vec2 p2 = vec2(p.x * 0.72 - p.y * 0.69, p.x * 0.69 + p.y * 0.72) * 1.45 + vec2(-t * 0.42, t * 0.62);
    vec2 p3 = p * 2.85 + vec2(t * 0.85, -t * 0.72);
    float h = valueNoise2D(p1) * 0.52
            + valueNoise2D(p2) * 0.32
            + valueNoise2D(p3) * 0.16;
    return h;
}

vec3 computeWaterNormal(vec3 worldPos, vec3 geomNormal, float time) {
    vec2 p = worldPos.xz * 0.65;
    float eps = 0.12;
    float h0 = waterWaveHeight(p, time);
    float hx = waterWaveHeight(p + vec2(eps, 0.0), time);
    float hz = waterWaveHeight(p + vec2(0.0, eps), time);
    vec3 waveN = normalize(vec3((h0 - hx) * 0.42, 1.0, (h0 - hz) * 0.42));
    float upMask = smoothstep(0.3, 0.85, geomNormal.y);
    return normalize(mix(geomNormal, waveN, upMask));
}

float schlickFresnel(float cosTheta, float F0) {
    return F0 + (1.0 - F0) * pow(saturate(1.0 - cosTheta), 5.0);
}
