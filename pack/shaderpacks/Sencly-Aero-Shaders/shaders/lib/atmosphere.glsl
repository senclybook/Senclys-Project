// 物理瑞利 + 米氏大气散射、航天太阳盘面、星野背景与白橙工业全时段光色体系

struct SkyPalette {
    vec3 sunDir;        // 世界空间太阳方向（归一化）
    vec3 moonDir;       // 世界空间月亮方向（归一化）
    vec3 lightDir;      // 当前主阴影光源方向（白天太阳 / 夜间月亮）
    float sunElev;      // sunDir.y (-1..1)
    float dayFactor;    // 白天权重 (0..1)
    float sunsetFactor; // 日出日落权重 (0..1)
    float nightFactor;  // 夜晚权重 (0..1)
    vec3 sunColor;      // 直射光颜色（线性 HDR）
    vec3 skyZenith;     // 天顶颜色（线性）
    vec3 skyHorizon;    // 地平线颜色（线性）
    vec3 ambientSky;    // 天光漫反射环境光（线性）
    vec3 ambientGround; // 地面反弹环境光（线性）
    vec3 fogCol;        // 远景大气透视雾色（线性）
};

SkyPalette computeSkyPalette(vec3 worldSunDir, vec3 worldMoonDir, float rain) {
    SkyPalette p;
    p.sunDir = normalize(worldSunDir);
    p.moonDir = normalize(worldMoonDir);
    p.sunElev = p.sunDir.y;

    p.dayFactor = smoothstep(-0.08, 0.22, p.sunElev);
    p.nightFactor = 1.0 - p.dayFactor;
    p.sunsetFactor = exp(-pow((p.sunElev - 0.015) / 0.145, 2.0)) * (1.0 - rain * 0.72);
    p.lightDir = (p.sunElev > -0.04) ? p.sunDir : p.moonDir;

    // 1. 洁净航天蓝天（白日通透蔚蓝、黄昏琥珀金霞+靛蓝天顶、夜间深邃藏青太空底以衬托星云与气态巨星）
    vec3 dayZenith    = vec3(0.055, 0.205, 0.620);
    vec3 dayHorizon   = vec3(0.460, 0.690, 0.940);

    vec3 duskZenith   = vec3(0.032, 0.068, 0.220);
    vec3 duskHorizon  = vec3(0.880, 0.360, 0.175);

    vec3 nightZenith  = vec3(0.003, 0.006, 0.017);
    vec3 nightHorizon = vec3(0.008, 0.015, 0.036);

    p.skyZenith  = mix(nightZenith,  dayZenith,  p.dayFactor);
    p.skyHorizon = mix(nightHorizon, dayHorizon, p.dayFactor);
    p.skyZenith  = mix(p.skyZenith,  duskZenith,  p.sunsetFactor * 0.85);
    p.skyHorizon = mix(p.skyHorizon, duskHorizon, p.sunsetFactor * 0.88);

    // 雨天大气自动转为冷静的阴云蓝灰
    vec3 stormZenith  = mix(vec3(0.012, 0.016, 0.028), vec3(0.14, 0.18, 0.24), p.dayFactor);
    vec3 stormHorizon = mix(vec3(0.020, 0.026, 0.040), vec3(0.28, 0.33, 0.40), p.dayFactor);
    p.skyZenith  = mix(p.skyZenith,  stormZenith,  rain * 0.82);
    p.skyHorizon = mix(p.skyHorizon, stormHorizon, rain * 0.80);

    // 2. 直射光颜色：白日保持高洁净度中性微暖白，绝不把暖瓷白工业外壳染黄！
    vec3 noonSun  = vec3(1.00, 0.985, 0.955) * 2.55;
    vec3 duskSun  = vec3(1.00, 0.560, 0.280) * 2.15;
    vec3 moonLit  = vec3(0.28, 0.40, 0.64)   * 0.52;

    vec3 solarCol = mix(duskSun, noonSun, smoothstep(0.02, 0.30, p.sunElev));
    float sunVis  = smoothstep(-0.06, 0.06, p.sunElev);
    p.sunColor    = mix(moonLit, solarCol, sunVis);
    p.sunColor   *= mix(1.0, 0.24, rain);

    // 3. 半球环境光（保证阴影区通透有蓝调层次，不发黑死寂）
    vec3 dayAmbSky   = vec3(0.28, 0.44, 0.72) * 0.82;
    vec3 duskAmbSky  = vec3(0.38, 0.26, 0.38) * 0.65;
    vec3 nightAmbSky = vec3(0.042, 0.068, 0.130) * 0.95;

    p.ambientSky = mix(nightAmbSky, dayAmbSky, p.dayFactor);
    p.ambientSky = mix(p.ambientSky, duskAmbSky, p.sunsetFactor * 0.75);
    p.ambientSky = mix(p.ambientSky, vec3(0.16, 0.19, 0.24) * mix(0.25, 1.0, p.dayFactor), rain * 0.70);

    p.ambientGround = mix(vec3(0.018, 0.022, 0.036), vec3(0.18, 0.20, 0.23), p.dayFactor);
    p.ambientGround = mix(p.ambientGround, vec3(0.22, 0.13, 0.10), p.sunsetFactor * 0.55);

    p.fogCol = mix(p.skyHorizon, p.skyZenith, 0.14);
    return p;
}

// 精巧的夜间背景星点（克制亮度，把主场留给 SkyEvolutionRenderer 的环状气态巨星与深空星云）
vec3 evalBackgroundStars(vec3 dir, float night, float rain) {
    if (night < 0.08 || dir.y < 0.01) return vec3(0.0);
    vec3 p = normalize(dir) * 260.0;
    vec3 cell = floor(p);
    vec3 f = fract(p) - 0.5;

    vec3 h = fract(sin(vec3(
        dot(cell, vec3(127.1, 311.7, 74.7)),
        dot(cell, vec3(269.5, 183.3, 246.1)),
        dot(cell, vec3(113.5, 271.9, 124.6))
    )) * 43758.5453);

    float starMask = step(0.976, h.x);
    vec3 offset = (h - 0.5) * 0.62;
    float d = length(f - offset);
    float core = exp(-d * d * 85.0) * starMask;
    float horizonFade = smoothstep(0.02, 0.26, dir.y);
    vec3 tint = mix(vec3(0.76, 0.88, 1.0), vec3(1.0, 0.92, 0.80), h.y);
    return tint * core * (0.45 + 0.55 * h.z) * smoothstep(0.15, 0.85, night) * horizonFade * (1.0 - rain * 0.90) * 0.85;
}

// 评估纯物理大气天空（不含云，用于天空背景与水面/金属反射）
vec3 evalAtmosphereSky(vec3 dir, SkyPalette p, float rain, bool includeSunDisc) {
    float up = max(dir.y, 0.0);
    // 瑞利散射仰角梯度：地平线明亮通透，天顶深邃蓝宝石
    float horizonCurve = pow(1.0 - up, 3.2);
    float midCurve     = pow(1.0 - up, 1.35);
    vec3 sky = mix(p.skyZenith, p.skyHorizon, mix(midCurve * 0.55, horizonCurve, 0.68));

    // 地平线以下平缓过渡到雾色，避免水面反射或低仰角出现断层
    if (dir.y < 0.0) {
        sky = mix(p.skyHorizon, p.ambientGround * 0.85, smoothstep(0.0, -0.35, dir.y));
    }

    // 米氏太阳前向散射光晕（日出日落时形成壮丽金霞带，晴天正午形成干净明亮的日光晕）
    float sunCos = dot(dir, p.sunDir);
    float sunFwd = max(sunCos, 0.0);
    float mieBroad = pow(sunFwd, 5.0)  * (0.22 + p.sunsetFactor * 0.85);
    float mieTight = pow(sunFwd, 42.0) * (0.48 + p.sunsetFactor * 1.15);
    vec3 mieCol = mix(vec3(1.0, 0.94, 0.86), vec3(1.0, 0.52, 0.22), p.sunsetFactor * 0.88 + (1.0 - p.dayFactor) * 0.35);
    float sunAbove = smoothstep(-0.14, 0.06, p.sunElev) * (1.0 - rain * 0.85);
    sky += mieCol * (mieBroad + mieTight) * sunAbove;

    // 清晰高动态范围太阳盘面 + 克制日冕（能自然触发轻柔 HDR 泛光）
    if (includeSunDisc && sunAbove > 0.01) {
        float disc = smoothstep(0.99925, 0.99968, sunCos);
        float corona = pow(sunFwd, 360.0) * 1.65;
        vec3 discCol = mix(vec3(1.0, 0.68, 0.34), vec3(1.0, 0.97, 0.90), smoothstep(0.0, 0.25, p.sunElev));
        sky += discCol * (disc * 9.5 + corona) * sunAbove;
    }

    // 柔和月晕（极克制，保留我们自定义的环状气态巨星作为夜空视觉主角）
    float moonCos = max(dot(dir, p.moonDir), 0.0);
    float moonVis = smoothstep(0.02, -0.14, p.sunElev) * (1.0 - rain * 0.85);
    if (moonVis > 0.01) {
        sky += vec3(0.28, 0.42, 0.70) * pow(moonCos, 28.0) * 0.22 * moonVis;
        if (includeSunDisc) {
            float mDisc = smoothstep(0.99945, 0.99972, moonCos);
            sky += vec3(0.84, 0.92, 1.0) * mDisc * 2.2 * moonVis;
        }
    }

    return max(sky, vec3(0.0));
}

// =========================================================================
// 外星生态感知大气分析器 (WORLD_EXOPLANET / world11)
// 基于 PlanetSky 传入的 fogColor 色相与亮度自动识别：
// - 冰川/冻原 (coolWeight)：清冽冰蓝青色大气、地表冰霜菲涅尔光泽与凛冽冰雾透视
// - 玄武岩/红岩台地/裂谷 (warmWeight)：暖红/琥珀火山尘霾与逆光暖边散射
// - 盐沼/高反照浅色星球 (paleWeight)：锐利高反差外星恒星高光与层次景深
// =========================================================================
struct ExoBiomeProfile {
    float coolWeight;
    float warmWeight;
    float paleWeight;
    float atmStrength;
    vec3 fogLin;
    vec3 accentTint;
};

ExoBiomeProfile analyzeExoAtmosphere(vec3 fogSRGB) {
    ExoBiomeProfile e;
    e.fogLin = toLinear(max(fogSRGB, vec3(0.0)));
    float fogLum = luma(fogSRGB);
    float maxC = max(fogSRGB.r, max(fogSRGB.g, fogSRGB.b));
    float minC = min(fogSRGB.r, min(fogSRGB.g, fogSRGB.b));
    float sat = (maxC > 0.01) ? (maxC - minC) / maxC : 0.0;

    vec3 hue = fogSRGB / max(maxC, 0.02);

    // 高蓝/青色调：冰川 (GLACIER) 与冻原 (TUNDRA)
    float blueCyan = (hue.b * 0.65 + hue.g * 0.35) - hue.r;
    e.coolWeight = smoothstep(0.08, 0.36, blueCyan);

    // 暖红/琥珀/火山尘色调：红岩台地 (MESA)、裂谷 (RIFT)、玄武岩 (BASALT)
    float warmScore = max(hue.r - hue.b, (hue.r - hue.g) * 0.90);
    e.warmWeight = smoothstep(0.05, 0.32, warmScore);

    // 高反照浅色/盐沼大气：高亮度或浅青象牙色低饱和雾色
    e.paleWeight = saturate(
        smoothstep(0.42, 0.72, fogLum) * (1.0 - sat * 0.55)
        + smoothstep(0.50, 0.78, fogLum) * 0.42
    );

    // 大气可见光学厚度（极暗真空夜空趋近 0，日间大气世界趋近 1）
    e.atmStrength = smoothstep(0.04, 0.36, fogLum);

    vec3 coolTint = vec3(0.46, 0.80, 1.00);
    vec3 warmTint = vec3(1.00, 0.52, 0.26);
    vec3 paleTint = vec3(0.92, 0.96, 1.00);
    vec3 baseTint = normalize(e.fogLin + vec3(0.06));
    e.accentTint = mix(baseTint, coolTint, e.coolWeight * 0.55);
    e.accentTint = mix(e.accentTint, warmTint, e.warmWeight * 0.60);
    e.accentTint = mix(e.accentTint, paleTint, e.paleWeight * 0.42);
    return e;
}
