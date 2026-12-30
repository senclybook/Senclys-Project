// 主合成阶段：水下清澈青蓝深度雾 + 岩浆热雾 + 轻柔高空太阳丁达尔微晕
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

    #ifdef WORLD_OVERWORLD
    // 克制的太阳大气丁达尔微晕（面向太阳掠过巨构剪影时浮现淡淡暖光晕）
    if (isEyeInWater == 0 && rainStrength < 0.85) {
        vec3 worldSun = normalize(mat3(gbufferModelViewInverse) * sunPosition);
        float sunVis = smoothstep(-0.02, 0.14, worldSun.y) * (1.0 - rainStrength * 0.85);
        if (sunVis > 0.02) {
            vec4 sunClip = gbufferProjection * vec4(sunPosition, 1.0);
            if (sunClip.w > 0.0) {
                vec2 sunUV = (sunClip.xy / sunClip.w) * 0.5 + 0.5;
                vec2 delta = texcoord - sunUV;
                float distToSun = length(delta);
                if (distToSun < 0.48) {
                    float shaft = 0.0;
                    for (int i = 1; i <= 6; i++) {
                        vec2 suv = mix(texcoord, sunUV, float(i) / 7.0);
                        if (suv.x > 0.0 && suv.x < 1.0 && suv.y > 0.0 && suv.y < 1.0) {
                            shaft += step(0.9995, texture(depthtex0, suv).r);
                        }
                    }
                    shaft /= 6.0;
                    float falloff = pow(saturate(1.0 - distToSun / 0.48), 3.0);
                    float dusk = exp(-pow((worldSun.y - 0.02) / 0.15, 2.0));
                    vec3 rayCol = mix(vec3(1.0, 0.94, 0.84), vec3(1.0, 0.56, 0.26), dusk * 0.85);
                    color += rayCol * shaft * falloff * sunVis * (0.10 + dusk * 0.16);
                }
            }
        }
    }
    #endif

    outColor0 = vec4(max(color, vec3(0.0)), 1.0);
}
