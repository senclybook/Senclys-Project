// 半透明实体与能量护盾/星舰玻璃座舱片段着色器（deferred 之后执行，直接输出线性 HDR）
#include "/lib/settings.glsl"
#include "/lib/common.glsl"
#include "/lib/atmosphere.glsl"

uniform sampler2D gtexture;
uniform vec4 entityColor;
uniform vec3 sunPosition;
uniform vec3 moonPosition;
uniform mat4 gbufferModelViewInverse;
uniform float rainStrength;

in vec2 texcoord;
in vec2 lmcoord;
in vec4 glcolor;
in vec3 viewNormal;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 outColor0;

void main() {
    vec4 tex = texture(gtexture, texcoord) * glcolor;
    tex.rgb = mix(tex.rgb, entityColor.rgb, entityColor.a);
    if (tex.a < 0.004) discard;

    vec2 lm = saturate((lmcoord - vec2(0.03125)) / 0.9375);
    vec3 worldSun  = normalize(mat3(gbufferModelViewInverse) * sunPosition);
    vec3 worldMoon = normalize(mat3(gbufferModelViewInverse) * moonPosition);
    SkyPalette p = computeSkyPalette(worldSun, worldMoon, rainStrength);

    vec3 wNorm = normalize(mat3(gbufferModelViewInverse) * viewNormal);
    float NdotL = max(dot(wNorm, p.lightDir), 0.0);
    vec3 albedo = toLinear(tex.rgb);

    float fullbright = smoothstep(0.90, 0.97, lm.x) * smoothstep(0.90, 0.97, lm.y);
    vec3 lit = albedo * (p.ambientSky * (0.35 + 0.65 * lm.y) + p.sunColor * NdotL * lm.y * 0.65 + vec3(1.0, 0.78, 0.52) * lm.x * lm.x);
    lit = mix(lit, albedo * (1.25 * EMISSIVE_BOOST), fullbright);

    outColor0 = vec4(lit, tex.a);
}
