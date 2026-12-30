// 选择性 HDR 泛光亮度提取 Pass 1：平滑软膝阈值，确保暖瓷白墙体纯净锐利，仅能源核心/灯带/恒星触发科幻泛光
#include "/lib/settings.glsl"
#include "/lib/common.glsl"

uniform sampler2D colortex0;
uniform float viewWidth;
uniform float viewHeight;

in vec2 texcoord;

/* RENDERTARGETS: 4 */
layout(location = 0) out vec4 outBloom;

vec3 softThreshold(vec3 c) {
    float br = max(c.r, max(c.g, c.b));
    float knee = 0.42;
    float soft = clamp(br - BLOOM_THRESHOLD + knee, 0.0, 2.0 * knee);
    soft = (soft * soft) / (4.0 * knee + 1e-4);
    float contrib = max(soft, br - BLOOM_THRESHOLD) / max(br, 1e-4);
    return min(c * contrib, vec3(4.5));
}

void main() {
    vec2 px = 1.0 / vec2(viewWidth, viewHeight);
    // 4-tap 方框抗闪烁降噪提取，防止细小高光像素闪烁
    vec3 s0 = softThreshold(texture(colortex0, texcoord + px * vec2(-0.75, -0.75)).rgb);
    vec3 s1 = softThreshold(texture(colortex0, texcoord + px * vec2( 0.75, -0.75)).rgb);
    vec3 s2 = softThreshold(texture(colortex0, texcoord + px * vec2(-0.75,  0.75)).rgb);
    vec3 s3 = softThreshold(texture(colortex0, texcoord + px * vec2( 0.75,  0.75)).rgb);
    outBloom = vec4((s0 + s1 + s2 + s3) * 0.25, 1.0);
}
