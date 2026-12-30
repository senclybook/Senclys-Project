// 地形 / 方块实体 / 实体 / 手持物 通用顶点着色器
#include "/lib/settings.glsl"
#include "/lib/common.glsl"

#if !defined(PASS_ENTITY) && !defined(PASS_BLOCK_ENTITY) && !defined(PASS_HAND)
attribute vec4 mc_Entity;
#endif

uniform float frameTimeCounter;
uniform vec3 cameraPosition;
uniform mat4 gbufferModelViewInverse;

out vec2 texcoord;
out vec2 lmcoord;
out vec4 glcolor;
out vec3 viewNormal;
out float matId;

void main() {
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    lmcoord  = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    glcolor  = gl_Color;
    viewNormal = normalize(gl_NormalMatrix * gl_Normal);

    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    matId = 0.15;

    #if !defined(PASS_ENTITY) && !defined(PASS_BLOCK_ENTITY) && !defined(PASS_HAND)
    float id = mc_Entity.x;
    if (abs(id - 10002.0) < 0.5) {
        matId = 0.75; // 植被叶片（微风摆动 + 透光 SSS）
        vec3 worldPos = (gbufferModelViewInverse * viewPos).xyz + cameraPosition;
        float sway = sin(frameTimeCounter * 2.1 + worldPos.x * 0.7 + worldPos.z * 0.55) * 0.035;
        float swayZ = cos(frameTimeCounter * 1.7 + worldPos.z * 0.65 + worldPos.y * 0.4) * 0.022;
        viewPos.x += sway;
        viewPos.z += swayZ;
    } else if (abs(id - 10004.0) < 0.5) {
        matId = 0.35; // 天书工程暖瓷白外壳
    } else if (abs(id - 10005.0) < 0.5) {
        matId = 0.55; // 深钛钢架与工业金属
    } else if (abs(id - 10006.0) < 0.5) {
        matId = 0.95; // 自发光能源/核心方块
    }
    #elif defined(PASS_BLOCK_ENTITY)
    matId = 0.40; // 方块实体（巨构/机器塔/太空电梯，带柔和陶瓷金属高光）
    #elif defined(PASS_ENTITY)
    matId = 0.25;
    #elif defined(PASS_HAND)
    matId = 0.35;
    #endif

    gl_Position = gl_ProjectionMatrix * viewPos;
}
