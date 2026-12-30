// 贴图几何片段着色器：
// - 在 deferred 之前执行时（NeoForge AFTER_SKY），完整捕获 SkyEvolutionRenderer 星云/环状巨星/光环到 colortex3
// - 在 deferred 之后执行时（粒子/天气），正常绘制到 colortex0 并带柔和光照
#include "/lib/settings.glsl"
#include "/lib/common.glsl"

uniform sampler2D gtexture;
uniform sampler2D lightmap;

in vec2 texcoord;
in vec2 lmcoord;
in vec4 glcolor;

#ifdef PASS_TEXTURED_LIT
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 outColor0;
void main() {
    vec4 color = texture(gtexture, texcoord) * glcolor;
    if (color.a < 0.005) discard;
    vec3 lm = texture(lightmap, clamp(lmcoord, 0.03125, 0.96875)).rgb;
    vec3 lin = toLinear(color.rgb) * toLinear(lm) * 1.12;
    outColor0 = vec4(lin, color.a);
}
#else
/* RENDERTARGETS: 0,3 */
layout(location = 0) out vec4 outColor0;
layout(location = 1) out vec4 outSkyCel;
void main() {
    vec4 color = texture(gtexture, texcoord) * glcolor;
    if (color.a < 0.002 && max(color.r, max(color.g, color.b)) < 0.002) discard;
    outColor0 = color;
    outSkyCel = color;
}
#endif
