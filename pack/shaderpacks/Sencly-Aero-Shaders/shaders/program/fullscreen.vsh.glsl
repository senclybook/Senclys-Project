// 全屏后处理通用顶点着色器 (deferred / composite* / final)
out vec2 texcoord;

void main() {
    gl_Position = ftransform();
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
}
