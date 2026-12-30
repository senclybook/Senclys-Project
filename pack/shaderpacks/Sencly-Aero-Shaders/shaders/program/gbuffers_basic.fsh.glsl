// 通用纯色几何片段着色器：
// - 主世界：仅输出 colortex0/1/2（matId=0.0 保护轨道环/戴森弧/电力导线/全息蓝图免阴影直通），
//   绝不写入 colortex3，避免 sky_aesthetics 的天空底色/虚空面覆盖环状气态巨星与深空星云！
// - 深空 / 异星维度：同步写入 colortex3 以完整保留 SpaceSky 与 PlanetSky 自定义天空
in vec4 glcolor;

#if defined(WORLD_SPACE) || defined(WORLD_EXOPLANET)
/* RENDERTARGETS: 0,1,2,3 */
layout(location = 0) out vec4 outColor0;
layout(location = 1) out vec4 outNormalMat;
layout(location = 2) out vec4 outLightMat;
layout(location = 3) out vec4 outSkyCel;

void main() {
    if (glcolor.a < 0.003) discard;
    outColor0 = glcolor;
    outNormalMat = vec4(0.5, 0.5, 1.0, 0.0);
    outLightMat = vec4(1.0, 1.0, 0.92, 1.0);
    outSkyCel = glcolor;
}
#else
/* RENDERTARGETS: 0,1,2 */
layout(location = 0) out vec4 outColor0;
layout(location = 1) out vec4 outNormalMat;
layout(location = 2) out vec4 outLightMat;

void main() {
    if (glcolor.a < 0.003) discard;
    outColor0 = glcolor;
    outNormalMat = vec4(0.5, 0.5, 1.0, 0.0);
    outLightMat = vec4(1.0, 1.0, 0.92, 1.0);
}
#endif
