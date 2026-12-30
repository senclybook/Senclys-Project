// 通用数学、色彩空间、抖动噪声与空间坐标变换工具

const float PI = 3.14159265359;
const float TAU = 6.28318530718;

float saturate(float x) { return clamp(x, 0.0, 1.0); }
vec2 saturate(vec2 x) { return clamp(x, 0.0, 1.0); }
vec3 saturate(vec3 x) { return clamp(x, 0.0, 1.0); }

vec3 toLinear(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

vec3 toSRGB(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(1.0 / 2.2));
}

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

// Interleaved Gradient Noise (Jorge Jimenez) — 极低噪点、零条纹的屏幕抖动
float ign(vec2 pixelCoord) {
    vec3 magic = vec3(0.06711056, 0.00583715, 52.9829189);
    return fract(magic.z * fract(dot(pixelCoord, magic.xy)));
}

// 编码 / 解码视图空间法线
vec3 encodeNormal(vec3 n) {
    return normalize(n) * 0.5 + 0.5;
}

vec3 decodeNormal(vec3 enc) {
    vec3 n = enc * 2.0 - 1.0;
    float len = length(n);
    return len > 1e-4 ? n / len : vec3(0.0, 1.0, 0.0);
}

// 透视阴影畸变（近处工厂机器高密度，远处巨构仍保持完整投影）
const float SHADOW_DISTORT_BIAS = 0.84;

vec3 distortShadowPos(vec3 clipPos) {
    float dist = length(clipPos.xy);
    float factor = mix(1.0, dist, SHADOW_DISTORT_BIAS);
    clipPos.xy /= max(factor, 0.001);
    clipPos.z *= 0.5;
    return clipPos;
}

// 识别天书工程等离子青 (#3CE6F2) / 安全橙 (#F28524) / 六色矩阵高饱和能源像素
// 严格排除低饱和的暖瓷白 (#F2F4F7) 与深钛钢灰 (#2E3744)，防止误触发泛光
float detectSenclyAccentEmissive(vec3 albedoSRGB, float blockLight, float matId) {
    float maxC = max(albedoSRGB.r, max(albedoSRGB.g, albedoSRGB.b));
    float minC = min(albedoSRGB.r, min(albedoSRGB.g, albedoSRGB.b));
    float sat = (maxC > 0.01) ? (maxC - minC) / maxC : 0.0;

    // 显式标记的发光方块 (block.10006)
    if (matId > 0.90) {
        // 方块内部若含白瓷边框，只让真正高亮或高饱和的灯芯/等离子/能源区强烈发光
        float coreGlow = smoothstep(0.32, 0.72, sat) * smoothstep(0.45, 0.82, maxC);
        float brightLight = smoothstep(0.75, 0.98, blockLight) * smoothstep(0.55, 0.92, maxC);
        return clamp(max(coreGlow * 0.95, brightLight * 0.78), 0.0, 1.0);
    }

    // 陶瓷外壳/金属件上的细等离子青/安全橙指示灯带（需高饱和 + 高亮度或高方块光）
    bool isPlasmaCyan = (albedoSRGB.b > 0.65 && albedoSRGB.g > 0.55 && albedoSRGB.r < 0.55 && sat > 0.42);
    bool isSignalOrange = (albedoSRGB.r > 0.78 && albedoSRGB.g > 0.30 && albedoSRGB.g < 0.68 && albedoSRGB.b < 0.30 && sat > 0.62);
    if (isPlasmaCyan) {
        return 0.62 * smoothstep(0.55, 0.92, maxC);
    }
    if (isSignalOrange && blockLight > 0.45) {
        return 0.45 * smoothstep(0.45, 0.92, blockLight);
    }
    // 普通高方块光发光体（火把、灯笼、岩浆等）
    return smoothstep(0.86, 0.99, blockLight) * smoothstep(0.45, 0.90, maxC) * 0.65;
}
