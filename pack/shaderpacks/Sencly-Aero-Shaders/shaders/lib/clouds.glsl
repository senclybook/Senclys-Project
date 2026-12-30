// 天书工程 · 影院级真 3D 光线步进体积云系统 (Round 4 终极打磨版)
// 核心特性：
// 1. 全穹顶立体积云群分布（天顶、中空与远景地平线均有层次分明的独立花椰菜积云岛 + 蔚蓝晴空通道）
// 2. 前密后疏渐进式步进采样 + 柔滑密度边缘过渡，彻底根除低仰角垂直步进纹与噪点毛边
// 3. 近场高频 3D 细胞细节自阴影 + 3 阶多重散射 Beer-Powder，塑造雪白蓬松云顶与清澈冷蓝云底立体体积感
// 4. 细腻羽状平流层冰晶卷云 + 晴朗深夜完全澄澈无遮挡（100% 突出环状气态巨星与深空星云）

float remap(float val, float oldMin, float oldMax, float newMin, float newMax) {
    return newMin + (val - oldMin) / max(oldMax - oldMin, 1e-5) * (newMax - newMin);
}

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float hash13(vec3 p3) {
    p3 = fract(p3 * 0.1031);
    p3 += dot(p3, p3.zyx + 31.32);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 hash33(vec3 p3) {
    p3 = fract(p3 * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yxz + 33.33);
    return fract((p3.xxy + p3.yxx) * p3.zyx);
}

float valueNoise2D(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float a = hash12(i + vec2(0.0, 0.0));
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float valueNoise3D(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float n000 = hash13(i + vec3(0.0, 0.0, 0.0));
    float n100 = hash13(i + vec3(1.0, 0.0, 0.0));
    float n010 = hash13(i + vec3(0.0, 1.0, 0.0));
    float n110 = hash13(i + vec3(1.0, 1.0, 0.0));
    float n001 = hash13(i + vec3(0.0, 0.0, 1.0));
    float n101 = hash13(i + vec3(1.0, 0.0, 1.0));
    float n011 = hash13(i + vec3(0.0, 1.0, 1.0));
    float n111 = hash13(i + vec3(1.0, 1.0, 1.0));
    float nx00 = mix(n000, n100, u.x);
    float nx10 = mix(n010, n110, u.x);
    float nx01 = mix(n001, n101, u.x);
    float nx11 = mix(n011, n111, u.x);
    return mix(mix(nx00, nx10, u.y), mix(nx01, nx11, u.y), u.z);
}

// 3D 细胞 Worley：塑造浑圆层叠的花椰菜状积云穹顶
float fastWorley3D(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    float minD2 = 2.0;
    for (int z = 0; z <= 1; z++) {
        for (int y = 0; y <= 1; y++) {
            for (int x = 0; x <= 1; x++) {
                vec3 g = vec3(float(x), float(y), float(z));
                vec3 o = hash33(i + g) * 0.72 + 0.14;
                vec3 d = g + o - f - 0.5;
                minD2 = min(minD2, dot(d, d));
            }
        }
    }
    return saturate(1.0 - sqrt(minD2) * 1.15);
}

// 3D 高频云泡细节 FBM（雕刻蓬松边缘与立体云顶凹凸）
float billowDetail3D(vec3 p) {
    float n1 = 1.0 - abs(valueNoise3D(p) * 2.0 - 1.0);
    float n2 = 1.0 - abs(valueNoise3D(p * 2.15 + vec3(7.3, 3.1, 11.9)) * 2.0 - 1.0);
    return n1 * n1 * 0.62 + n2 * n2 * 0.38;
}

// 2D 对流天气宏覆盖场：单团积云群尺度 ~420m，同时驱动 3D 体积云与地面动态云影保持 100% 同步
vec2 cloudWeatherAt(vec2 xz, float time, float rain) {
    vec2 wind = vec2(time * 4.5, time * 1.8);
    vec2 q = (xz + wind) * 0.00215;

    float f1 = valueNoise2D(q);
    float f2 = valueNoise2D(q * 2.08 + vec2(11.4, 7.1));
    float f3 = valueNoise2D(q * 4.25 + vec2(2.3, 19.8));
    float raw = f1 * 0.55 + f2 * 0.30 + f3 * 0.15;

    float targetCov = mix(CLOUD_COVERAGE, 0.88, rain);
    float lo = 1.0 - targetCov - 0.06;
    float hi = lo + 0.36;
    float cov = smoothstep(lo, hi, raw);

    // 塔状浓积云高度起伏因子
    float cloudType = smoothstep(0.22, 0.78, valueNoise2D(q * 0.85 + vec2(17.1, 23.7)));
    return vec2(cov, cloudType);
}

vec2 sampleWeather(vec2 xz, float time, float rain) {
    return cloudWeatherAt(xz, time, rain);
}

// 轻量动态地面云影：沿主光照方向将世界坐标投影至云层基准高度 (CLOUD_ALTITUDE + 16.0)，
// 复用与头顶 3D 体积云完全一致的 cloudWeatherAt 飘移与覆盖场，在白橙广场与巨构表面投下流动云影
float evalCloudShadow(vec3 wPos, vec3 lightDir, float time, float rain) {
    #ifndef CLOUD_SHADOWS
    return 0.0;
    #endif
    float cloudPlaneY = CLOUD_ALTITUDE + 16.0;
    if (wPos.y >= cloudPlaneY + 32.0 || lightDir.y <= 0.04) return 0.0;

    float altFade = smoothstep(cloudPlaneY + 32.0, cloudPlaneY - 12.0, wPos.y);
    float deltaY = max(cloudPlaneY - wPos.y, 0.0);
    vec2 projXZ = wPos.xz + lightDir.xz * (deltaY / max(lightDir.y, 0.18));

    vec2 weather = cloudWeatherAt(projXZ, time, rain);
    float shadowMask = smoothstep(0.16, 0.82, weather.x) * mix(0.72, 1.0, weather.y);
    // 雨天太阳直射已被整体压暗，适度柔化云影反差避免过黑
    return saturate(shadowMask * altFade * (1.0 - rain * 0.65));
}

// 多尺度 3D Perlin-Worley 花椰菜积云密度场
float sampleCloudDensity(vec3 pos, float h, float time, float rain, float visScale, bool detailPass) {
    vec2 weather = sampleWeather(pos.xz, time, rain);
    float cov = weather.x;
    if (cov <= 0.015) return 0.0;

    // 积云垂直剖面：底部平实凝结面，中上部圆润膨出高耸花椰菜云塔
    float maxTop = mix(0.56, 1.00, weather.y);
    float botFlat = smoothstep(0.0, 0.14, h);
    float topDome = smoothstep(maxTop, maxTop * 0.26, h);
    float heightGrad = botFlat * topDome;
    if (heightGrad <= 0.006) return 0.0;

    vec3 wind3 = vec3(time * 4.8, time * 0.25, time * 1.9);
    vec3 p = (pos + wind3) * 0.0042;

    float perlin  = valueNoise3D(p) * 0.60 + valueNoise3D(p * 2.15 + 13.7) * 0.40;
    float wCoarse = fastWorley3D(p * 1.40 + vec3(0.0, -h * 0.30, 0.0));
    float wMid    = fastWorley3D(p * 2.95 + vec3(5.2, -h * 0.50, 2.7));
    float worleyFbm = wCoarse * 0.65 + wMid * 0.35;

    // Worley 花椰菜穹顶塑形
    float baseShape = saturate(remap(perlin, -(1.0 - worleyFbm) * 0.52, 1.0, 0.0, 1.0));
    float shaped = saturate(remap(baseShape * heightGrad, 1.0 - cov * 0.90, 1.0, 0.0, 1.0));
    if (shaped <= 0.004) return 0.0;

    if (detailPass) {
        vec3 dp = (pos + wind3 * 1.25) * 0.0108;
        float fineBillow = billowDetail3D(dp);
        float edgeMask = 1.0 - smoothstep(0.18, 0.85, shaped);
        float erodeAmt = mix(0.22, 0.40, h) * (0.45 + 0.55 * edgeMask);
        shaped = saturate(remap(shaped, (1.0 - fineBillow) * erodeAmt, 1.0, 0.0, 1.0));
    }

    // 柔滑的边缘密度斜坡（杜绝抖动采样产生锯齿条纹，同时保持饱满蓬松的实体云感）
    float smoothEdge = smoothstep(0.0, 0.24, shaped) * shaped;
    return smoothEdge * mix(0.088, 0.140, rain) * visScale;
}

float hgPhase(float cosTheta, float g) {
    float g2 = g * g;
    return (1.0 - g2) / (4.0 * PI * pow(max(1.0 + g2 - 2.0 * g * cosTheta, 0.001), 1.5));
}

float cloudPhase(float cosTheta) {
    return mix(hgPhase(cosTheta, 0.72), hgPhase(cosTheta, -0.24), 0.30);
}

vec2 intersectSphere(vec3 ro, vec3 rd, float radius) {
    float b = dot(ro, rd);
    float c = dot(ro, ro) - radius * radius;
    float disc = b * b - c;
    if (disc < 0.0) return vec2(-1.0);
    float s = sqrt(disc);
    return vec2(-b - s, -b + s);
}

// 细腻羽状高空冰晶卷云（白日与黄昏显现轻盈急流丝缕，晴朗夜晚彻底隐去）
vec4 evalStratosphereCirrus(vec3 camPos, vec3 rd, SkyPalette p, float time, float rain) {
    #ifndef CIRRUS_ENABLED
    return vec4(0.0);
    #endif
    if (rd.y <= 0.06) return vec4(0.0);
    float dayDuskVis = smoothstep(0.02, 0.35, max(p.dayFactor, p.sunsetFactor * 0.95));
    if (dayDuskVis <= 0.01) return vec4(0.0);

    const float R_EARTH = 42000.0;
    float cirrusH = 1180.0;
    vec3 ro = vec3(0.0, R_EARTH + camPos.y, 0.0);
    vec2 hit = intersectSphere(ro, rd, R_EARTH + cirrusH);
    if (hit.y <= 0.0) return vec4(0.0);

    vec3 worldP = camPos + rd * hit.y;
    vec2 wind = vec2(-time * 3.2, time * 1.4);
    vec2 uv = (worldP.xz + wind) * 0.00055;

    vec2 jet = vec2(uv.x * 0.36 + uv.y * 0.14, -uv.x * 0.32 + uv.y * 1.70);
    jet.y += (valueNoise2D(uv * 2.2) - 0.5) * 0.16;

    float f = 0.0;
    f += valueNoise2D(jet * 2.0) * 0.45;
    f += valueNoise2D(jet * 4.5 + vec2(3.1, 7.7)) * 0.28;
    f += valueNoise2D(jet * 9.5 + vec2(11.4, 2.3)) * 0.17;
    f += valueNoise2D(jet * 19.0 + vec2(5.8, 15.2)) * 0.10;

    float patchMask = smoothstep(0.46, 0.78, valueNoise2D(uv * 0.72 + vec2(9.1, 4.3)));
    float feather = smoothstep(0.57, 0.87, f) * patchMask;

    float horizonFade = smoothstep(0.06, 0.26, rd.y);
    float alpha = saturate(feather * 0.24 * dayDuskVis * (1.0 - rain * 0.85) * horizonFade);
    if (alpha <= 0.002) return vec4(0.0);

    float sunCos = max(dot(rd, p.sunDir), 0.0);
    vec3 cDay  = vec3(0.98, 0.99, 1.00) * 1.50;
    vec3 cDusk = mix(vec3(0.92, 0.54, 0.58), vec3(1.00, 0.68, 0.34), pow(sunCos, 1.5)) * 1.72;
    vec3 col = mix(cDay, cDusk, p.sunsetFactor * 0.90);
    col += vec3(1.0, 0.90, 0.72) * pow(sunCos, 12.0) * (0.20 + p.sunsetFactor * 0.50);
    return vec4(col, alpha);
}

// 主 3D 体积云光线步进器：返回 vec4(预乘散射光 rgb, 透过率 transmittance)
vec4 renderVolumetricClouds(vec3 camPos, vec3 rd, SkyPalette p, float time, float rain, float dither, bool fastMode) {
    if (rd.y < -0.005) return vec4(0.0, 0.0, 0.0, 1.0);

    float dayDusk = smoothstep(0.01, 0.30, max(p.dayFactor, p.sunsetFactor * 0.95));
    float visScale = max(dayDusk, rain * 0.88);
    if (visScale <= 0.005) return vec4(0.0, 0.0, 0.0, 1.0);

    vec4 cirrus = fastMode ? vec4(0.0) : evalStratosphereCirrus(camPos, rd, p, time, rain);

    const float R_EARTH = 42000.0;
    float cloudBot = CLOUD_ALTITUDE;
    float cloudTop = cloudBot + 210.0;

    vec3 ro = vec3(0.0, R_EARTH + camPos.y, 0.0);
    vec2 hitBot = intersectSphere(ro, rd, R_EARTH + cloudBot);
    vec2 hitTop = intersectSphere(ro, rd, R_EARTH + cloudTop);

    float tStart = 0.0;
    float tEnd = 0.0;
    if (camPos.y < cloudBot) {
        if (hitBot.y <= 0.0 || rd.y < 0.015) {
            return vec4(cirrus.rgb * cirrus.a, 1.0 - cirrus.a);
        }
        tStart = hitBot.y;
        tEnd   = hitTop.y;
    } else if (camPos.y > cloudTop) {
        if (hitTop.x <= 0.0) return vec4(cirrus.rgb * cirrus.a, 1.0 - cirrus.a);
        tStart = max(0.0, hitTop.x);
        tEnd   = (hitBot.x > 0.0) ? hitBot.x : hitTop.y;
    } else {
        tStart = 0.0;
        tEnd   = (rd.y >= 0.0) ? hitTop.y : hitBot.y;
    }

    tEnd = min(tEnd, tStart + 1450.0);
    float marchDist = tEnd - tStart;
    if (marchDist <= 1.0) return vec4(cirrus.rgb * cirrus.a, 1.0 - cirrus.a);

    int steps = fastMode ? 12 : CLOUD_STEPS;
    int lightSteps = fastMode ? 2 : CLOUD_LIGHT_STEPS;
    float avgStep = marchDist / float(steps);

    vec3 lDir = p.lightDir;
    float cosTheta = dot(rd, lDir);
    float phase = cloudPhase(cosTheta);
    float silverPeak = pow(saturate(cosTheta), 10.0) * (0.60 + p.sunsetFactor * 0.95);

    // 高反差立体光色：雪白受光云冠 + 澄澈冷蔚蓝云底阴影 + 熔金珊瑚夕阳底光
    vec3 directCol = p.sunColor * mix(1.36, 1.85, p.sunsetFactor);
    vec3 ambTop = mix(vec3(0.04, 0.06, 0.12), vec3(0.78, 0.90, 1.00), p.dayFactor);
    vec3 ambBot = mix(vec3(0.02, 0.03, 0.06), vec3(0.24, 0.40, 0.70), p.dayFactor);

    ambTop = mix(ambTop, vec3(1.00, 0.62, 0.36), p.sunsetFactor * 0.90);
    ambBot = mix(ambBot, vec3(0.42, 0.24, 0.40), p.sunsetFactor * 0.88);

    vec3 stormAmb = vec3(0.22, 0.26, 0.33) * mix(0.20, 1.0, p.dayFactor);
    ambTop = mix(ambTop, stormAmb * 1.15, rain * 0.80);
    ambBot = mix(ambBot, stormAmb * 0.44, rain * 0.84);

    vec3 accumLight = vec3(0.0);
    float transmittance = 1.0;
    float weightedDist = 0.0;
    float weightSum = 0.0;

    // 渐进式前密后疏采样 + 克制抖动幅度（彻底根除云顶与地平线细微条纹毛边！）
    float t = tStart + avgStep * 0.34 * dither;
    for (int i = 0; i < steps; i++) {
        if (transmittance < 0.02 || t > tEnd) break;
        float fi = float(i) / float(steps);
        float curStep = avgStep * mix(0.48, 1.52, fi);

        vec3 samplePos = camPos + rd * t;
        float alt = length(ro + rd * t) - R_EARTH;
        float h = saturate((alt - cloudBot) / (cloudTop - cloudBot));

        float density = sampleCloudDensity(samplePos, h, time, rain, visScale, !fastMode);
        if (density > 0.001) {
            // 近场细节自阴影光照步进（前 2 步含完整花椰菜细节，刻画立体凹凸光影）
            float opticalDepth = 0.0;
            float ls = 7.5;
            vec3 lPos = samplePos;
            for (int j = 0; j < lightSteps; j++) {
                lPos += lDir * ls;
                float lAlt = length(vec3(lPos.x - camPos.x, R_EARTH + lPos.y, lPos.z - camPos.z)) - R_EARTH;
                float lh = saturate((lAlt - cloudBot) / (cloudTop - cloudBot));
                if (lh >= 0.0 && lh <= 1.0) {
                    bool detailShadow = (!fastMode && j < 2);
                    opticalDepth += sampleCloudDensity(lPos, lh, time, rain, visScale, detailShadow) * ls;
                }
                ls *= 1.85;
            }

            // 3 阶多重散射 Beer-Lambert：饱满雪白受光云冠 + 柔和通透内部漫射
            float ms = 0.0;
            float amp = 1.0;
            float att = 1.0;
            float pScale = 1.0;
            for (int oct = 0; oct < 3; oct++) {
                ms += amp * exp(-opticalDepth * att * 0.92) * mix(1.0, phase * 3.2 + silverPeak, pScale);
                amp *= 0.46;
                att *= 0.42;
                pScale *= 0.55;
            }

            float powder = 1.0 - 0.56 * exp(-density * 110.0) * (1.0 - saturate(cosTheta * 0.5 + 0.5));
            float heightShade = smoothstep(0.05, 0.78, h);
            float shadowAO = 0.52 + 0.48 * exp(-opticalDepth * 0.34);
            vec3 ambient = mix(ambBot, ambTop, heightShade) * shadowAO;

            vec3 stepScat = directCol * ms * powder * 0.76 + ambient * 0.80;

            float sigma = density * curStep;
            float stepTrans = exp(-sigma);
            vec3 integ = (stepScat - stepScat * stepTrans) / max(density, 1e-4);
            accumLight += transmittance * integ * density;

            float w = transmittance * (1.0 - stepTrans);
            weightedDist += t * w;
            weightSum += w;
            transmittance *= stepTrans;
        }
        t += curStep;
    }

    // 远景大气透视融合：按真实距离柔和融入物理地平线散射雾色
    float cloudAlpha = 1.0 - transmittance;
    if (cloudAlpha > 0.001) {
        float avgDist = weightedDist / max(weightSum, 1e-4);
        float aerialHaze = 1.0 - exp(-max(avgDist - 420.0, 0.0) * 0.00050);
        vec3 horizonFog = evalAtmosphereSky(normalize(vec3(rd.x, max(rd.y, 0.025), rd.z)), p, rain, false);
        vec3 cloudRGB = accumLight / cloudAlpha;
        cloudRGB = mix(cloudRGB, horizonFog, aerialHaze * 0.72);
        float lowFade = smoothstep(0.025, 0.115, rd.y);
        cloudAlpha *= lowFade;
        accumLight = cloudRGB * cloudAlpha;
        transmittance = 1.0 - cloudAlpha;
    }

    vec3 finalLight = accumLight + transmittance * (cirrus.rgb * cirrus.a);
    float finalTrans = transmittance * (1.0 - cirrus.a);
    return vec4(finalLight, finalTrans);
}

// 外星高空轻盈稀薄大气云丝（WORLD_EXOPLANET 专属，纯叠加微光，仅在 PlanetSky 较暗天区浮现，
// 绝不遮挡外星极光、璀璨星空、恒星光晕或破坏 PlanetSky 水平地平线）
vec3 evalExoAtmosphereWisps(vec3 camPos, vec3 rd, ExoBiomeProfile exo, vec3 sunDir, vec3 celRawRGB, float time) {
    if (rd.y <= 0.06 || exo.atmStrength <= 0.02) return vec3(0.0);

    float celPeak = max(celRawRGB.r, max(celRawRGB.g, celRawRGB.b));
    float celMin  = min(celRawRGB.r, min(celRawRGB.g, celRawRGB.b));
    float celSat  = (celPeak > 0.01) ? (celPeak - celMin) / celPeak : 0.0;

    // 仅在 celRaw 较暗区域浮现，保护 PlanetSky 亮星、恒星光晕与高饱和极光幕帘
    float dimMask = 1.0 - smoothstep(0.36, 0.70, celPeak);
    float auroraGuard = 1.0 - smoothstep(0.48, 0.80, celSat) * (1.0 - exo.atmStrength * 0.75);
    float elevBand = smoothstep(0.07, 0.24, rd.y) * smoothstep(0.96, 0.38, rd.y);
    float mask = dimMask * auroraGuard * elevBand * exo.atmStrength;
    if (mask <= 0.005) return vec3(0.0);

    const float R_EXO = 36000.0;
    float wispAlt = 1420.0;
    vec3 ro = vec3(0.0, R_EXO + camPos.y, 0.0);
    vec2 hit = intersectSphere(ro, rd, R_EXO + wispAlt);
    if (hit.y <= 0.0) return vec3(0.0);

    vec3 worldP = camPos + rd * hit.y;
    vec2 wind = vec2(time * 2.4, -time * 1.1);
    vec2 uv = (worldP.xz + wind) * 0.00042;

    // 异星高空急流带纹理
    vec2 shear = vec2(uv.x * 0.32 - uv.y * 0.16, uv.x * 0.28 + uv.y * 1.55);
    shear.y += (valueNoise2D(uv * 1.8 + vec2(4.2, 9.7)) - 0.5) * 0.22;

    float f = valueNoise2D(shear * 2.1) * 0.50
            + valueNoise2D(shear * 4.7 + vec2(7.3, 2.9)) * 0.32
            + valueNoise2D(shear * 9.8 + vec2(15.1, 6.4)) * 0.18;
    float patchMask = smoothstep(0.42, 0.78, valueNoise2D(uv * 0.65 + vec2(11.3, 5.1)));
    float wisps = smoothstep(0.54, 0.86, f) * patchMask;

    float sunFwd = pow(max(dot(rd, sunDir), 0.0), 4.0);
    vec3 wispCol = mix(exo.fogLin * 1.18 + vec3(0.02), exo.accentTint * 0.85, 0.42);
    wispCol *= (0.75 + 0.45 * sunFwd);
    return wispCol * (wisps * mask * 0.16);
}
