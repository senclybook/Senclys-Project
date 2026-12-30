// 水体与半透明玻璃/全息片段着色器 (Sencly-Aero-Shaders 2.0)
// 特性：20 步视空间 SSR + 4 步二分精修 + IGN 抖动去条纹 + 浅水双层动态焦散 + 雨滴同心涟漪 + 外星水体反射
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
uniform mat4 gbufferModelView;
uniform mat4 gbufferModelViewInverse;
uniform mat4 gbufferProjection;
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

vec3 viewToScreen(vec3 vPos) {
    vec4 clip = gbufferProjection * vec4(vPos, 1.0);
    return (clip.xyz / max(clip.w, 1e-5)) * 0.5 + 0.5;
}

#ifdef WATER_SSR
// 20 步视空间屏幕空间反射 (SSR) 光线步进 + 4 步二分精修
// 采样已光照延迟 HDR 缓冲 colortex6，带深度厚度剔除、手持物保护、水平面防误撞与柔和屏幕边界渐隐
vec4 traceWaterSSR(vec3 startViewPos, vec3 viewN, vec3 viewReflDir, vec3 waterWorldPos, float dither) {
    // 反射射线强指向相机后方时平滑退出
    float dirFade = smoothstep(0.22, -0.10, viewReflDir.z);
    if (dirFade <= 0.005) return vec4(0.0);

    vec3 origin = startViewPos + viewN * (0.05 + 0.002 * abs(startViewPos.z));
    float stepSize = max(0.28, abs(startViewPos.z) * 0.025);

    vec3 prevPos = origin;
    vec3 curPos = origin + viewReflDir * (stepSize * (0.15 + 0.85 * dither));

    bool hit = false;
    vec3 hitLo = prevPos;
    vec3 hitHi = curPos;
    float hitStepSize = stepSize;

    for (int i = 0; i < 20; i++) {
        if (curPos.z >= -0.12) break;
        vec3 scr = viewToScreen(curPos);
        if (scr.x <= 0.001 || scr.x >= 0.999 || scr.y <= 0.001 || scr.y >= 0.999 || scr.z <= 0.0 || scr.z >= 1.0) {
            break;
        }

        float sceneDepth = texture(depthtex1, scr.xy).r;
        // 跳过天空与第一人称手部深度，避免天空噪点或手持工具拖影倒映进水面
        if (sceneDepth < 0.9999 && sceneDepth >= 0.56) {
            float sceneZ = screenToView(scr.xy, sceneDepth).z;
            float diff = sceneZ - curPos.z; // 视空间 Z 为负：diff > 0 表示射线已穿过物体表面
            float thickness = max(stepSize * 1.80, 0.60 + abs(curPos.z) * 0.055);
            if (diff > 0.0 && diff < thickness) {
                hit = true;
                hitLo = prevPos;
                hitHi = curPos;
                hitStepSize = stepSize;
                break;
            }
        }

        prevPos = curPos;
        stepSize *= 1.24;
        curPos += viewReflDir * stepSize;
    }

    if (!hit) return vec4(0.0);

    // 4 步二分精修锁定精确交点，彻底根除步进分层与锯齿阶梯
    for (int b = 0; b < 4; b++) {
        vec3 mid = 0.5 * (hitLo + hitHi);
        if (mid.z >= -0.08) {
            hitLo = mid;
            continue;
        }
        vec3 mScr = viewToScreen(mid);
        if (mScr.x <= 0.001 || mScr.x >= 0.999 || mScr.y <= 0.001 || mScr.y >= 0.999) {
            hitLo = mid;
            continue;
        }
        float mDepth = texture(depthtex1, mScr.xy).r;
        if (mDepth < 0.9999 && mDepth >= 0.56) {
            float mZ = screenToView(mScr.xy, mDepth).z;
            if (mid.z < mZ) {
                hitHi = mid;
            } else {
                hitLo = mid;
            }
        } else {
            hitLo = mid;
        }
    }

    vec3 hitScr = viewToScreen(hitHi);
    if (hitScr.x <= 0.001 || hitScr.x >= 0.999 || hitScr.y <= 0.001 || hitScr.y >= 0.999) {
        return vec4(0.0);
    }

    float finalDepth = texture(depthtex1, hitScr.xy).r;
    if (finalDepth >= 0.9999 || finalDepth < 0.56) return vec4(0.0);

    vec3 hitViewSurface = screenToView(hitScr.xy, finalDepth);
    float finalErr = abs(hitViewSurface.z - hitHi.z);
    float maxErr = max(hitStepSize * 1.30, 0.72 + abs(hitHi.z) * 0.048);
    if (finalErr > maxErr) return vec4(0.0);

    // 防止水下地形误触发水面反射：有效反射目标应位于水面高度附近或上方
    vec3 hitWorldPos = (gbufferModelViewInverse * vec4(hitViewSurface, 1.0)).xyz + cameraPosition;
    if (hitWorldPos.y < waterWorldPos.y - 0.35) return vec4(0.0);

    vec2 edgeDist = min(hitScr.xy, 1.0 - hitScr.xy);
    float edgeFade = smoothstep(0.0, 0.09, edgeDist.x) * smoothstep(0.0, 0.14, edgeDist.y);
    float errFade = 1.0 - smoothstep(maxErr * 0.55, maxErr, finalErr);
    float weight = saturate(edgeFade * dirFade * errFade);

    vec3 hitColor = texture(colortex6, clamp(hitScr.xy, vec2(0.001), vec2(0.999))).rgb;
    return vec4(max(hitColor, vec3(0.0)), weight);
}
#endif

void main() {
    vec2 screenUV = gl_FragCoord.xy / vec2(viewWidth, viewHeight);
    vec2 lm = saturate((lmcoord - vec2(0.03125)) / 0.9375);

    vec3 worldSun  = normalize(mat3(gbufferModelViewInverse) * sunPosition);
    vec3 worldMoon = normalize(mat3(gbufferModelViewInverse) * moonPosition);
    SkyPalette skyP = computeSkyPalette(worldSun, worldMoon, rainStrength);
    #ifdef WORLD_EXOPLANET
    ExoBiomeProfile exo = analyzeExoAtmosphere(fogColor);
    #endif

    vec3 feetPos = worldPos - cameraPosition;
    float dist = length(feetPos);
    vec3 viewDir = normalize(-feetPos); // 从水面指向相机
    vec3 rayDir  = -viewDir;

    bool isWater = abs(blockId - 10001.0) < 0.5;

    if (isWater) {
        vec3 geomN = normalize(worldNormal);
        #ifdef WORLD_OVERWORLD
        float rainExposure = rainStrength * smoothstep(0.65, 0.95, lm.y);
        #else
        float rainExposure = 0.0;
        #endif
        vec3 n = computeWaterNormal(worldPos, geomN, frameTimeCounter, rainExposure, dist);
        float NdotV = max(dot(n, viewDir), 0.001);
        float fresnel = schlickFresnel(NdotV, 0.045);
        float dither = ign(gl_FragCoord.xy);

        // 计算真实水深用于青蓝透明吸收与浅水焦散
        float behindDepth = texture(depthtex1, screenUV).r;
        vec3 behindView = screenToView(screenUV, behindDepth);
        float waterThickness = max(length(behindView) - length(viewPos), 0.0);

        // 1. 反射回退基底：主世界物理天空 + 快速体积云 / 外星生态感知天空梯度 / 其他维度雾色
        vec3 reflDir = reflect(rayDir, n);
        reflDir.y = max(reflDir.y, 0.01);
        #ifdef WORLD_OVERWORLD
        vec3 skyFallback = evalAtmosphereSky(reflDir, skyP, rainStrength, false);
        #ifdef WATER_CLOUDS
        vec4 reflCloud = renderVolumetricClouds(cameraPosition, reflDir, skyP, frameTimeCounter, rainStrength, dither, true);
        skyFallback = skyFallback * reflCloud.a + reflCloud.rgb;
        #endif
        skyFallback *= (0.25 + 0.75 * lm.y);
        #elif defined(WORLD_EXOPLANET)
        vec3 exoZenith = exo.fogLin * 0.34 + exo.accentTint * (0.22 * exo.atmStrength);
        vec3 skyFallback = mix(exo.fogLin * 1.06, exoZenith, pow(saturate(reflDir.y), 0.62));
        float exoSunLobe = pow(max(dot(reflDir, skyP.lightDir), 0.0), 14.0) * exo.atmStrength;
        skyFallback += exo.accentTint * exoSunLobe * 0.38;
        skyFallback *= (0.22 + 0.78 * lm.y);
        #else
        vec3 skyFallback = toLinear(fogColor) * 0.65 * (0.25 + 0.75 * lm.y);
        #endif

        // 2. 屏幕空间反射 (SSR)：将 360 格太空电梯、奇点校准环与白橙发光厂房清晰映入冷却水渠与海面
        vec3 reflCol = skyFallback;
        #ifdef WATER_SSR
        vec3 ssrWorldN = normalize(mix(geomN, n, 0.58));
        vec3 ssrWorldRefl = reflect(rayDir, ssrWorldN);
        if (ssrWorldRefl.y > -0.04) {
            vec3 viewN = normalize(mat3(gbufferModelView) * ssrWorldN);
            vec3 viewRefl = normalize(mat3(gbufferModelView) * ssrWorldRefl);
            vec4 ssr = traceWaterSSR(viewPos, viewN, viewRefl, worldPos, dither);
            reflCol = mix(reflCol, ssr.rgb, ssr.a * 0.92);
        }
        #endif

        // 3. 锐利太阳/恒星水面高光（微浪闪光）
        vec3 hVec = normalize(skyP.lightDir + viewDir);
        float spec = pow(max(dot(n, hVec), 0.0), 220.0) * 3.8 * lm.y * (1.0 - rainStrength * 0.80);
        #ifdef WORLD_EXOPLANET
        vec3 exoSpecCol = mix(vec3(1.0, 0.97, 0.92), exo.accentTint * 1.45, 0.35) * mix(0.45, 2.25, skyP.dayFactor);
        reflCol += exoSpecCol * spec;
        #else
        reflCol += skyP.sunColor * spec;
        #endif

        // 4. 透射折射水底色 + 浅水动态双层焦散 + 清澈 Beer 吸收
        vec3 bgLinear = texture(colortex6, screenUV).rgb;
        #ifdef WATER_CAUSTICS
        if (behindDepth < 0.9999 && geomN.y > 0.20) {
            vec3 seabedWorldPos = (gbufferModelViewInverse * vec4(behindView, 1.0)).xyz + cameraPosition;
            #ifdef WORLD_EXOPLANET
            float cDay = max(skyP.dayFactor, exo.atmStrength * 0.75);
            float caustics = evalWaterCaustics(seabedWorldPos, skyP.lightDir, frameTimeCounter, waterThickness, lm.y, cDay, 0.0);
            vec3 causticTint = mix(vec3(0.76, 0.95, 1.0), exo.accentTint * 1.35, 0.45);
            #else
            float caustics = evalWaterCaustics(seabedWorldPos, skyP.lightDir, frameTimeCounter, waterThickness, lm.y, skyP.dayFactor, rainStrength);
            vec3 causticTint = mix(vec3(0.74, 0.96, 1.0), normalize(skyP.sunColor + vec3(0.01)), 0.50);
            #endif
            bgLinear += (bgLinear * 0.72 + vec3(0.032)) * causticTint * caustics;
        }
        #endif

        #ifdef WORLD_EXOPLANET
        vec3 exoDeepBase = mix(vec3(0.018, 0.068, 0.115), vec3(0.038, 0.155, 0.220), exo.coolWeight);
        exoDeepBase = mix(exoDeepBase, vec3(0.085, 0.048, 0.035), exo.warmWeight * 0.72);
        exoDeepBase = mix(exoDeepBase, vec3(0.048, 0.185, 0.215), exo.paleWeight * 0.55);
        vec3 deepWaterCol = exoDeepBase * mix(0.28, 1.0, skyP.dayFactor) * (0.25 + 0.75 * lm.y);
        vec3 absCoeff = mix(vec3(0.28, 0.11, 0.065), vec3(0.14, 0.18, 0.24), exo.warmWeight * 0.65);
        #else
        vec3 deepWaterCol = mix(vec3(0.015, 0.065, 0.11), vec3(0.035, 0.175, 0.265), skyP.dayFactor) * (0.25 + 0.75 * lm.y);
        vec3 absCoeff = vec3(0.28, 0.11, 0.065);
        #endif

        vec3 absorption = exp(-absCoeff * min(waterThickness, 24.0));
        vec3 refracted = mix(deepWaterCol, bgLinear * absorption, saturate(exp(-waterThickness * 0.075)));

        vec3 waterCol = mix(refracted, reflCol, saturate(fresnel * 1.15));

        #ifdef WORLD_OVERWORLD
        float fogAmt = 1.0 - exp(-max(dist - 48.0, 0.0) * mix(0.0022, 0.0068, rainStrength));
        waterCol = mix(waterCol, skyP.fogCol, saturate(fogAmt * 0.75));
        #elif defined(WORLD_EXOPLANET)
        float fogAmt = 1.0 - exp(-max(dist - 64.0, 0.0) * mix(0.0014, 0.0024, exo.warmWeight));
        waterCol = mix(waterCol, exo.fogLin * 0.94, saturate(fogAmt * 0.68));
        #endif

        outColor0 = vec4(max(waterCol, vec3(0.0)), 1.0);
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
        #elif defined(WORLD_EXOPLANET)
        vec3 glassSky = mix(exo.fogLin, exo.accentTint * 0.65, saturate(reflDir.y));
        #else
        vec3 glassSky = toLinear(fogColor) * 0.5;
        #endif
        lit = mix(lit, glassSky * 0.85 + skyP.sunColor * spec, f * 0.65);
        tex.a = saturate(tex.a + f * 0.30);
    }

    outColor0 = vec4(lit, tex.a);
}
