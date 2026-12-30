// 半透明水体、工业研究玻璃与全息投影顶点着色器
#include "/lib/settings.glsl"
#include "/lib/common.glsl"

attribute vec4 mc_Entity;

uniform vec3 cameraPosition;
uniform mat4 gbufferModelViewInverse;

out vec2 texcoord;
out vec2 lmcoord;
out vec4 glcolor;
out vec3 viewPos;
out vec3 worldPos;
out vec3 worldNormal;
out float blockId;

void main() {
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    lmcoord  = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    glcolor  = gl_Color;
    blockId  = mc_Entity.x;

    vec4 vPos = gl_ModelViewMatrix * gl_Vertex;
    viewPos = vPos.xyz;
    vec3 feetPos = (gbufferModelViewInverse * vPos).xyz;
    worldPos = feetPos + cameraPosition;

    vec3 vNorm = normalize(gl_NormalMatrix * gl_Normal);
    worldNormal = normalize(mat3(gbufferModelViewInverse) * vNorm);

    gl_Position = gl_ProjectionMatrix * vPos;
}
