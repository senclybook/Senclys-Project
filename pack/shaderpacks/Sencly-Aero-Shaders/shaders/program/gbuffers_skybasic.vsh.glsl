// 天空基础顶点着色器
out vec4 glcolor;

void main() {
    gl_Position = ftransform();
    glcolor = gl_Color;
}
