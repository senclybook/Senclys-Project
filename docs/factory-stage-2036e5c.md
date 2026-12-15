# 工厂阶段测试候选 2036e5c

Minecraft Java 1.21.1 / NeoForge 21.1.211 / Java 21。只在备份后的独立实例里测试，不要覆盖 75 任务首航版或正式存档。

- 便携开采器升级了激光：Mk.I 蓝光、Mk.II 橙光，光斑和碎屑出现在命中的矿面。不改耗电、储量或掉落。
- 同一座矩阵站由玩家切换制造和研究，三色矩阵由制造模式生产。科技解锁与个人强化分成两个页面，同一 FTB 队伍共享进度。
- 新开局教学、原生仓库、液体设备、架空电线、头戴扫描、机器动画和独立静音、长按空格起飞均在本候选内。

仓库内的 Core JAR 与 2036e5c 测试包完全相同，SHA-256 为 `7a48e2957cba1966f70bc5e93bbc953dba5e2c507a690f382ef77c0ff442a9b7`。本分支不新增第三方 JAR；用 `mods.lock.json` 以及 [工业依赖与路线](oritech-electric-handoff.md) 核对所需依赖。仓库不是 Windows 实例的备份。

## 从仓库副本准备依赖

先用启动器建好 Minecraft 1.21.1 / NeoForge 21.1.211 的独立实例。以下命令都在仓库副本根目录运行，需要 Python 3.11 或更新版本：

```powershell
python -B tools/fetch_locked_addons.py .build/factory-addons
python -B tools/fetch_locked_addons.py .build/factory-addons --verify-only
```

脚本只向暂存目录下载并校验 KubeJS、Rhino、Oritech、Athena 和 GeckoLib，临时下载通过 SHA-256 才放入目录，不安装、不覆盖已有不同文件。Rhino 使用 [CurseForge 文件 7104526](https://www.curseforge.com/minecraft/mc-mods/rhino/files/7104526)；Modrinth 上同名同版本的文件与本候选校验值不同。KubeJS 使用 [Modrinth 的 NeoForge 构建](https://modrinth.com/mod/kubejs/version/3w2ufpfQ)，其他三项使用 `mods.lock.json` 的既有 Modrinth 地址。

把仓库自带的 `mods/`、`config/`、`kubejs/` 合并到测试实例，再把暂存目录里的五个 JAR 放入测试实例的 `mods/`，不保留同一模组的旧版。不要复制仓库的 `options.txt` 覆盖个人按键。启动前运行：

```powershell
python -B tools/onboarding/preflight.py "D:\天书工程测试副本" --lock mods.lock.json
```

应显示「78 任务 · 重制版」。如提示版本或校验值不符，先保留原文件，不要强行覆盖。

验证：70 任务科研版的完整包升级、5139ef8 候选的增量升级，均通过独立服务端启动和重启；完成 18 次连续重载和同一存档重启。覆盖双模式矩阵站、队伍共享、旧架空线、两档激光的遮挡和枯竭；尚未确认实际客户端动画、听感和 Windows 手感。
