# 天书工程 · 主线客户端美术

在 [55ed56b](https://github.com/senclybook/Senclys-Project/commit/55ed56b5d61d4175d428a2187b618452dc4b0dc9) 工程根目录使用本目录。玩家安装方法见[使用说明](使用说明.md)。美术组件不写入服务器，不替换主线玩法 JAR。

## 修改外观后怎样验证

```powershell
python -B tools/art/white_orange/frontier/test_frontier.py
python -B tools/art/white_orange/frontier/rebuild.py --resources-only
python -B tools/art/white_orange/frontier/rebuild.py --check
```

前两步只用 Python。完整构建沿用项目现有 Java 21、PCL 本机库、锁定模组和 NeoForge 编译助手。带 `--check` 时比较每个产物与实拍版 SHA-256。修改设计后去掉该参数生成自己的版本。产物另存于 `.build/frontier-release`，不会自动覆盖相册或游戏里的版本。

- `parts/hulls.zip` 保存多方块的模型 JSON、贴图、动画、表格和模组元数据。没有 Java 字节码。解压后可按原路径编辑，再从根级目录压回去。7,733 个编号模型包含方向、接缝、开停和重复使用的部件，不能按这个数字计算机器种类。
- `parts/fieldwork.zip` 是单方块资源。原版方块、原有机器控制器和仓口引用仍通过 Minecraft 资源标识符读取。
- `viewer` 中的四个 Java 文件负责找出成型结构、更新受影响区域、采样运行状态、处理接线与轨道。更换核心后要重新核对结构表、加载顺序和端口。
- `gear` 用半像素网格制作八件器材，构建时并行烘焙，保留原始物品栏图标。双轨炮头同样遵循半像素网格，转轴、后坐和护盾动画由游戏模组控制。
- `beacons.py` 里的四个基站轮廓对应游戏的四种 `role`。改动时保留顶部投影孔。`turrets.py` 提供棱镜、炮井与护盾发生器。测试逐件核对纹理引用、视线净空、装配以及正侧投影。
- `parts/revision.json` 记录被测主线、四个玩法模块、编译产物顺序和五个文件的 SHA-256。重新构建时不会读取测试世界、玩家存档或参考整合包。

## 集中拍摄和游戏内核对

在完整构建后执行 `python -B tools/art/white_orange/frontier/replay.py`，也可用 `--compile-only` 只检查编译和结构格表。自改资源请加 `--custom`，结果单独写入 `custom.json`。需要本地 1.21.1 依赖与上述主线的四个玩法模块。

脚本新建临时客户端，用同一张中文测试地图检查 12 台成型设备和保留旧顶的扩建段、八件器材、四态基站及防御模型。护盾从未充能到接受 200,000 FE，再通过红石停机，逐次确认服务端和客户端读数。在测试目录的 `expansion/screenshots` 查看 34 张原图。探针只写入临时模组副本。可用环境变量 `SENCLY_QA_CACHE` 选择另一个本地测试盘的 `.build` 绝对路径。

## 在原始 PCL 实例启用已验收的版本

`pcl_art.py` 读取本机 `dist/workshop/main` 的实拍版和验收清单。它只处理四个玩法模块都匹配的「天书工程 · Sencly‘s Project 0.3.0」。只提供源代码时，请使用上面的构建命令及手动安装方法。

```powershell
python -B tools/art/white_orange/frontier/pcl_art.py
python -B tools/art/white_orange/frontier/pcl_art.py --apply
python -B tools/art/white_orange/frontier/pcl_art.py --check
```

请先关闭游戏。直接运行只预览，追加 `--apply` 后仅添加外观 JAR 和合并资源包，把资源包条目追加到原有顺序末尾。本地选项备份位于 `.build/pcl-backups`。回退时运行 `python -B tools/art/white_orange/frontier/pcl_art.py --restore 备份文件路径`。回退会保留后续调整过的其他选项，遇到同名外观文件被修改则停止。即使后来清掉图册和分发包，只要保留本目录和备份仍可回退。

