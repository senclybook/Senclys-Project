// 天空基础片段着色器：
// - 主世界：不写入 colortex3，让物理大气与 3D 体积云接管原版蓝天，同时给 SkyEvolutionRenderer 留白
// - 深空 / 异星维度：完整保留 SpaceSky / PlanetSky 原始颜色到 colortex0 与 colortex3
in vec4 glcolor;

#if defined(WORLD_SPACE) || defined(WORLD_EXOPLANET)
/* RENDERTARGETS: 0,3 */
layout(location = 0) out vec4 outColor0;
layout(location = 1) out vec4 outSkyCel;
void main() {
    outColor0 = glcolor;
    outSkyCel = glcolor;
}
#else
/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 outColor0;
void main() {
    outColor0 = glcolor;
}
#endif
