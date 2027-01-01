// 主延迟着色器 (Sencly-Aero-Shaders 2.0)：
// 物理大气 + SkyEvolutionRenderer 无缝保留 + 真 3D 光线步进体积云 + 动态地面云影
// + 9-tap Vogel 软阴影 + 8-tap SSAO + 雨天水洼/湿润高光 + 动态手持光源
// + 外星生态感知大气与表面着色 + 白橙航天工业 PBR 高光与选择性 HDR 自发光
#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/atmosphere.glsl"
#include "/lib/clouds.glsl"
#include "/lib/water.glsl"
#ifdef WORLD_OVERWORLD
#include "/lib/shadows.glsl"
#elif defined(WORLD_EXOPLANET)
#include "/lib/shadows.glsl"
#endif

uniform sampler2D colortex0;
uniform sampler2D colortex1;
uniform sampler2D colortex2;
uniform sampler2D colortex3;
uniform sampler2D depthtex0;

uniform vec3 sunPosition;
uniform vec3 moonPosition;
uniform vec3 cameraPosition;
uniform vec3 fogColor;
uniform mat4 gbufferModelViewInverse;
uniform mat4 gbufferProjection;
uniform mat4 gbufferProjectionInverse;
uniform float frameTimeCounter;
uniform float rainStrength;
uniform float wetness;
uniform int biome_precipitation;
uniform float nightVision;
uniform float blindness;
uniform float darknessFactor;
uniform float viewWidth;
uniform float viewHeight;
uniform int heldBlockLightValue;
uniform int heldBlockLightValue2;

in vec2 texcoord;

/* RENDERTARGETS: 0,6 */
layout(location = 0) out vec4 outColor0;
layout(location = 1) out vec4 outSceneCopy;

vec3 uvToView(vec2 uv, float depth) {
    vec4 ndc = vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 v = gbufferProjectionInverse * ndc;
    return v.xyz / v.w;
}

// 轻量 8-tap 屏幕空间环境光遮蔽 (SSAO)：赋予白橙工业机械接缝与钢架极强的立体接触暗部
float computeSSAO(vec2 uv, vec3 viewPos, vec3 viewNormal, float dither) {
    #ifndef SSAO_ENABLED
    return 1.0;
    #endif
    float radius = clamp(0.48, 0.25, 0.85);
    float occ = 0.0;
    const int TAPS = 8;
    const float GOLDEN = 2.39996323;
    float rot = dither * TAU;

    vec3 up = abs(viewNormal.z) < 0.99 ? vec3(0.0, 0.0, 1.0) : vec3(1.0, 0.0, 0.0);
    vec3 tangent = normalize(cross(up, viewNormal));
    vec3 bitangent = cross(viewNormal, tangent);

    for (int i = 0; i < TAPS; i++) {
        float fi = (float(i) + 0.5) / float(TAPS);
        float ang = float(i) * GOLDEN + rot;
        float r = sqrt(fi);
        vec3 hemi = vec3(cos(ang) * r, sin(ang) * r, sqrt(max(0.05, 1.0 - fi)));
        vec3 sampleDir = tangent * hemi.x + bitangent * hemi.y + viewNormal * hemi.z;
        vec3 samplePos = viewPos + sampleDir * (radius * (0.35 + 0.65 * fi));

        vec4 proj = gbufferProjection * vec4(samplePos, 1.0);
        vec2 suv = (proj.xy / proj.w) * 0.5 + 0.5;
        if (suv.x <= 0.0 || suv.x >= 1.0 || suv.y <= 0.0 || suv.y >= 1.0) continue;

        float sDepth = texture(depthtex0, suv).r;
        if (sDepth >= 0.9999 || sDepth < 0.56) continue;
        vec3 sView = uvToView(suv, sDepth);

        float diff = sView.z - samplePos.z;
        float rangeCheck = smoothstep(radius * 1.8, 0.0, abs(viewPos.z - sView.z));
        occ += smoothstep(0.02, 0.22, diff) * rangeCheck;
    }

    return clamp(1.0 - (occ / float(TAPS)) * 0.68, 0.38, 1.0);
}

void main() {
    vec4 albedoRaw = texture(colortex0, texcoord);
    vec4 normMat   = texture(colortex1, texcoord);
    vec4 lightMat  = texture(colortex2, texcoord);
    vec4 celRaw    = texture(colortex3, texcoord);
    float depth    = texture(depthtex0, texcoord).r;
    float dither   = ign(gl_FragCoord.xy);

    vec3 viewPos  = uvToView(texcoord, depth);
    vec3 feetPos  = (gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz;
    vec3 rayDir   = normalize(feetPos);

    vec3 worldSun  = normalize(mat3(gbufferModelViewInverse) * sunPosition);
    vec3 worldMoon = normalize(mat3(gbufferModelViewInverse) * moonPosition);
    SkyPalette skyP = computeSkyPalette(worldSun, worldMoon, rainStrength);
    #ifdef WORLD_EXOPLANET
    ExoBiomeProfile exo = analyzeExoAtmosphere(fogColor);
    #endif

    // =========================================================================
    // A. 天空像素 (depth >= 0.9999)
    // =========================================================================
    if (depth >= 0.9999) {
        vec3 finalSky;

        #ifdef WORLD_OVERWORLD
        // 1. 物理瑞利 + 米氏大气天空 + 航天太阳盘面
        vec3 atm = evalAtmosphereSky(rayDir, skyP, rainStrength, true);

        // 2. 夜间星点（在环状气态巨星/亮星云/轨道巨构实景区域柔和抑制，避免恒星穿透巨星暗面，且杜绝 celRaw.a 边界线）
        float celPeak = max(celRaw.r, max(celRaw.g, celRaw.b));
        float starSuppress = smoothstep(0.015, 0.14, celPeak);
        vec3 stars = evalBackgroundStars(rayDir, skyP.nightFactor, rainStrength) * (1.0 - starSuppress * 0.92);

        // 3. 无缝合成 SkyEvolutionRenderer（深空星云 + 环状气态巨星 + 光环）
        vec3 celLin = toLinear(celRaw.rgb) * mix(1.45, 0.95, skyP.dayFactor);
        vec3 skyWithCosmos = atm + stars + celLin;

        // 4. 在天穹前方渲染真 3D 光线步进体积云 + 高空冰晶卷云
        vec4 clouds = renderVolumetricClouds(cameraPosition, rayDir, skyP, frameTimeCounter, rainStrength, dither, false);
        finalSky = skyWithCosmos * clouds.a + clouds.rgb;

        #elif defined(WORLD_SPACE)
        // 深空航行维度：100% 保留 SpaceSky / StellarRenderer 原汁太空银河、恒星、行星与气态巨星
        vec3 rawSpace = max(albedoRaw.rgb, celRaw.rgb);
        finalSky = toLinear(rawSpace) * 1.18;

        #elif defined(WORLD_EXOPLANET)
        // 14 颗外星地表维度：100% 保留 PlanetSky 外星地平线、极光、外星星空与恒星光晕
        vec3 rawExo = (celRaw.a > 0.005 || max(celRaw.r, max(celRaw.g, celRaw.b)) > 0.005) ? celRaw.rgb : albedoRaw.rgb;
        finalSky = toLinear(rawExo) * 1.14;
        // 仅在 celRaw 较暗区域柔和叠加异星稀薄高空云丝，绝不遮挡极光、星空或恒星光晕
        finalSky += evalExoAtmosphereWisps(cameraPosition, rayDir, exo, skyP.sunDir, celRaw.rgb, frameTimeCounter);

        #elif defined(WORLD_NETHER)
        finalSky = toLinear(fogColor) * 0.82;

        #else // WORLD_END
        vec3 endStars = evalBackgroundStars(rayDir, 1.0, 0.0) * 1.35;
        finalSky = vec3(0.012, 0.008, 0.024) + endStars;
        #endif

        outColor0 = vec4(finalSky, 1.0);
        outSceneCopy = outColor0;
        return;
    }

    // =========================================================================
    // B. 免阴影自发光几何直通（轨道环、戴森弧、全息蓝图、电力导线、方块线框）
    // =========================================================================
    float matId = normMat.w;
    if (matId < 0.05) {
        vec3 passCol = toLinear(albedoRaw.rgb) * (1.0 + lightMat.b * EMISSIVE_BOOST * 0.65);
        outColor0 = vec4(passCol, 1.0);
        outSceneCopy = outColor0;
        return;
    }

    // =========================================================================
    // C. 不透明世界、白橙工业建筑、巨构与实体 PBR 航天光照
    // =========================================================================
    bool isHand = depth < 0.56;
    vec3 albedo = toLinear(albedoRaw.rgb);
    vec3 viewNormal = decodeNormal(normMat.xyz);
    vec3 worldNormal = normalize(mat3(gbufferModelViewInverse) * viewNormal);
    vec3 worldPos = feetPos + cameraPosition;
    float camDist = length(feetPos);
    vec3 viewDir = normalize(-feetPos);

    float blockLight = lightMat.r;
    float skyLight   = lightMat.g;
    float emissive   = lightMat.b;
    float vanillaAO  = lightMat.a;

    bool isCeramic = abs(matId - 0.35) < 0.08 || abs(matId - 0.40) < 0.08;
    bool isMetal   = abs(matId - 0.55) < 0.08;

    // 仅在真正降液态雨的群系 (biome_precipitation == 1) 且正在下雨或停雨极短余湿期内形成积水。
    // 规避 Iris 1.8.12 底层 drynessHalflife 固定 20s 半衰期导致的晴天残余假水洼（停雨约 15 秒彻底收干，晴天/旱地/雪原 100% 零积水）。
    #ifdef WORLD_OVERWORLD
    float rainBiome    = (biome_precipitation == 1) ? 1.0 : 0.0;
    float activeRain   = smoothstep(0.06, 0.45, rainStrength);
    float postRainTail = smoothstep(0.56, 0.94, wetness);
    float rainWet      = max(activeRain, postRainTail * 0.42) * rainBiome;
    #else
    float rainWet      = 0.0;
    #endif

    // 雨天露天积水洼与湿润多孔变暗计算（泊位深钛甲板 berth_deck 与瓷白广场 clean_casing 呈现写实雨天水洼）
    #if defined(WORLD_OVERWORLD) && defined(WETNESS_PUDDLES)
    float puddleMask = 0.0;
    float dampMask   = 0.0;
    vec3 puddleNormal = worldNormal;
    if (!isHand && rainWet > 0.01 && skyLight > 0.85 && worldNormal.y > 0.65) {
        float upFade  = smoothstep(0.65, 0.92, worldNormal.y);
        float skyFade = smoothstep(0.85, 0.97, skyLight);
        float isFoliage = 1.0 - smoothstep(0.04, 0.10, abs(matId - 0.75));
        float solidFlat = (1.0 - isFoliage) * upFade * skyFade;

        vec2 pXZ = worldPos.xz;
        float nMacro = valueNoise2D(pXZ * 0.13 + vec2(3.7, 11.2));
        float nMid   = valueNoise2D(pXZ * 0.37 + vec2(19.4, 5.8));
        float nFine  = valueNoise2D(pXZ * 1.15 + vec2(7.1, 29.3));
        float poolField = nMacro * 0.58 + nMid * 0.30 + nFine * 0.12;

        float thresh = (isCeramic || isMetal) ? mix(0.70, 0.46, rainWet) : mix(0.76, 0.54, rainWet);
        float puddleCurve = rainWet * rainWet;
        puddleMask = smoothstep(thresh, thresh + 0.14, poolField) * puddleCurve * solidFlat;
        dampMask   = rainWet * upFade * skyFade * (1.0 - isFoliage * 0.50);

        // 湿润多孔表面柔和压暗并微提饱和度（洁净瓷白保持清爽，黑钛甲板与石面呈现深邃湿润感）
        float porous = isMetal ? 0.14 : (isCeramic ? 0.18 : 0.30);
        float darken = mix(1.0, 1.0 - porous * 0.72, dampMask * 0.68 + puddleMask * 0.32);
        albedo *= darken;
        albedo = max(mix(vec3(luma(albedo)), albedo, 1.0 + dampMask * 0.10), vec3(0.0));

        // 水洼表面平滑拉平，降雨时叠加细腻同心雨滴涟漪法线扰动
        vec3 flatN = normalize(mix(worldNormal, vec3(0.0, 1.0, 0.0), puddleMask * 0.85));
        if (puddleMask > 0.02 && rainStrength > 0.02 && camDist < 36.0) {
            float rFade = smoothstep(36.0, 8.0, camDist) * puddleMask;
            vec2 rGrad = computeRainRippleGrad(pXZ, frameTimeCounter, rainStrength) * (0.20 * rFade);
            flatN = normalize(vec3(flatN.x + rGrad.x, flatN.y, flatN.z + rGrad.y));
        }
        puddleNormal = flatN;
    }
    #endif

    // 1. 屏幕空间环境光遮蔽 (SSAO)
    float ssao = isHand ? 1.0 : computeSSAO(texcoord, viewPos, viewNormal, dither);
    float combinedAO = vanillaAO * ssao;

    // 2. 维度专属主光照计算
    vec3 directLight = vec3(0.0);
    vec3 ambientLight = vec3(0.0);
    vec3 shadowVis = vec3(1.0);
    vec3 lDir = skyP.lightDir;
    vec3 exoBiomeSpec = vec3(0.0);

    #if defined(WORLD_OVERWORLD)
    float NdotL = dot(worldNormal, lDir);
    float diff = max(NdotL, 0.0);

    // 软阴影采样（室内无天光区域快速跳过，提升工业厂房内部帧率）
    if (!isHand && skyLight > 0.04 && (diff > 0.001 || abs(matId - 0.75) < 0.08)) {
        shadowVis = sampleSoftShadow(feetPos, worldNormal, NdotL, dither);
    }

    // 动态地面云影（与头顶 3D 体积云飘移与覆盖率 100% 同步，在白橙广场与巨构表面投下流动云影）
    float cloudVis = max(skyP.dayFactor, skyP.sunsetFactor * 0.85);
    float cloudShadow = isHand ? 0.0 : evalCloudShadow(worldPos, lDir, frameTimeCounter, rainStrength) * cloudVis;
    float cloudSunAtten = mix(1.0, 0.34, cloudShadow * smoothstep(0.05, 0.25, lDir.y));

    // 树叶柔和背光次表面散射 (SSS)
    float leafSSS = 0.0;
    if (abs(matId - 0.75) < 0.08) {
        float backLit = pow(saturate(dot(-viewDir, lDir)), 3.0) * 0.55 + 0.22;
        leafSSS = backLit * (0.35 + 0.65 * luma(shadowVis));
    }

    directLight = skyP.sunColor * cloudSunAtten * (diff * shadowVis + leafSSS * 0.45) * smoothstep(0.0, 0.25, skyLight);

    // 半球环境光（上表面吃清爽天光，下表面吃柔和地面漫反射，保持白橙外壳立体洁净）
    float hemi = worldNormal.y * 0.5 + 0.5;
    vec3 skyFill = mix(skyP.ambientGround, skyP.ambientSky, hemi);
    float skyFactor = pow(skyLight, 1.35);
    vec3 caveFill = vec3(0.022, 0.028, 0.042); // 微弱蓝调科技基底，洞穴与室内不发死黑
    ambientLight = mix(caveFill, skyFill, skyFactor) * combinedAO;

    #elif defined(WORLD_EXOPLANET)
    float NdotL = dot(worldNormal, lDir);
    float diff = max(NdotL, 0.0);
    if (!isHand && skyLight > 0.04 && diff > 0.001) {
        shadowVis = sampleSoftShadow(feetPos, worldNormal, NdotL, dither);
    }

    // 按外星生态色温微调恒星直射与半球环境光
    vec3 exoSunBase = mix(vec3(1.0, 0.96, 0.92), exo.accentTint * 1.38, 0.32);
    exoSunBase = mix(exoSunBase, vec3(0.95, 0.98, 1.04), exo.coolWeight * 0.28);
    exoSunBase = mix(exoSunBase, vec3(1.04, 0.86, 0.72), exo.warmWeight * 0.25);
    vec3 exoSun = exoSunBase * mix(0.45, 2.40 + exo.paleWeight * 0.25, skyP.dayFactor);
    directLight = exoSun * diff * shadowVis * smoothstep(0.0, 0.25, skyLight);

    float hemi = worldNormal.y * 0.5 + 0.5;
    vec3 exoGroundAmb = exo.fogLin * 0.30 + vec3(0.04, 0.05, 0.07);
    vec3 exoSkyAmb    = exo.fogLin * 0.72 + exo.accentTint * (0.14 * exo.atmStrength) + vec3(0.06, 0.09, 0.14);
    vec3 exoAmb = mix(vec3(0.024, 0.030, 0.048), mix(exoGroundAmb, exoSkyAmb, hemi), skyLight);
    // 盐沼/高反照星球略微压实暗部反差，凸显白盐晶体与峡谷立体雕刻感
    exoAmb *= mix(1.0, 0.84, exo.paleWeight);
    ambientLight = exoAmb * combinedAO;

    // 外星生态专属地表菲涅尔光泽与高光增强
    if (!isHand && skyLight > 0.25) {
        float NdotV_e = max(dot(worldNormal, viewDir), 0.001);
        vec3 hVec_e   = normalize(lDir + viewDir);
        float NdotH_e = max(dot(worldNormal, hVec_e), 0.0);
        float shadowLum = luma(shadowVis);
        float litMask = smoothstep(0.25, 0.85, skyLight) * (0.35 + 0.65 * shadowLum);

        // 冰川 / 冻原：受光面清冽冰晶菲涅尔光泽 + 冰面微高光
        if (exo.coolWeight > 0.02) {
            float iceFresnel = pow(1.0 - NdotV_e, 3.6);
            vec3 iceGlow = mix(vec3(0.70, 0.92, 1.00), exo.accentTint, 0.35);
            exoBiomeSpec += iceGlow * iceFresnel * (0.18 + 0.32 * diff) * exo.coolWeight * litMask * combinedAO;
            exoBiomeSpec += directLight * pow(NdotH_e, 44.0) * (0.15 * exo.coolWeight);
        }

        // 玄武岩 / 红岩台地 / 裂谷：火山暖尘逆光轮廓散射
        if (exo.warmWeight > 0.02) {
            float rimV = pow(1.0 - NdotV_e, 3.0);
            float backSun = 0.32 + 0.68 * pow(saturate(dot(-viewDir, lDir)), 2.4);
            exoBiomeSpec += vec3(1.00, 0.48, 0.22) * rimV * backSun * (0.22 * exo.warmWeight) * litMask * combinedAO;
        }

        // 盐沼 / 高反照浅色世界：锐利恒星镜面结晶高光
        if (exo.paleWeight > 0.02) {
            float brightCrust = smoothstep(0.28, 0.70, luma(albedo));
            exoBiomeSpec += exoSun * pow(NdotH_e, 68.0) * (0.12 + 0.22 * brightCrust) * exo.paleWeight * shadowLum * smoothstep(0.25, 0.75, skyLight);
        }
    }

    #elif defined(WORLD_SPACE)
    // 深空硬朗航天恒星光照（高对比、零空气雾、清晰的冷太空补光）
    lDir = normalize(vec3(0.62, 0.58, 0.52));
    float diff = max(dot(worldNormal, lDir), 0.0);
    directLight = vec3(1.00, 0.97, 0.93) * diff * 2.15;
    ambientLight = vec3(0.08, 0.12, 0.20) * combinedAO;

    #elif defined(WORLD_NETHER)
    vec3 nFog = toLinear(fogColor);
    float hemi = worldNormal.y * 0.5 + 0.5;
    ambientLight = mix(vec3(0.24, 0.08, 0.04), max(nFog * 0.72, vec3(0.20, 0.09, 0.06)), hemi) * combinedAO;

    #else // WORLD_END
    lDir = normalize(vec3(0.35, 0.85, 0.40));
    float diff = max(dot(worldNormal, lDir), 0.0);
    directLight = vec3(0.72, 0.66, 0.96) * diff * 0.95;
    ambientLight = vec3(0.11, 0.09, 0.18) * combinedAO;
    #endif

    // 3. 温暖精准的方块光（火把/照明灯；非线性衰减让厂区局部照明层次更精致）
    float blCurve = pow(blockLight, 2.35) * 1.45 + pow(blockLight, 5.0) * 0.85;
    vec3 blockCol = vec3(1.00, 0.74, 0.44) * blCurve * (0.65 + 0.35 * combinedAO);

    // 3B. 零 TPS 实时动态手持光源（平滑平方反比衰减 + 柔和法线包裹 + 航天钨金色温，近距防过曝）
    vec3 handLight = vec3(0.0);
    #ifdef HANDHELD_LIGHT
    int heldLevel = max(heldBlockLightValue, heldBlockLightValue2);
    if (heldLevel > 0 && !isHand) {
        float hPower = float(heldLevel) / 15.0;
        float hRadius = 3.5 + float(heldLevel) * 0.95;
        if (camDist < hRadius) {
            float invSq = 1.0 / (1.0 + camDist * camDist * 0.16);
            float win = 1.0 - smoothstep(hRadius * 0.55, hRadius, camDist);
            float wrap = 0.45 + 0.55 * max(dot(worldNormal, viewDir), 0.0);
            // 若附近已有高亮方块光源（如火把/Wick），柔和收敛重叠能量以防近距白块过曝
            float overlapGuard = 1.0 - smoothstep(0.65, 0.98, blockLight) * 0.55;
            vec3 tungsten = vec3(1.00, 0.78, 0.48);
            handLight = tungsten * (invSq * win * wrap * hPower * 1.15 * overlapGuard) * (0.72 + 0.28 * combinedAO);
        }
    }
    #endif

    // 4. 白橙航天陶瓷 & 深钛钢金属微高光 + 雨天水洼湿润锐利高光
    vec3 specular = exoBiomeSpec;
    #ifdef CERAMIC_SPECULAR
    float wetBoost = rainWet * smoothstep(0.55, 0.95, skyLight) * smoothstep(0.2, 0.8, worldNormal.y);

    if (isCeramic || isMetal || wetBoost > 0.05) {
        vec3 hVec = normalize(lDir + viewDir);
        float NdotH = max(dot(worldNormal, hVec), 0.0);
        float NdotV = max(dot(worldNormal, viewDir), 0.001);
        float fresnel = pow(1.0 - NdotV, 4.0);

        float shininess = isMetal ? 48.0 : (isCeramic ? 32.0 : 56.0);
        float specStrength = isMetal ? 0.38 : (isCeramic ? 0.16 : 0.0);
        specStrength += wetBoost * 0.26;

        float specPeak = pow(NdotH, shininess) * specStrength;
        vec3 specTint = isMetal ? mix(vec3(1.0), albedo, 0.45) : vec3(1.0);
        specular += directLight * specTint * specPeak;

        // 柔和天光掠射 Fresnel，让深钛钢架与暖瓷白倒角在逆光下有精密金属轮廓光
        vec3 rimSky = skyP.ambientSky * fresnel * (isMetal ? 0.32 : (isCeramic ? 0.12 : 0.0) + wetBoost * 0.22) * skyLight;
        specular += rimSky * combinedAO;
    }
    #endif

    // 5. 选择性 HDR 自发光（等离子青核心、安全橙灯带、奇点环吸积盘、人造恒星、六色矩阵、信标）
    vec3 emission = albedo * (emissive * EMISSIVE_BOOST * 1.45);

    // 6. 合成总辐射度
    vec3 litColor = albedo * (directLight + ambientLight + blockCol + handLight) + specular + emission;

    // 雨天水洼锐利湿润高光与清晰天空 Fresnel 倒影（独立于 CERAMIC_SPECULAR，关闭高光时水洼仍完整可用）
    #if defined(WORLD_OVERWORLD) && defined(WETNESS_PUDDLES)
    if (dampMask > 0.01) {
        vec3 pHalf = normalize(lDir + viewDir);
        float pNdotH = max(dot(puddleNormal, pHalf), 0.0);
        float pShine = mix(64.0, 148.0, puddleMask);
        float pSpecPow = pow(pNdotH, pShine) * (dampMask * 0.22 + puddleMask * 0.65);
        litColor += directLight * pSpecPow;

        if (puddleMask > 0.01) {
            vec3 pReflDir = reflect(-viewDir, puddleNormal);
            pReflDir.y = max(pReflDir.y, 0.02);
            vec3 pSky = evalAtmosphereSky(pReflDir, skyP, rainStrength, false);
            float pNdotV = max(dot(puddleNormal, viewDir), 0.001);
            float pFresnel = schlickFresnel(pNdotV, 0.038);
            float reflBlend = saturate(puddleMask * (0.10 + 0.62 * pFresnel));
            litColor = mix(litColor, pSky * (0.62 + 0.38 * combinedAO), reflBlend);
        }
    }
    #endif

    // 夜视药水支持
    if (nightVision > 0.01) {
        litColor = max(litColor, albedo * (0.45 * nightVision));
    }

    // 7. 远景大气透视雾（仅主世界与外星地表；深空零雾；保护第一人称手部）
    if (!isHand) {
        #ifdef WORLD_OVERWORLD
        // 洁净通透的航天大气雾：近中景厂区清晰锐利，远景 360 格太空电梯自然融入蓝天大气
        float fogDensity = mix(0.0014, 0.0052, rainStrength);
        float fogStart = mix(72.0, 26.0, rainStrength);
        float heightScale = exp(-max(worldPos.y - 64.0, 0.0) * 0.0045);
        float fogFactor = 1.0 - exp(-max(camDist - fogStart, 0.0) * fogDensity * mix(0.45, 1.0, heightScale));
        vec3 aerialFog = evalAtmosphereSky(normalize(vec3(rayDir.x, max(rayDir.y, 0.02), rayDir.z)), skyP, rainStrength, false);
        litColor = mix(litColor, aerialFog, saturate(fogFactor * 0.78));
        #elif defined(WORLD_EXOPLANET)
        // 外星生态感知远景大气透视：无缝衔接 PlanetSky 水平地平线
        float exoStart   = mix(88.0, 62.0, exo.warmWeight * 0.70);
        float exoDensity = mix(0.0015, 0.0024, exo.warmWeight * 0.65);
        exoDensity *= mix(1.0, 0.85, exo.paleWeight);
        float canyonH = mix(1.0, 0.65 + 0.55 * exp(-max(worldPos.y - 68.0, 0.0) * 0.014), exo.warmWeight);
        float fogFactor = 1.0 - exp(-max(camDist - exoStart, 0.0) * exoDensity * canyonH);

        vec3 exoHorizonFog = exo.fogLin * 0.94;
        // 冰川/冻原：清冽冰蓝地平线透视；火山/红岩台地：暖尘前向散射峡谷雾；盐沼：通透浅色景深
        exoHorizonFog = mix(exoHorizonFog, exo.fogLin * 0.82 + vec3(0.18, 0.34, 0.48) * exo.atmStrength, exo.coolWeight * 0.38);
        float warmFwd = pow(max(dot(rayDir, lDir), 0.0), 4.0) * exo.warmWeight * exo.atmStrength;
        exoHorizonFog += vec3(0.55, 0.24, 0.10) * warmFwd * 0.32;
        litColor = mix(litColor, exoHorizonFog, saturate(fogFactor * mix(0.66, 0.76, exo.warmWeight)));
        #elif defined(WORLD_NETHER)
        float fogFactor = 1.0 - exp(-max(camDist - 24.0, 0.0) * 0.011);
        litColor = mix(litColor, toLinear(fogColor) * 0.85, saturate(fogFactor * 0.82));
        #endif
    }

    // 失明 / 黑暗效果兼容
    float darkMask = max(blindness, darknessFactor * 0.85);
    if (darkMask > 0.01 && !isHand) {
        float dFog = smoothstep(3.0, 14.0, camDist);
        litColor *= (1.0 - dFog * darkMask * 0.95);
    }

    outColor0 = vec4(max(litColor, vec3(0.0)), 1.0);
    outSceneCopy = outColor0;
}
