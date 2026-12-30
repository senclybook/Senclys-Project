// 主延迟着色器：物理大气 + SkyEvolutionRenderer 无缝保留 + 真 3D 光线步进体积云
// + 9-tap Vogel 软阴影 + 8-tap SSAO + 白橙航天工业 PBR 高光与选择性 HDR 自发光
#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/atmosphere.glsl"
#include "/lib/clouds.glsl"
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
uniform float nightVision;
uniform float blindness;
uniform float darknessFactor;
uniform float viewWidth;
uniform float viewHeight;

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
    vec3 viewDir = normalize(-feetPos);

    float blockLight = lightMat.r;
    float skyLight   = lightMat.g;
    float emissive   = lightMat.b;
    float vanillaAO  = lightMat.a;

    // 1. 屏幕空间环境光遮蔽 (SSAO)
    float ssao = isHand ? 1.0 : computeSSAO(texcoord, viewPos, viewNormal, dither);
    float combinedAO = vanillaAO * ssao;

    // 2. 维度专属主光照计算
    vec3 directLight = vec3(0.0);
    vec3 ambientLight = vec3(0.0);
    vec3 shadowVis = vec3(1.0);
    vec3 lDir = skyP.lightDir;

    #if defined(WORLD_OVERWORLD)
    float NdotL = dot(worldNormal, lDir);
    float diff = max(NdotL, 0.0);

    // 软阴影采样（室内无天光区域快速跳过，提升工业厂房内部帧率）
    if (!isHand && skyLight > 0.04 && (diff > 0.001 || abs(matId - 0.75) < 0.08)) {
        shadowVis = sampleSoftShadow(feetPos, worldNormal, NdotL, dither);
    }

    // 树叶柔和背光次表面散射 (SSS)
    float leafSSS = 0.0;
    if (abs(matId - 0.75) < 0.08) {
        float backLit = pow(saturate(dot(-viewDir, lDir)), 3.0) * 0.55 + 0.22;
        leafSSS = backLit * (0.35 + 0.65 * luma(shadowVis));
    }

    directLight = skyP.sunColor * (diff * shadowVis + leafSSS * 0.45) * smoothstep(0.0, 0.25, skyLight);

    // 半球环境光（上表面吃清爽天光，下表面吃柔和地面漫反射，保持白橙外壳立体洁净）
    float hemi = worldNormal.y * 0.5 + 0.5;
    vec3 skyFill = mix(skyP.ambientGround, skyP.ambientSky, hemi);
    float skyFactor = pow(skyLight, 1.35);
    vec3 caveFill = vec3(0.022, 0.028, 0.042); // 微弱蓝调科技基底，洞穴与室内不发死黑
    ambientLight = mix(caveFill, skyFill, skyFactor) * combinedAO;

    #elif defined(WORLD_EXOPLANET)
    vec3 exoFog = toLinear(fogColor);
    float NdotL = dot(worldNormal, lDir);
    float diff = max(NdotL, 0.0);
    if (!isHand && skyLight > 0.04 && diff > 0.001) {
        shadowVis = sampleSoftShadow(feetPos, worldNormal, NdotL, dither);
    }
    vec3 exoSun = mix(vec3(1.0, 0.96, 0.92), normalize(exoFog + vec3(0.35)) * 1.45, 0.32) * mix(0.45, 2.35, skyP.dayFactor);
    directLight = exoSun * diff * shadowVis * smoothstep(0.0, 0.25, skyLight);
    vec3 exoAmb = mix(vec3(0.025, 0.032, 0.050), exoFog * 0.68 + vec3(0.08, 0.11, 0.16), skyLight);
    ambientLight = exoAmb * combinedAO;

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

    // 4. 白橙航天陶瓷 & 深钛钢金属微高光 + 雨天湿润微反射
    vec3 specular = vec3(0.0);
    #ifdef CERAMIC_SPECULAR
    bool isCeramic = abs(matId - 0.35) < 0.08 || abs(matId - 0.40) < 0.08;
    bool isMetal   = abs(matId - 0.55) < 0.08;
    float wetBoost = wetness * smoothstep(0.55, 0.95, skyLight) * smoothstep(0.2, 0.8, worldNormal.y);

    if (isCeramic || isMetal || wetBoost > 0.05) {
        vec3 hVec = normalize(lDir + viewDir);
        float NdotH = max(dot(worldNormal, hVec), 0.0);
        float NdotV = max(dot(worldNormal, viewDir), 0.001);
        float fresnel = pow(1.0 - NdotV, 4.0);

        float shininess = isMetal ? 48.0 : (isCeramic ? 32.0 : 56.0);
        float specStrength = isMetal ? 0.38 : (isCeramic ? 0.16 : 0.0);
        specStrength += wetBoost * 0.28;

        float specPeak = pow(NdotH, shininess) * specStrength;
        vec3 specTint = isMetal ? mix(vec3(1.0), albedo, 0.45) : vec3(1.0);
        specular += directLight * specTint * specPeak;

        // 柔和天光掠射 Fresnel，让深钛钢架与暖瓷白倒角在逆光下有精密金属轮廓光
        vec3 rimSky = skyP.ambientSky * fresnel * (isMetal ? 0.32 : (isCeramic ? 0.12 : 0.0) + wetBoost * 0.25) * skyLight;
        specular += rimSky * combinedAO;
    }
    #endif

    // 5. 选择性 HDR 自发光（等离子青核心、安全橙灯带、奇点环吸积盘、人造恒星、六色矩阵、信标）
    vec3 emission = albedo * (emissive * EMISSIVE_BOOST * 1.45);

    // 6. 合成总辐射度
    vec3 litColor = albedo * (directLight + ambientLight + blockCol) + specular + emission;

    // 夜视药水支持
    if (nightVision > 0.01) {
        litColor = max(litColor, albedo * (0.45 * nightVision));
    }

    // 7. 远景大气透视雾（仅主世界与外星地表；深空零雾；保护第一人称手部）
    if (!isHand) {
        float dist = length(feetPos);
        #ifdef WORLD_OVERWORLD
        // 洁净通透的航天大气雾：近中景厂区清晰锐利，远景 360 格太空电梯自然融入蓝天大气
        float fogDensity = mix(0.0014, 0.0052, rainStrength);
        float fogStart = mix(72.0, 26.0, rainStrength);
        float heightScale = exp(-max(cameraPosition.y + feetPos.y - 64.0, 0.0) * 0.0045);
        float fogFactor = 1.0 - exp(-max(dist - fogStart, 0.0) * fogDensity * mix(0.45, 1.0, heightScale));
        vec3 aerialFog = evalAtmosphereSky(normalize(vec3(rayDir.x, max(rayDir.y, 0.02), rayDir.z)), skyP, rainStrength, false);
        litColor = mix(litColor, aerialFog, saturate(fogFactor * 0.78));
        #elif defined(WORLD_EXOPLANET)
        float fogFactor = 1.0 - exp(-max(dist - 88.0, 0.0) * 0.0016);
        litColor = mix(litColor, toLinear(fogColor) * 0.92, saturate(fogFactor * 0.65));
        #elif defined(WORLD_NETHER)
        float fogFactor = 1.0 - exp(-max(dist - 24.0, 0.0) * 0.011);
        litColor = mix(litColor, toLinear(fogColor) * 0.85, saturate(fogFactor * 0.82));
        #endif
    }

    // 失明 / 黑暗效果兼容
    float darkMask = max(blindness, darknessFactor * 0.85);
    if (darkMask > 0.01 && !isHand) {
        float dFog = smoothstep(3.0, 14.0, length(feetPos));
        litColor *= (1.0 - dFog * darkMask * 0.95);
    }

    outColor0 = vec4(max(litColor, vec3(0.0)), 1.0);
    outSceneCopy = outColor0;
}
