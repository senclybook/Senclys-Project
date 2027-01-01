// 天书工程 · Sencly Aerospace Shaders — 可调参数与 Iris 管线配置

const int shadowMapResolution = 2048; // [1024 1536 2048 3072]
const float shadowDistance = 128.0; // [80.0 96.0 128.0 160.0 192.0]
const float shadowIntervalSize = 2.0;
const float sunPathRotation = -28.0;
const float ambientOcclusionLevel = 0.85;
const float wetnessHalflife = 35.0;
const bool generateShadowMipmap = false;
const bool shadowHardwareFiltering0 = true;
const bool shadowHardwareFiltering1 = true;

// 3D 体积云参数
#define CLOUD_STEPS 44 // [26 36 44 56]
#define CLOUD_LIGHT_STEPS 5 // [3 4 5 6]
#define CLOUD_COVERAGE 0.56 // [0.38 0.48 0.56 0.64 0.72]
#define CLOUD_ALTITUDE 225.0 // [185.0 225.0 265.0 315.0]
#define CIRRUS_ENABLED
#define CLOUD_SHADOWS

// 光照、天气与材质参数
#define SHADOW_SOFTNESS 1.25 // [0.6 0.9 1.25 1.7]
#define SSAO_ENABLED
#define CERAMIC_SPECULAR
#define WETNESS_PUDDLES
#define HANDHELD_LIGHT

// 水体反射与焦散参数
#define WATER_SSR
#define WATER_CLOUDS
#define WATER_CAUSTICS

// 后处理、体积光与航天调色
#define GODRAYS_ENABLED
#define GODRAYS_STRENGTH 1.0 // [0.4 0.7 1.0 1.2 1.5]
#define BLOOM_QUALITY 2 // [1 2]
#define BLOOM_STRENGTH 0.24 // [0.0 0.12 0.18 0.24 0.34 0.45]
#define BLOOM_THRESHOLD 1.08 // [0.90 1.00 1.08 1.20 1.35]
#define EMISSIVE_BOOST 1.65 // [1.0 1.3 1.65 2.0 2.4]
#define EXPOSURE 1.06 // [0.85 0.95 1.00 1.06 1.14 1.22]
#define SATURATION 1.08 // [0.95 1.00 1.08 1.15 1.22]
