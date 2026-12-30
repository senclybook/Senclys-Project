// 信标与能量光束片段着色器：输出高动态范围自发光，自然触发柔和科幻泛光
#include "/lib/settings.glsl"
#include "/lib/common.glsl"

uniform sampler2D gtexture;

in vec2 texcoord;
in vec4 glcolor;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 outColor0;

void main() {
    vec4 color = texture(gtexture, texcoord) * glcolor;
    if (color.a < 0.01) discard;
    vec3 hdr = toLinear(color.rgb) * (1.85 * EMISSIVE_BOOST);
    outColor0 = vec4(hdr, color.a);
}
