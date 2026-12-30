// 贴图天空片段着色器：
// - 主世界：仅写 colortex0，不污染 colortex3（防止 sky_aesthetics earth.json 的巨大日月/天空盒遮挡或抹除我们的环状气态巨星与深空星云；
//   我们的 SkyEvolutionRenderer 在 NeoForge AFTER_SKY 阶段经 gbuffers_textured 干净写入 colortex3！）
// - 深空 / 异星维度：同步写入 colortex3 以保留 SpaceSky / PlanetSky 全部天体与银河贴图
uniform sampler2D gtexture;

in vec2 texcoord;
in vec4 glcolor;

#if defined(WORLD_SPACE) || defined(WORLD_EXOPLANET)
/* RENDERTARGETS: 0,3 */
layout(location = 0) out vec4 outColor0;
layout(location = 1) out vec4 outSkyCel;
void main() {
    vec4 color = texture(gtexture, texcoord) * glcolor;
    if (color.a < 0.002 && max(color.r, max(color.g, color.b)) < 0.002) discard;
    outColor0 = color;
    outSkyCel = color;
}
#else
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 outColor0;
void main() {
    vec4 color = texture(gtexture, texcoord) * glcolor;
    if (color.a < 0.002 && max(color.r, max(color.g, color.b)) < 0.002) discard;
    outColor0 = color;
}
#endif
