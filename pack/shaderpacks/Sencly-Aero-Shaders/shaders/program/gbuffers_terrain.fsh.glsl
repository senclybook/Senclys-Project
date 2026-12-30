// 地形 / 方块实体 / 实体 / 手持物 通用 GBuffer 片段着色器
#include "/lib/settings.glsl"
#include "/lib/common.glsl"

uniform sampler2D gtexture;
uniform float alphaTestRef;
#ifdef PASS_ENTITY
uniform vec4 entityColor;
#endif

in vec2 texcoord;
in vec2 lmcoord;
in vec4 glcolor;
in vec3 viewNormal;
in float matId;

/* RENDERTARGETS: 0,1,2 */
layout(location = 0) out vec4 outColor0;
layout(location = 1) out vec4 outNormalMat;
layout(location = 2) out vec4 outLightMat;

void main() {
    vec4 tex = texture(gtexture, texcoord);

    #if !defined(PASS_ENTITY) && !defined(PASS_BLOCK_ENTITY) && !defined(PASS_HAND)
    // separateAo = true：地形顶点 alpha 为原版环境光遮蔽 (AO)
    vec3 albedo = tex.rgb * glcolor.rgb;
    float alpha = tex.a;
    float ao = saturate(glcolor.a);
    #else
    vec3 albedo = tex.rgb * glcolor.rgb;
    float alpha = tex.a * glcolor.a;
    float ao = 1.0;
    #endif

    #ifdef PASS_ENTITY
    albedo = mix(albedo, entityColor.rgb, entityColor.a);
    #endif

    if (alpha < max(alphaTestRef, 0.004)) discard;

    vec2 lm = saturate((lmcoord - vec2(0.03125)) / 0.9375);
    float emissive = detectSenclyAccentEmissive(albedo, lm.x, matId);

    #if defined(PASS_BLOCK_ENTITY) || defined(PASS_ENTITY)
    // 识别 FULL_BRIGHT 巨构能量轨 / 奇点环吸积盘 / 人造恒星 / 矩阵核心 / 星舰尾焰
    if (lm.x > 0.92 && lm.y > 0.92) {
        float maxC = max(albedo.r, max(albedo.g, albedo.b));
        float minC = min(albedo.r, min(albedo.g, albedo.b));
        float sat = (maxC > 0.01) ? (maxC - minC) / maxC : 0.0;
        if (sat > 0.25 || maxC > 0.88) {
            emissive = max(emissive, clamp(0.55 + sat * 0.45, 0.0, 1.0));
        }
    }
    #endif

    outColor0 = vec4(albedo, alpha);
    outNormalMat = vec4(encodeNormal(viewNormal), matId);
    outLightMat = vec4(lm.x, lm.y, emissive, ao);
}
