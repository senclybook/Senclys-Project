# 天书工程 · 工具链目录

所有命令均在仓库根目录运行（需要 Python 3.11+ 与 JDK 21）。

## 1. 构建、打包与依赖管理
- `tools/build.py` — 声明式多模块构建管线，编译并隔离校验全部 4 个自制 JAR（`sencly-core`、`sencly-arrival`、`sencly-outpost`、`sencly-stellaris`）
- `tools/bundle.py` — 从当前源码重新构建并输出源码包与 0.2.0 增量包
- `tools/fetch_locked_addons.py` — 从 `mods.lock.json` 锁定的官方 CDN 拉取并按 SHA-256 校验 7 个扩展模组（KubeJS、Rhino、Oritech、Athena、GeckoLib、Potentials、Stellaris）
- `tools/test_bundle.py`、`tools/test_fetch_locked_addons.py`、`tools/test_flight_quest_contract.py`、`tools/test_pack_integrity.py` — 离线打包、依赖锁、配方/注册 ID/科技节点/双份镜像/32×32 GTNH 贴图/任务零交叉/核心零 Mixin 与登出清理单元测试（共 38 项，含 `tools/onboarding`）
- `tools/run_java_tests.py` — 一键编译并执行全部 9 套独立 Java 单测、双镜像 `QuestAudit` 与离线 `audit-regression` 探针（共 15 套，自动清理临时编译目录）

## 2. 任务审计与奖励平衡
- `tools/QuestAudit.java` — 基于 FTB Library 离线核对 2 分组 8 章 100 任务、旧档 ID 兼容性、反白嫖规则、主线闭环与镜像同步
- `tools/reward_overlay.py`、`tools/test_reward_overlay.py` — 校验并将 `docs/data/quest-rewards.csv` 渲染到双份任务章节

## 3. 集成验证与预检探针
- `tools/smoke.py` — 启动一次性 NeoForge 1.21.1 客户端执行 `Smoke.java` 端到端冒烟测试
- `tools/dsp/` — 独立专服 DSP 科研与工业闭环验收（`verify.py`、`DspProbe.java`）
- `tools/onboarding/` — 实例预检与开局/升级探针（`preflight.py`、`test_preflight.py`、`verify_opening.py`、`verify_quests.py` 等）

## 4. 美术、模型与音效生成（`tools/art/`）
- **默认画风规范（GTNH 32×32）**：全项目物品贴图统一采用无抗锯齿 32×32 GTNH 工业像素画风（深色外描边、左上高光斜角、≥2px 安全留白），由 `tools/test_bundle.py` 自动检查。
- `tools/art/industrial/` — 核心模组 GTNH 32×32 物品贴图规范绘制源（`Render.java`、`OrbitalArt.java`、`Matrix.java`、`tools.cjs`）
- `tools/art/StellarisArt.java` — 星系、无人深空式星际飞船与异星钛链 7 件 GTNH 32×32 物品贴图生成脚本
- `tools/art/Art.java` — 核心矿脉方块、工业面板、十帧运输带动画与 PCL 图标生成（由 `build.py` 自动调用；已移除旧 16×16 物品死代码）
- `tools/art/JetpackArt.java`、`LiquidArt.java`、`PowerArt.java`、`MultiblockArt.java`、`ChemArt.java`、`LogisticsArt.java`、`DysonArt.java`、`WarehouseArt.java` — 喷气背包、流体、阶梯电力、多方块外壳/投影仪、钛前化工、钛后多方块物流塔、紫/绿矩阵与戴森云/戴森球（垂直发射井与小型运载火箭）、仓库贴图生成脚本
- `tools/art/models.py` — 工业设备方块模型 JSON 生成
- `tools/art/synthesize_fx.py` — 原创交互/设备音效合成
