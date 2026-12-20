# 工业资源

在项目根目录运行 `python -B tools/art/generate.py --write` 更新工厂套件。加 `--sheet .build/stock-guide.png` 可以生成随身器材与工料图鉴。省去 `--write` 时在临时目录重建，逐个比对，工作区不变。需要 Python 3.11 和 JDK 21。

| 生成源 | 独占内容 |
| --- | --- |
| ProductArt.java | 冶金、流体容器、航天、个人装备及两层穿戴模型贴图 |
| FactorySurfaces.java | `textures/block/workshop` 的矿脉、端口、材料、仪器与动画帧 |
| factory_models.py | 组合机壳、工艺控制器、物流和电网模型，按托盘物品清单制作封装模型 |
| Art.java | 打包时写入暂存目录的基础金属、输送履带和 PCL 图标 |

研究玻璃、旧设备、独立扩展等静态资源直接按文件维护。修改单一设备前先看对应模型的 textures 与 blockstates。工作动画分为贴图帧、组合状态、方块实体动画三种。状态面板由 Java 的 WorkshopVisual 和服务端工作状态驱动。控制器朝北建立模型，实例随 facing 旋转。

旧图纸生成脚本和原贴图可在 `9640e10` 中查看。恢复某一幅图时在独立目录操作，避免把旧配方、库存模型或方块状态写回当前资源。
