// 通用纯色几何顶点着色器（轨道环、戴森弧、货运尾迹、全息蓝图、电力导线、方块线框、外星天空）
out vec4 glcolor;

void main() {
    gl_Position = ftransform();
    glcolor = gl_Color;
}
