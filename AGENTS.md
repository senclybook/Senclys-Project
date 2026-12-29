# 天书工程 · Sencly's Project — AI 协作与开发总规范

任何 AI（GPT / Codex / Antigravity / Claude Code）在本仓库开展任何工作前，**必须先完整阅读本文件**；若任务涉及贴图、模型、多方块、巨构、3D 渲染、太空/天空、UI 或音效，**必须同时阅读 `docs/ART_STYLE.md`**。

---

## 1. 项目概况与模块结构

- **目标平台**：Minecraft `1.21.1` / NeoForge `21.1.211` / Java `21` / Python `3.11+`
- **正式主线**：GitHub `origin/main` 为唯一权威版本；新任务一律从最新 `origin/main` 切出独立 `feat/...` 分支或 `.build/` 工作树开发，严禁把未验证代码直接合入 `main`。
- **四大自研模块**：
  - `sencly-core`（根目录 `src/`）：核心工业链、能源电网、零卡顿星际物流、多方块与地标巨构、科研树、天穹演进与统一控制台 `ControlDeck`。
  - `modules/arrival`：标题界面、安全着陆与开局残骸引导。
  - `modules/outpost`：外星前哨防卫、护盾、哨塔与轨道防御事件。
  - `modules/stellaris`：无缝自由星际航行、程序化多星系、太空星球渲染、外星地表生态/天空与星舰系统。
- **核心玩法定位**：融合**《戴森球计划》零卡顿物流与天穹演化** ＋ **《无人深空》自由星际探索** ＋ **GTL / GTNH 渐进式工业深度与地标巨构**（追求**温和而有成就感的工艺深度**，拒绝反人类枯燥重复）。

---

## 2. 美术铁律（所有新对话必须严格沿用）

项目已定型唯一官方工业视觉体系：**「白橙工业（White-Orange Aerospace）」**（详见 `docs/ART_STYLE.md`，权威源码在 `tools/art/white_orange/DockTiles.java`、`tools/art/FactorySurfaces.java`、`tools/art/Art.java`）。

1. **标准色卡与视觉配比**：
   - **航天暖瓷白（~55%，主外壳）**：`#F4F4EB` / `#E4E4DA` / `#EAE8DC`（方块 `Role.CLEAN_CASING`）
   - **深空黑钛与钢灰（~25%，骨架与阴影）**：`#111927` / `#172230` / `#233040` / `#546679` / `#9BAAB3`（方块 `Role.DYSON_CASING`、`Role.BEAM`）
   - **工业亮橙（~12%，家族标志识别色）**：`#F27D21` / `#FE892D` / `#FF9B32`（用于飞船涂装条、巨构关节/肩饰、端口特征、UI 高光）
   - **等离子青光（~8%，能量与仪表光源）**：`#24E4EE` / `#63E4F7` / `#CCFFF8`（方块 `Role.GUIDE`、`Role.OPTICS`、`Role.GLASS`）；暖金 `#FFB122` 仅作恒星/反应堆/吸积盘高能核心辅色
2. **视觉禁令**：
   - **严禁**在多方块/巨构外立面大面积堆砌黄黑斑马警戒条（`BRACE`）、杂乱线圈盒（`FIELD`）或杂色方块；
   - **严禁**使用低多边形无贴图“糊球”画星球、用棕色马赛克画黑洞、用旋转正方体画人造恒星、或用原版彩色混凝土块拼星舰；
   - **六阶矩阵贴图**一律统一为**绿矩阵**的立体发光棱晶风格。

---

## 3. 已定型的核心玩法与设计决策（不得推翻或倒退）

1. **语言策略（纯中文）**：
   - **只维护简体中文 `zh_cn.json` 及中文文档/任务**；**不要再修改或新增 `en_us.json`**。
2. **六阶矩阵唯一标准中文名**（代码、任务、JEI、文档必须完全统一）：
   - 一阶：`电磁矩阵`（蓝）
   - 二阶：`能量矩阵`（红）
   - 三阶：`结构矩阵`（黄）
   - 四阶：`信息矩阵`（紫）
   - 五阶：`引力矩阵`（绿）
   - 六阶：`宇宙矩阵`（白）
3. **物流体系（拒绝 AE2，坚持零卡顿 DSP 架构）**：
   - 不引入 AE2；中后期依靠**行星/星际物流塔**＋**`FreightMarket` 轮询批处理**＋**客户端虚拟货船弧线（`FreightArcRenderer`）**＋**传送带休眠唤醒（`BeltFlow` 含 20 刻非传送带兜底心跳）**确保大工厂稳帧无卡顿。
4. **星际探索与资源分布**：
   - 保持《无人深空》式无缝升空入轨、真实天文透视、重力井动态脉冲巡航、曲率跃迁与再入大气层，绝不退回“点按钮瞬移换维度”；
   - **出生星系（System 0）必保底钛矿**；外星系的恒星类型、行星数量、生态、气态巨行星、珍奇矿脉均为**种子随机生成**；
   - **珍奇矿物（可燃冰、光栅石、刺笋结晶、单极磁石）仅作锦上添花的简化/高产捷径配方**，严禁设为卡死主线的唯一必经材料（外星系仅保底至少 1 处星际棱晶防软锁）。
5. **天穹演进（`SkyEvolutionRenderer`）真实联动**：
   - 母星与星系天空中的卫星、轨道环、太阳帆带、戴森节点、星际航道、终局极光**必须 1:1 严格绑定玩家真实建造/发射/到访数据**，纯客户端零 TPS 开销，严禁凭空渲染与玩家行为脱节的装饰假象。
6. **开局与操作精简原则**：
   - 拒绝臃肿无用的中间道具和过多快捷键；开局存储直接引导**工业仓库 Mk.I**（不使用原版木桶），保持已移除采运手册与开局调度器/找矿功能的精简开局；
   - 任务书保持 6 章完整成长弧（当前主线 284 任务：库存识别成品＋严格里程碑）；新增或改动任务必须遵循 `tools/story.py` 的 3 字段中文格式（`spec|zh|copy`）。
7. **配套第三方模组生态**：
   - 已锁定并集成：`ModernUI`（矢量中文字体 + `pack/config/ModernUI/`）、`ImmediatelyFast`、`EntityCulling`、`Lithium`、`Wick`（纯客户端动态光源）、`Construction Sticks`、`ElevatorMod` 等（原 `FTB Ultimine` 已由自研动力激光范围采集/平整地形替代）；
   - 新增纯客户端模组必须同步登记到 `mods.lock.json`、`tools/fetch_locked_addons.py`、`tools/test_fetch_locked_addons.py` 与 `tools/harness.py` 的 `CLIENT_ONLY`（确保专用服不加载客户端模组）。

---

## 4. 工程红线与 Mixin 边界

1. **Mixin 使用规则**：
   - **`sencly-core`（根目录 `src/`）必须保持 100% 零 Mixin**（`tools/build.py` 与 `tools/test_pack_integrity.py` 会强制校验并拦截任何核心 `.mixins.json`）。
   - **`modules/stellaris` 等子模块**：优先使用 NeoForge 1.21.1 原生事件；**若原生接口确实存在上限且使用纯客户端 Mixin 能显著提升视觉/手感**（如天空/大气无缝渲染、超远天体深度、座舱视角优化），**允许按需引入纯客户端（`client`）Mixin**，但必须严守：
     - 严禁 `@Overwrite`，仅使用 `@Inject` / `@ModifyVariable` / MixinExtras（`@WrapOperation` 等高兼容注解）；
     - 必须兼容 `ModernUI`、`ImmediatelyFast`、`EntityCulling`、`Lithium`、`Create`；
     - 必须经真客户端启动实测，确认零 Mixin 应用报错、零黑屏花屏。
2. **历史存档与数据合约冻结**：
   - 严禁破坏 `refiner.json`、既有 19+ 多方块蓝图结构、83 个历史任务奖励 ID（`docs/data/quest-rewards.csv`）及 `SectorAtlas` 14 槽位 / 4 星系维度映射。
3. **跨平台编码**：
   - Windows PowerShell 读写脚本、补丁、JSON、Markdown 时一律使用 **UTF-8 无 BOM**，防止破坏 `git apply` 或 JSON 解析。

---

## 5. 交付前强制验证清单

所有修改提交前必须按变更类型跑完以下验证并全绿：

1. **美术资源变更**：`python -B tools/art/generate.py --write`（并确认无参数校验模式 PASS）
2. **配方 / 多方块 / 物品变更**：`python tools/industry.py --write` 且 `python tools/catalog.py --write`
3. **任务书变更**：`python tools/story.py --write`（若改路线指南再跑 `python tools/guides/quest_routes.py --apply`）
4. **全量离线校验（必跑）**：`python tools/verify.py --only offline`（7/7 全通过）
5. **真服务端联调（必跑）**：`python tools/verify.py --only server`（`probes` / `runtime` / `resume` 全通过；在 `.build/` worktree 中运行可设置 `SENCLY_SERVER` 指向 `.build/server-21.1.211` 复用缓存）
6. **实机视觉复核（凡改外观/渲染/UI 必做）**：拍摄实机截图并肉眼核验贴图、配色、文字防裁切、粒子与帧率，确认符合 `docs/ART_STYLE.md` 后再交付。

### 本地实机测试实例同步（维护者参考）
- 本机 PCL 实例位于 `D:\.minecraft\versions\天书工程 · 车间与远航`（历史版本目录可能含 `0.3.0` 与弯引号 `‘`，自动化脚本须通过 `天书工程*` 通配符动态解析），同步 JAR 后需核对 SHA-256。
