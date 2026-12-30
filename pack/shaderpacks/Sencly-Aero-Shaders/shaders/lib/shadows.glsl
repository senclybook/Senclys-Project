// 9-tap Vogel 圆盘软阴影 (PCF) + 半透明有色阴影采样

uniform sampler2DShadow shadowtex0;
uniform sampler2DShadow shadowtex1;
uniform sampler2D shadowcolor0;
uniform mat4 shadowModelView;
uniform mat4 shadowProjection;

vec3 sampleSoftShadow(vec3 feetPos, vec3 worldNormal, float NdotL, float dither) {
    float dist = length(feetPos);
    float edgeFade = smoothstep(shadowDistance * 0.78, shadowDistance * 0.98, dist);
    if (edgeFade >= 0.999) return vec3(1.0);

    // 随距离与坡度自适应法线偏移，彻底杜绝白瓷平面的阴影痤疮 (Shadow Acne)
    float slopeBias = mix(0.045, 0.14, 1.0 - saturate(NdotL));
    float distBias = 0.02 + dist * 0.0014;
    vec3 biasedPos = feetPos + worldNormal * (slopeBias + distBias);

    vec4 shadowClip = shadowProjection * (shadowModelView * vec4(biasedPos, 1.0));
    vec3 distorted = distortShadowPos(shadowClip.xyz / shadowClip.w);
    vec3 shadowUV = distorted * 0.5 + 0.5;

    if (shadowUV.x <= 0.002 || shadowUV.x >= 0.998 || shadowUV.y <= 0.002 || shadowUV.y >= 0.998 || shadowUV.z >= 0.999) {
        return vec3(1.0);
    }

    float texel = SHADOW_SOFTNESS / float(shadowMapResolution);
    float rot = dither * TAU;

    float visOpaque = 0.0;
    float visAll = 0.0;
    const int SAMPLES = 9;
    const float GOLDEN_ANGLE = 2.39996323;

    for (int i = 0; i < SAMPLES; i++) {
        float r = sqrt((float(i) + 0.5) / float(SAMPLES)) * texel * 2.4;
        float ang = float(i) * GOLDEN_ANGLE + rot;
        vec2 off = vec2(cos(ang), sin(ang)) * r;
        vec3 uv = vec3(shadowUV.xy + off, shadowUV.z - 0.00055);
        visOpaque += texture(shadowtex1, uv);
        visAll    += texture(shadowtex0, uv);
    }
    visOpaque /= float(SAMPLES);
    visAll    /= float(SAMPLES);

    // 彩色玻璃与水体半透明投影透色
    vec3 result = vec3(visAll);
    if (visOpaque > visAll + 0.01) {
        vec4 tint = texture(shadowcolor0, shadowUV.xy);
        vec3 colored = mix(vec3(1.0), toLinear(tint.rgb), tint.a * 0.85);
        result = mix(vec3(visAll), colored * visOpaque, saturate((visOpaque - visAll) * 1.4));
    }

    return mix(result, vec3(1.0), edgeFade);
}
