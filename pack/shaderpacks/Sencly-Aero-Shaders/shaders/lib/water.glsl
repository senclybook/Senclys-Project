// 清澈航天工业水体 2.0：
// - 丝滑多向噪声微浪法线（零棋盘点状摩尔纹）
// - 雨滴多胞同心涟漪波纹（双层旋转非公度网格，零平铺边界伪影）
// - 浅水动态双层焦散网（按真实水深、天光与昼夜自适应调制）
// - Schlick Fresnel 辅助

float waterWaveHeight(vec2 p, float t) {
    vec2 p1 = p * 0.85 + vec2(t * 0.55, t * 0.28);
    vec2 p2 = vec2(p.x * 0.72 - p.y * 0.69, p.x * 0.69 + p.y * 0.72) * 1.45 + vec2(-t * 0.42, t * 0.62);
    vec2 p3 = p * 2.85 + vec2(t * 0.85, -t * 0.72);
    float h = valueNoise2D(p1) * 0.52
            + valueNoise2D(p2) * 0.32
            + valueNoise2D(p3) * 0.16;
    return h;
}

// 单层 3x3 邻域同心雨滴涟漪法线梯度（最大波纹半径安全落于 3x3 单元内，零截断接缝）
vec2 evalRainRippleLayer(vec2 pos, float time, float scale, float speed) {
    vec2 p = pos * scale;
    vec2 cell = floor(p);
    vec2 f = fract(p);
    vec2 grad = vec2(0.0);

    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 neighbor = vec2(float(x), float(y));
            vec2 id = cell + neighbor;
            float h1 = hash12(id * 1.13 + vec2(17.3, 41.9));
            float h2 = hash12(id * 2.41 + vec2(83.7, 13.1));
            float h3 = hash12(id * 3.17 + vec2(5.9, 97.3));

            vec2 dropPos = neighbor + vec2(h1, h2) * 0.76 + 0.12;
            vec2 diff = f - dropPos;
            float dist = length(diff);

            float phase = time * speed + h3;
            float life = fract(phase);
            float maxR = 0.40 + h1 * 0.36;
            float ringR = life * maxR;
            float delta = dist - ringR;

            float envelope = exp(-delta * delta * 88.0) * (1.0 - life) * smoothstep(0.0, 0.08, life);
            float waveSlope = -sin(delta * 34.0) * envelope;
            float cycleId = floor(phase);
            float active = smoothstep(0.28, 0.56, hash12(id + vec2(cycleId * 19.37, cycleId * 7.13)));
            vec2 dir = diff / max(dist, 0.001);
            grad += dir * waveSlope * active;
        }
    }
    return grad;
}

// 双层旋转雨滴涟漪梯度（供水面与雨天水洼共用）
vec2 computeRainRippleGrad(vec2 worldXZ, float time, float rain) {
    if (rain <= 0.02) return vec2(0.0);
    vec2 g1 = evalRainRippleLayer(worldXZ, time, 0.72, 1.05);
    vec2 rotXZ = vec2(worldXZ.x * 0.80 - worldXZ.y * 0.60, worldXZ.x * 0.60 + worldXZ.y * 0.80);
    vec2 g2 = evalRainRippleLayer(rotXZ + vec2(13.7, 29.4), time + 0.37, 1.18, 1.35);
    return (g1 * 0.64 + g2 * 0.44) * saturate(rain);
}

vec3 computeWaterNormal(vec3 wPos, vec3 geomNormal, float time, float rainAmount, float camDist) {
    vec2 p = wPos.xz * 0.65;
    float eps = 0.12;
    float h0 = waterWaveHeight(p, time);
    float hx = waterWaveHeight(p + vec2(eps, 0.0), time);
    float hz = waterWaveHeight(p + vec2(0.0, eps), time);

    vec2 slope = vec2(h0 - hx, h0 - hz) * 0.42;

    if (rainAmount > 0.02 && camDist < 54.0) {
        float distFade = smoothstep(54.0, 12.0, camDist);
        slope += computeRainRippleGrad(wPos.xz, time, rainAmount) * (0.28 * distFade);
    }

    vec3 waveN = normalize(vec3(slope.x, 1.0, slope.y));
    float upMask = smoothstep(0.3, 0.85, geomNormal.y);
    return normalize(mix(geomNormal, waveN, upMask));
}

// 浅水动态双层焦散网（投影在真实水下 3D 世界坐标上，柔和提亮浅滩、冷却水渠瓷砖与河床）
float causticLayer(vec2 p, float t) {
    vec2 warp = vec2(
        valueNoise2D(p * 0.62 + vec2(t * 0.36, -t * 0.22)),
        valueNoise2D(p * 0.62 + vec2(-t * 0.27, t * 0.39) + vec2(17.3, 9.1))
    ) - 0.5;
    vec2 q = p + warp * 0.82;
    float r1 = 1.0 - abs(valueNoise2D(q + vec2(t * 0.40, t * 0.18)) * 2.0 - 1.0);
    vec2 qRot = vec2(q.x * 0.78 - q.y * 0.62, q.x * 0.62 + q.y * 0.78) * 1.26;
    float r2 = 1.0 - abs(valueNoise2D(qRot + vec2(-t * 0.30, t * 0.44) + vec2(5.7, 13.4)) * 2.0 - 1.0);
    return pow(saturate(r1 * r2), 2.35);
}

float evalWaterCaustics(vec3 seabedPos, vec3 lightDir, float time, float waterThickness, float skyLight, float dayFactor, float rain) {
    #ifndef WATER_CAUSTICS
    return 0.0;
    #endif
    if (waterThickness <= 0.05 || waterThickness > 18.0 || skyLight <= 0.12) return 0.0;

    float sunVis = smoothstep(0.04, 0.32, dayFactor) * (1.0 - rain * 0.78);
    if (sunVis <= 0.01) return 0.0;

    // 沿入射光方向偏移焦散投影，呈现真实的浅水折射汇聚光网
    vec2 proj = seabedPos.xz - seabedPos.y * (lightDir.xz / max(lightDir.y, 0.38));
    float c1 = causticLayer(proj * 0.72, time * 0.92);
    vec2 proj2 = vec2(proj.x * 0.86 + proj.y * 0.51, -proj.x * 0.51 + proj.y * 0.86) * 1.14 + vec2(11.2, 4.7);
    float c2 = causticLayer(proj2, time * 1.18 + 3.1);
    float pattern = saturate(c1 * 0.65 + c2 * 0.50);

    // 极浅岸边柔和起淡，1~5 格浅滩最清晰，深水自然指数衰减不发白
    float depthFade = smoothstep(0.06, 0.72, waterThickness) * exp(-waterThickness * 0.17);
    return pattern * depthFade * pow(skyLight, 1.45) * sunVis;
}

float schlickFresnel(float cosTheta, float F0) {
    return F0 + (1.0 - F0) * pow(saturate(1.0 - cosTheta), 5.0);
}
