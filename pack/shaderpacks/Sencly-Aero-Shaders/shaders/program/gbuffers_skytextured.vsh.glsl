// 贴图天空顶点着色器（捕获 SkyEvolutionRenderer 环状气态巨星、光环与深空星云）
out vec2 texcoord;
out vec4 glcolor;

void main() {
    gl_Position = ftransform();
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    glcolor = gl_Color;
}
