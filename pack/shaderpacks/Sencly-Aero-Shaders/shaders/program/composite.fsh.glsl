// 主合成阶段 (Sencly-Aero-Shaders 2.0)：
// 水下清澈青蓝深度雾 + 岩浆热雾 + 18 步 IGN 抖动屏幕空间径向体积光束（耶稣光 / Godrays）
/*
const int colortex0Format = RGBA16F;
const int colortex1Format = RGBA16F;
const int colortex2Format = RGBA8;
const int colortex3Format = RGBA16F;
const int colortex4Format = RGBA16F;
const int colortex5Format = RGBA16F;
const int colortex6Format = RGBA16F;
*/
const bool colortex3Clear = true;
const vec4 colortex3ClearColor = vec4(0.0, 0.0, 0.0, 0.0);

#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/atmosphere.glsl"

uniform sampler2D colortex0;
uniform sampler2D depthtex0;

uniform vec3 sunPosition;
uniform vec3 moonPosition;
uniform mat4 gbufferModelViewInverse;
uniform mat4 gbufferProjection;
uniform mat4 gbufferProjectionInverse;
uniform float rainStrength;
uniform int isEyeInWater;

in vec2 texcoord;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 outColor0;

void main() {
    vec3 color = texture(colortex0, texcoord).rgb;
    float depth = texture(depthtex0, texcoord).r;

    if (isEyeInWater == 1) {
        vec4 ndc = vec4(texcoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
        vec4 v = gbufferProjectionInverse * ndc;
        float dist = length(v.xyz / v.w);
        float uwFog = 1.0 - exp(-dist * 0.055);
        vec3 uwCol = vec3(0.035, 0.165, 0.245);
        color = mix(color, uwCol, saturate(uwFog * 0.88));
    } else if (isEyeInWater == 2) {
        color = mix(color, vec3(0.85, 0.22, 0.04), 0.72);
    }

    #if defined(WORLD_OVERWORLD) && defined(GODRAYS_ENABLED)
    // 18 步 IGN 抖动径向体积光束（穿过太空电梯桁架、奇点校准环与峡谷时投射细腻丁达尔光束）
    if (isEyeInWater == 0 && rainStrength < 0.90) {
        vec3 worldSun  = normalize(mat3(gbufferModelViewInverse) * sunPosition);
        vec3 worldMoon = normalize(mat3(gbufferModelViewInverse) * moonPosition);

        bool isDay = worldSun.y > -0.05;
        vec3 lightViewPos = isDay ? sunPosition : moonPosition;
        vec3 lightViewDir = normalize(lightViewPos);

        float elevVis = isDay
            ? smoothstep(-0.05, 0.08, worldSun.y)
            : smoothstep(0.04, 0.24, worldMoon.y) * smoothstep(0.02, -0.14, worldSun.y) * 0.36;

        // 相机朝向平滑衰减（太阳转到背后时柔和淡出，杜绝突兀跳变）
        float camDot = -lightViewDir.z;
        float facingFade = smoothstep(0.10, 0.65, camDot);

        if (elevVis > 0.005 && facingFade > 0.005) {
            vec4 lightClip = gbufferProjection * vec4(lightViewPos, 1.0);
            if (lightClip.w > 0.001) {
                vec2 lightUV = (lightClip.xy / lightClip.w) * 0.5 + 0.5;

                // 3D 视锥角衰减：与屏幕宽高比和 FOV 无关的纯圆锥前向散射包络
                vec4 pixViewH = gbufferProjectionInverse * vec4(texcoord * 2.0 - 1.0, 1.0, 1.0);
                vec3 pixViewDir = normalize(pixViewH.xyz / pixViewH.w);
                float rayDot = max(dot(pixViewDir, lightViewDir), 0.0);
                float coneFalloff = pow(rayDot, 5.5) * 0.72 + pow(rayDot, 18.0) * 0.45;

                if (coneFalloff > 0.002) {
                    vec2 rayVec = lightUV - texcoord;
                    float rayLen = length(rayVec);
                    vec2 maxDelta = rayVec * min(1.0, 0.68 / max(rayLen, 1e-4));

                    const int GODRAY_SAMPLES = 18;
                    float dither = ign(gl_FragCoord.xy);
                    vec2 stepUV = maxDelta / float(GODRAY_SAMPLES);
                    vec2 sampleUV = texcoord + stepUV * dither;

                    float illumDecay = 1.0;
                    float scatter = 0.0;
                    float weightSum = 0.0;

                    for (int i = 0; i < GODRAY_SAMPLES; i++) {
                        if (sampleUV.x > 0.001 && sampleUV.x < 0.999 && sampleUV.y > 0.001 && sampleUV.y < 0.999) {
                            float sDepth = texture(depthtex0, sampleUV).r;
                            float isSky = step(0.9999, sDepth);
                            vec2 borderD = min(sampleUV, 1.0 - sampleUV);
                            float borderFade = smoothstep(0.0, 0.05, min(borderD.x, borderD.y));
                            scatter += isSky * illumDecay * borderFade;
                        }
                        weightSum += illumDecay;
                        illumDecay *= 0.935;
                        sampleUV += stepUV;
                    }
                    scatter /= max(weightSum, 1e-4);

                    // 日出日落呈现温暖琥珀金光柱，白日呈现洁净银蔚蓝高空空气光束，夜间呈现淡雅月光丝缕
                    float duskFactor = exp(-pow((worldSun.y - 0.025) / 0.145, 2.0)) * (1.0 - rainStrength * 0.72);
                    vec3 dayBeam  = vec3(0.84, 0.93, 1.00);
                    vec3 duskBeam = vec3(1.00, 0.60, 0.26);
                    vec3 moonBeam = vec3(0.54, 0.72, 1.00);
                    vec3 shaftCol = isDay ? mix(dayBeam, duskBeam, duskFactor * 0.90) : moonBeam;

                    // 纯天空像素适度衰减，避免叠加在物理太阳日冕上过曝泛白
                    float skyDamp = mix(1.0, 0.38, step(0.9999, depth));
                    float weatherVis = 1.0 - rainStrength * 0.86;
                    float power = GODRAYS_STRENGTH * (isDay ? (0.24 + duskFactor * 0.50) : 0.30);

                    vec3 godray = shaftCol * (scatter * coneFalloff * facingFade * elevVis * weatherVis * skyDamp * power);
                    // 软膝压缩保证永远克制高级、绝不刺眼洗白画面
                    godray = godray / (vec3(1.0) + godray * 1.65);
                    color += godray;
                }
            }
        }
    }
    #endif

    outColor0 = vec4(max(color, vec3(0.0)), 1.0);
}
