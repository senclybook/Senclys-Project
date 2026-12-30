// 通用纯色几何片段着色器：
// - 主世界：同步输出 colortex0/1/2/3（仅在 AFTER_SKY 天空像素处经 colortex3 保留天穹演进轨道环/太阳帆/戴森弧/星际极光；
//   sky_aesthetics 的天空底色/虚空面走 gbuffers_skybasic，绝不进入本着色器；世界内实体/线框/导线深度 < 0.9999，走免阴影直通）
// - 深空 / 异星维度：同步写入 colortex3 以完整保留 SpaceSky 与 PlanetSky 自定义天空
in vec4 glcolor;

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
