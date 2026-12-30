// HDR 泛光宽核垂直模糊 Pass 3
#include "/lib/settings.glsl"
#include "/lib/common.glsl"

uniform sampler2D colortex5;
uniform float viewHeight;

in vec2 texcoord;

/* RENDERTARGETS: 4 */
layout(location = 0) out vec4 outBloomV;

void main() {
    float dy = 1.0 / viewHeight;
    #if BLOOM_QUALITY >= 2
    const float w[6] = float[](0.180, 0.162, 0.122, 0.078, 0.040, 0.018);
    const float o[6] = float[](0.0, 2.2, 5.4, 9.8, 15.5, 22.5);
    vec3 sum = texture(colortex5, texcoord).rgb * w[0];
    for (int i = 1; i < 6; i++) {
        float off = o[i] * dy;
        sum += texture(colortex5, texcoord + vec2(0.0, off)).rgb * w[i];
        sum += texture(colortex5, texcoord - vec2(0.0, off)).rgb * w[i];
    }
    #else
    const float w[4] = float[](0.26, 0.20, 0.11, 0.06);
    const float o[4] = float[](0.0, 2.8, 7.2, 13.5);
    vec3 sum = texture(colortex5, texcoord).rgb * w[0];
    for (int i = 1; i < 4; i++) {
        float off = o[i] * dy;
        sum += texture(colortex5, texcoord + vec2(0.0, off)).rgb * w[i];
        sum += texture(colortex5, texcoord - vec2(0.0, off)).rgb * w[i];
    }
    #endif
    outBloomV = vec4(sum, 1.0);
}
