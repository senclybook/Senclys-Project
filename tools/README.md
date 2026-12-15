# 天书工程 · 工具链目录

所有命令均在仓库根目录运行（需要 Python 3.11+ 与 JDK 21）。

## 1. 构建、打包与依赖管理
- `tools/build.py` — 声明式多模块构建管线，编译并隔离校验全部 4 个自制 JAR（`sencly-core`、`sencly-arrival`、`sencly-outpost`、`sencly-stellaris`）
- `tools/bundle.py` — 从当前源码重新构建并输出源码包与 0.2.0 增量包
- `tools/fetch_locked_addons.py` — 从 `mods.lock.json` 锁定的官方 CDN 拉取并按 SHA-256 校验 5 个扩展模组（KubeJS、Rhino、Oritech、Athena、GeckoLib）
- `tools/test_bundle.py`、`tools/test_fetch_locked_addons.py` — 离线单元测试

## 2. 任务审计与奖励平衡
- `tools/QuestAudit.java` — 基于 FTB Library 离线核对 8 章 78 任务、旧档 ID 兼容性、反白嫖规则、主线闭环与镜像同步
- `tools/reward_overlay.py`、`tools/test_reward_overlay.py` — 校验并将 `docs/data/quest-rewards.csv` 渲染到双份任务章节

## 3. 集成验证与预检探针
- `tools/smoke.py` — 启动一次性 NeoForge 1.21.1 客户端执行 `Smoke.java` 端到端冒烟测试
- `tools/dsp/` — 独立专服 DSP 科研与工业闭环验收（`verify.py`、`DspProbe.java`）
- `tools/onboarding/` — 实例预检与开局/升级探针（`preflight.py`、`test_preflight.py`、`verify_opening.py`、`verify_quests.py` 等）

## 4. 美术、模型与音效生成（`tools/art/`）
- `tools/art/Art.java` — 核心面板、运输带动画与物品贴图生成（由 `build.py` 自动调用）
- `tools/art/JetpackArt.java`、`LiquidArt.java`、`PowerArt.java`、`WarehouseArt.java` — 各子系统贴图生成脚本
- `tools/art/models.py` — 工业设备方块模型 JSON 生成
- `tools/art/synthesize_fx.py` — 原创交互/设备音效合成
