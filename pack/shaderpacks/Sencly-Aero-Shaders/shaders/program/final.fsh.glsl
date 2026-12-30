// 最终输出阶段：选择性 HDR 泛光合成 + 天书工程航天洁净电影色调映射 (ACES-Aero) + 去色带抖动
#include "/lib/settings.glsl"
#include "/lib/common.glsl"

uniform sampler2D colortex0;
uniform sampler2D colortex4;

in vec2 texcoord;

layout(location = 0) out vec4 outFinal;

// 天书工程定制电影级色调映射：
// - 保留纯正通透的暖瓷白高光（不发灰、不偏黄）
// - 保持等离子青与安全橙高饱和度不发白洗淡
// - 暗部平滑延展不死黑
vec3 tonemapAero(vec3 x) {
    // 轻微中性化防止 ACES 强过曝偏黄，同时保留丰富对比
    const float a = 2.51;
    const float b = 0.03;
    const float c = 2.43;
    const float d = 0.59;
    const float e = 0.14;
    vec3 mapped = saturate((x * (a * x + b)) / (x * (c * x + d) + e));
    // 高亮区向洁净中性白平滑过渡，保护 #F2F4F7 暖瓷白与雪白云顶
    float peak = max(x.r, max(x.g, x.b));
    float desat = smoothstep(2.2, 7.5, peak) * 0.25;
    mapped = mix(mapped, vec3(luma(mapped)), desat);
    return mapped;
}

void main() {
    vec3 hdr   = texture(colortex0, texcoord).rgb;
    vec3 bloom = texture(colortex4, texcoord).rgb;

    vec3 color = hdr + bloom * BLOOM_STRENGTH;
    color *= EXPOSURE;

    // 航天电影色调映射
    color = tonemapAero(color);

    // 适度鲜活度微调
    float y = luma(color);
    color = saturate(mix(vec3(y), color, SATURATION));

    // 转换至 sRGB 并叠加极微弱三角抖动，彻底消除蓝天与云层梯度色带
    color = toSRGB(color);
    float d = (ign(gl_FragCoord.xy) - 0.5) / 255.0;
    color = saturate(color + vec3(d));

    outFinal = vec4(color, 1.0);
}
