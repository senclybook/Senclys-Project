# 天书工程：模块边界与升级

模块名用于区分发行文件，不是替换注册 ID 的指令。所有既有方块、物品、方块实体、网络通道与存档键均保持 `sencly:*` 与 `sencly_route` 不变，确保旧存档 100% 兼容。

## 模块拆分（4 个独立 JAR）

- **sencly-core**（模组 ID：`sencly`，源码：`src/`）：负责工厂机器（矿机、运输带、分合器、筛选器、精炼站、自动冶炼炉、破碎机、装配台、充电台、工业仓库）、自研阶梯发电与架空电网、露天矿生成、采运设置、外勤装备、团队科技树与个人强化、7 种 GTNH 多方块框架（矩阵塔、化工塔、PLS/ILS 物流塔、戴森云弹射器、垂直发射井与射线接收站）、全套 JEI 蓝图/工艺分类与 Jade 提示，以及纯数据存档容器 `Route`。核心**不包含任何 Mixin**、不包含主界面覆写、开场演出渲染或战斗波次逻辑，通过 `SenclyHooks` 向子模块提供轻量扩展点，绝不反向引用子模块。
- **sencly-arrival**（模组 ID：`sencly_arrival`，源码：`modules/arrival/`）：强依赖 `sencly [0.3.0,0.4.0)`。负责原生 `1920×1080` 双线性滤波戴森球主界面（`WorkshopTitle` / `WorkshopOrbit` 与 `sencly_arrival.workshop_title.mixins.json`）、长明号开场跃出货舱演出（`Opening` / `Cab`）、残骸选址与信标（`Wreck`）、开场网络包（`OpeningCue`）及客户端相机 Mixin（`sencly_arrival.client.mixins.json`）。若移除该 JAR，核心会在玩家首次登录时自动降级为直接发放开局物资，不阻塞游玩。
- **sencly-outpost**（模组 ID：`sencly_outpost`，源码：`modules/outpost/`）：强依赖 `sencly [0.3.0,0.4.0)`。负责母港安全区（32 格抑怪）、48～80 格前哨航线补给（`OutpostService`）与三波星潮防守（`Raid`）。纯和平建厂配置可直接移除该 JAR，不影响任何工厂与存档数据。
- **sencly-stellaris**（模组 ID：`sencly_stellaris`，源码：`modules/stellaris/`）：强依赖 `sencly [0.3.0,0.4.0)`，负责恒星系星图、`star_space` 3D 实景空域、随火箭/太阳帆进度实时生长的 3D 戴森球巨构渲染、物理恒星轨道观测站 `[0, 114, -613]`、无人深空式可自由驾驶星舰（脉冲引擎、边缘星球罗盘、舰载采矿激光、空间翘曲器）、外部 Stellaris 伴生异星钛与高阶化工/紫绿矩阵注册，不重新注册核心物品。
- **整合包层**（`pack/` / `config/` / `kubejs/`）：负责电力流程（Oritech 接班）、跨模组配方、FTB Quests 任务与依赖版本锁定。

## 依赖检查与构建校验

`tools/build.py` 采用声明式多模块构建管线，编译后会逐一执行 `validate_module`：
- 核对每个 JAR 的 `modId`、`version` 与唯一入口类，防止模块类泄漏或混包；
- 强制校验 `sencly-core` 零 Mixin、零子模块类；
- 强制校验所有子模块声明 `sencly [0.3.0,0.4.0)` 强依赖；
- 强制校验正式包不含 `Smoke.class` / `GalaxyTest.class`。

核心仍要求 Minecraft 1.21.1、NeoForge 21.1.211 至 21.2 之前、Create 6.0.6 至 7 之前。发行整合包仍必须安装 `mods.lock.json` 中锁定的 Oritech 及配套依赖。

## 从旧版本升级

1. 关闭游戏和服务器，备份整个实例和存档，在副本中升级。检查 `mods/` 内旧版 `sencly-*.jar`，将其移出加载目录，再放入新版 `sencly-core-0.3.0.jar` 及所需子模块（`sencly-arrival-0.3.0.jar`、`sencly-outpost-0.3.0.jar`、`sencly-stellaris-0.1.0.jar`）。同一实例只能有一个 `sencly` 核心。
2. 服务端和客户端同步模块与锁定依赖。保持 `sencly:*`、已有存档键、方块实体和 FTB 任务 ID 不变，不要批量把 `sencly` 替换为 `sencly_core`。
3. 本机 8 章 75 任务版接入前，先比对旧编号、奖励、依赖和已有玩家进度。在副本中验证首航、采钛、返航、重进和已领取奖励不重发。
