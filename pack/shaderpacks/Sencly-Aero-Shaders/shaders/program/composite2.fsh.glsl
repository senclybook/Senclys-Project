// HDR 泛光宽核水平模糊 Pass 2
#include "/lib/settings.glsl"
#include "/lib/common.glsl"

uniform sampler2D colortex4;
uniform float viewWidth;

in vec2 texcoord;

/* RENDERTARGETS: 5 */
layout(location = 0) out vec4 outBloomH;

void main() {
    float dx = 1.0 / viewWidth;
    #if BLOOM_QUALITY >= 2
    const float w[6] = float[](0.180, 0.162, 0.122, 0.078, 0.040, 0.018);
    const float o[6] = float[](0.0, 2.2, 5.4, 9.8, 15.5, 22.5);
    vec3 sum = texture(colortex4, texcoord).rgb * w[0];
    for (int i = 1; i < 6; i++) {
        float off = o[i] * dx;
        sum += texture(colortex4, texcoord + vec2(off, 0.0)).rgb * w[i];
        sum += texture(colortex4, texcoord - vec2(off, 0.0)).rgb * w[i];
    }
    #else
    const float w[4] = float[](0.26, 0.20, 0.11, 0.06);
    const float o[4] = float[](0.0, 2.8, 7.2, 13.5);
    vec3 sum = texture(colortex4, texcoord).rgb * w[0];
    for (int i = 1; i < 4; i++) {
        float off = o[i] * dx;
        sum += texture(colortex4, texcoord + vec2(off, 0.0)).rgb * w[i];
        sum += texture(colortex4, texcoord - vec2(off, 0.0)).rgb * w[i];
    }
    #endif
    outBloomH = vec4(sum, 1.0);
}
