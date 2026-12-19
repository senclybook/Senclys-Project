# 天书工程 · 文档与仓库索引

本目录按职责对项目文档、测试基线、数值配置表、宣传截图与材质资产进行分类存储。所有非 `main` 分支的有效功能与文档须经审计合入 `main` 后方可生效。

## 目录分类

| 分类目录 | 内容说明 | 核心文件 |
| --- | --- | --- |
| [guides/](guides/) | 玩家流程、开局教学与测试候选安装指南 | [首批钛矿回港](guides/titanium-freight.md)、[oritech-electric-handoff.md](guides/oritech-electric-handoff.md)、[factory-stage-2036e5c.md](guides/factory-stage-2036e5c.md)、[onboarding-rework.md](guides/onboarding-rework.md) |
| [architecture/](architecture/) | 模组架构、模块拆分边界与子系统设计规范 | [sencly-modules.md](architecture/sencly-modules.md)、[matrix-manufacturing.md](architecture/matrix-manufacturing.md)、[team-tech.md](architecture/team-tech.md)、[warehouse.md](architecture/warehouse.md) |
| [qa/](qa/) | 阶段验收清单与实机冒烟测试 PASS 记录 | [dsp-stage-checklist.md](qa/dsp-stage-checklist.md)、[0.3.0-test.txt](qa/0.3.0-test.txt) |
| [data/](data/) | 整合包任务奖励数值表（由 `tools/reward_overlay.py` 校验渲染） | [quest-rewards.csv](data/quest-rewards.csv) |
| [images/](images/) | `README.md` 实机演示、1920×1080 客户端主界面与 3D 戴森球观测站截图（共 15 张） | `title_dyson.png`、`dyson_sphere_live.png`、`arrival-*.png`、`factory.png`、`quests.png`、`technology.png` 等 |

> 说明：GTNH 32×32 风格已升格为全项目默认内置物品贴图规范（覆盖 `sencly` 与 `sencly_stellaris` 全部物品），原外部资源包与历史补丁已清理，可复用的 GTNH 贴图生成脚本归档至 [`tools/art/industrial/`](../tools/art/industrial/) 与 [`tools/art/StellarisArt.java`](../tools/art/StellarisArt.java)。

## 仓库顶层结构总览

| 顶层路径 | 分类 | 说明 |
| --- | --- | --- |
| `src/` | 核心模组源码 | `sencly-core`（modId `sencly`）：工厂、流体、阶梯发电与架空电网、仓库、双模式矩阵站、团队科技树、7 种 GTNH 多方块（含化工塔、PLS/ILS 物流塔、戴森云弹射器/垂直发射井/射线接收站）、喷气背包、外勤装备、Jade/JEI 与 `SenclyHooks`（**零 Mixin**） |
| `modules/arrival/` | 子模块源码 | `sencly-arrival`（modId `sencly_arrival`）：按帧缓冲像素绘制的戴森球动态主界面（`WorkshopTitle`/`WorkshopOrbit`）、长明号开场演出、残骸信标与客户端 Mixin |
| `modules/outpost/` | 子模块源码 | `sencly-outpost`（modId `sencly_outpost`）：母港安全区、前哨补给航线与三波星潮防守 |
| `modules/stellaris/` | 子模块源码 | `sencly-stellaris`（modId `sencly_stellaris`）：无人深空式自由星舰、`star_space` 3D 恒星系与实时戴森球巨构渲染、物理恒星轨道观测站 `[0, 114, -613]`、外部 Stellaris 1.4.25 太空框架桥接与 GTNH 32× 物品 |
| `pack/` | 整合包源配置 | FTB Quests（2 分组 11 章 126 任务：6 章矩阵主线 + 5 章专题）、KubeJS 工业与 Stellaris 兼容脚本、快捷键配置（`T` 科技树 / `Enter` 聊天） |
| `config/`、`kubejs/` | 整合包运行镜像 | 与 `pack/` 保持字节一致（由 `QuestAudit` 与 `reward_overlay` 强制校验） |
| `mods/`、`mods.lock.json` | 模组产物与依赖锁 | 4 个自制模块 JAR + 基础模组 + 7 个官方 CDN 锁定扩展（含 `Stellaris 1.4.25` 与 `Potentials 0.7.1`）的 SHA-256 清单 |
| `tools/` | 工程与验证工具链 | 构建、打包、冒烟测试、依赖拉取、任务审计、奖励覆写、DSP/开局探针与美术生成（见 [tools/README.md](../tools/README.md)） |
| `archive/legacy-0.2.0/` | 历史归档 | 0.2.0 版本遗留的启动描述与客户端 JAR（仅存档参考） |
