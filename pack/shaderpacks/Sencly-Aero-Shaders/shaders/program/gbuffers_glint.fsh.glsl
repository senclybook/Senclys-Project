// 附魔光泽与生物夜光眼通用片段着色器（直接写入线性 HDR colortex0）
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
    outColor0 = vec4(toLinear(color.rgb) * 1.45, color.a);
}
