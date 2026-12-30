// 阴影贴图顶点着色器（含透视畸变与叶片微风同步）
#include "/lib/settings.glsl"
#include "/lib/common.glsl"

attribute vec4 mc_Entity;

uniform float frameTimeCounter;
uniform vec3 cameraPosition;
uniform mat4 shadowModelViewInverse;

out vec2 texcoord;
out vec4 glcolor;

void main() {
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    glcolor = gl_Color;

    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;

    // 叶片微风摆动（与主画面保持一致）
    if (abs(mc_Entity.x - 10002.0) < 0.5) {
        vec3 worldPos = (shadowModelViewInverse * viewPos).xyz + cameraPosition;
        float sway = sin(frameTimeCounter * 2.1 + worldPos.x * 0.7 + worldPos.z * 0.55) * 0.035;
        viewPos.x += sway;
    }

    gl_Position = gl_ProjectionMatrix * viewPos;
    gl_Position.xyz = distortShadowPos(gl_Position.xyz);
}
