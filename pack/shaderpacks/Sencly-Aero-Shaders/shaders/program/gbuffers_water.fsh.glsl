// 水体与半透明玻璃/全息片段着色器（在 deferred 之后运行，直接输出线性 HDR 与已光照地形混合）
#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/atmosphere.glsl"
#include "/lib/clouds.glsl"
#include "/lib/water.glsl"

uniform sampler2D gtexture;
uniform sampler2D depthtex1;
uniform sampler2D colortex6;

uniform vec3 sunPosition;
uniform vec3 moonPosition;
uniform vec3 cameraPosition;
uniform vec3 fogColor;
uniform mat4 gbufferModelViewInverse;
uniform mat4 gbufferProjectionInverse;
uniform float frameTimeCounter;
uniform float rainStrength;
uniform float viewWidth;
uniform float viewHeight;

in vec2 texcoord;
in vec2 lmcoord;
in vec4 glcolor;
in vec3 viewPos;
in vec3 worldPos;
in vec3 worldNormal;
in float blockId;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 outColor0;

vec3 screenToView(vec2 uv, float depth) {
    vec4 ndc = vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 v = gbufferProjectionInverse * ndc;
    return v.xyz / v.w;
}

void main() {
    vec2 screenUV = gl_FragCoord.xy / vec2(viewWidth, viewHeight);
    vec2 lm = saturate((lmcoord - vec2(0.03125)) / 0.9375);

    vec3 worldSun  = normalize(mat3(gbufferModelViewInverse) * sunPosition);
    vec3 worldMoon = normalize(mat3(gbufferModelViewInverse) * moonPosition);
    SkyPalette skyP = computeSkyPalette(worldSun, worldMoon, rainStrength);

    vec3 feetPos = worldPos - cameraPosition;
    float dist = length(feetPos);
    vec3 viewDir = normalize(-feetPos); // 从水面指向相机
    vec3 rayDir  = -viewDir;

    bool isWater = abs(blockId - 10001.0) < 0.5;

    if (isWater) {
        vec3 n = computeWaterNormal(worldPos, normalize(worldNormal), frameTimeCounter);
        float NdotV = max(dot(n, viewDir), 0.001);
        float fresnel = schlickFresnel(NdotV, 0.045);

        // 计算真实水深用于青蓝透明吸收
        float behindDepth = texture(depthtex1, screenUV).r;
        vec3 behindView = screenToView(screenUV, behindDepth);
        float waterThickness = max(length(behindView) - length(viewPos), 0.0);

        // 反射方向评估物理天空 + 快速体积云反射
        vec3 reflDir = reflect(rayDir, n);
        reflDir.y = max(reflDir.y, 0.01);
        #ifdef WORLD_OVERWORLD
        vec3 reflCol = evalAtmosphereSky(reflDir, skyP, rainStrength, false);
        #ifdef WATER_CLOUDS
        float dither = ign(gl_FragCoord.xy);
        vec4 reflCloud = renderVolumetricClouds(cameraPosition, reflDir, skyP, frameTimeCounter, rainStrength, dither, true);
        reflCol = reflCol * reflCloud.a + reflCloud.rgb;
        #endif
        #else
        vec3 reflCol = toLinear(fogColor) * 0.65;
        #endif
        reflCol *= (0.25 + 0.75 * lm.y);

        // 锐利太阳水面高光（微浪闪光）
        vec3 hVec = normalize(skyP.lightDir + viewDir);
        float spec = pow(max(dot(n, hVec), 0.0), 220.0) * 3.8 * lm.y * (1.0 - rainStrength * 0.8);
        reflCol += skyP.sunColor * spec;

        // 透射折射水底色 + 清澈青蓝 Beer 吸收
        vec3 bgLinear = texture(colortex6, screenUV).rgb;
        vec3 deepWaterCol = mix(vec3(0.015, 0.065, 0.11), vec3(0.035, 0.175, 0.265), skyP.dayFactor) * (0.25 + 0.75 * lm.y);
        vec3 absorption = exp(-vec3(0.28, 0.11, 0.065) * min(waterThickness, 24.0));
        vec3 refracted = mix(deepWaterCol, bgLinear * absorption, saturate(exp(-waterThickness * 0.075)));

        vec3 waterCol = mix(refracted, reflCol, saturate(fresnel * 1.15));

        #ifdef WORLD_OVERWORLD
        float fogAmt = 1.0 - exp(-max(dist - 48.0, 0.0) * mix(0.0022, 0.0068, rainStrength));
        waterCol = mix(waterCol, skyP.fogCol, saturate(fogAmt * 0.75));
        #endif

        outColor0 = vec4(waterCol, 1.0);
        return;
    }

    // 工业玻璃 / 研究视窗 / 半透明全息块
    vec4 tex = texture(gtexture, texcoord) * glcolor;
    if (tex.a < 0.004) discard;

    vec3 albedoLin = toLinear(tex.rgb);
    vec3 n = normalize(worldNormal);
    float NdotL = max(dot(n, skyP.lightDir), 0.0);
    float NdotV = max(dot(n, viewDir), 0.001);

    vec3 lit = albedoLin * (skyP.ambientSky * lm.y * 0.85 + skyP.sunColor * NdotL * lm.y * 0.55 + vec3(1.0, 0.76, 0.48) * lm.x * lm.x * 0.95);
    float em = detectSenclyAccentEmissive(tex.rgb, lm.x, 0.95);
    lit += albedoLin * em * EMISSIVE_BOOST * 1.15;

    // 玻璃锐利 Fresnel 天空反射高光
    if (abs(blockId - 10003.0) < 0.5) {
        vec3 reflDir = reflect(rayDir, n);
        float f = schlickFresnel(NdotV, 0.06);
        vec3 hVec = normalize(skyP.lightDir + viewDir);
        float spec = pow(max(dot(n, hVec), 0.0), 96.0) * 1.8 * lm.y;
        #ifdef WORLD_OVERWORLD
        vec3 glassSky = evalAtmosphereSky(reflDir, skyP, rainStrength, false);
        #else
        vec3 glassSky = toLinear(fogColor) * 0.5;
        #endif
        lit = mix(lit, glassSky * 0.85 + skyP.sunColor * spec, f * 0.65);
        tex.a = saturate(tex.a + f * 0.30);
    }

    outColor0 = vec4(lit, tex.a);
}
