# sencly-stellaris 0.1.0

可选扩展，依赖 Sencly 核心（模组 ID 仍为 `sencly`，0.3.x）、Minecraft 1.21.1、NeoForge 21.1.211 和 Java 21。客户端、服务端同装。本版已正式对接外部 **`Stellaris 1.4.25`（+ `Potentials 0.7.1`，内嵌 `Sky Aesthetics`）** 太空框架，完整实现**随机初始恒星系规划 + 队伍科技树门控（恒星系勘测 → 星际航行 → 异星钛冶金）+ 真实火箭科技绑定 + 离母星维度封锁 + 月球/火星矿脉粗钛伴生掉落 + 化工反应塔 3× 硫酸酸浸提纯**。

- **无人深空式自主驾驶星舰与 3D 恒星系空域（`StarshipEntity` + `StarshipClient` + `sencly_stellaris:star_space`）**：
  - 解锁「星际航行」后可合成**远辰星际飞船（`sencly_stellaris:starship`）**：支持星球表面 VTOL 悬停/巡航、抬头拉升冲破 `Y=380` 无 2D 选星界面直入 3D 零重力恒星系空域（`star_space`）。
  - 空域内按存档种子实景渲染 360° 星空、沸腾对流恒星（无雾多层日冕）、5 颗巨型 3D 光照行星球体与大气光晕，以及随戴森云太阳帆（0–400）与戴森球节点（0–120）实时生长的 **3D 戴森球巨构**（双经线暗钛拱架、径向桁架、悬臂施工臂、曲面深蓝光伏板阵、暖橙节点灯与绕行工程小艇）。
  - 在 `[0, 114, -613]` 自动实体化**物理恒星轨道观测站**（带星舰停机坪、深板岩观景栈桥与钢构龙门架，座舱内带金色菱形航标），配备第一人称座舱 HUD（3D 投影星球菱形标尺、距离/ETA、气密维生保护）、长按 `G`（或 `W+Space`）触发**脉冲引擎（Pulse Drive）**星流隧道高速巡航、左键**舰载采矿激光**、引力矩阵后 `[B]` 键消耗空间翘曲器瞬间跃迁与沿途可采矿物理小行星带；飞入目标星球大气光晕自动再入对应 `Stellaris` 星球高空滑翔着陆。
- **外部 Stellaris 框架桥接规则（外借框架 + 自研主体玩法）**：

- **依赖锁定**：`mods.lock.json` 已锁定 `stellaris-1.21-neoforge-1.4.25.jar` 与 `potentials-neoforge-1.21-0.7.1.jar`（官方 Modrinth CDN + SHA-256），由 `tools/fetch_locked_addons.py` 拉取并由 `tools/build.py` 自动装入发布实例。
- **冲突清理（`sencly_stellaris_compat.js`）**：禁用与自研电力系统重复的 Stellaris 发电机（燃煤/柴油/太阳能/核能）、各级线缆与蓄电仓；将依赖线缆的燃油精炼机、水泵与月球车改接至 `sencly:cable`；提供工业塑料片替代羊毛制作宇航服，并打通 Stellaris ↔ Oritech 钢锭互通。
- **火箭与燃料科技门控（`sencly:research_shaped`）**：移除原版早期火箭站、发射台与火箭引擎配方，改由解锁 `interstellar_flight` 科技后的专属配方接管（火箭引擎核心消耗 `sencly_stellaris:orbital_thruster`；同时支持用钛前化工塔产出的 4×`sencly:refined_fuel` + 铁桶直接制得 `stellaris:fuel_bucket`）。
- **离母星轨道封锁与邻星钛矿闭环（`Stellaris.java`）**：
  - 生存/冒险玩家在队伍解锁 `interstellar_flight` 前尝试跃迁至任意 `stellaris:*` 维度将被 `EntityTravelToDimensionEvent` 拦截（返回主世界永不拦截）。
  - 月球戴斯矿（`moon_desh_ore`）产出原料时伴生 1 份粗钛，火星 `mars_tharsite_ore` 产出原料时伴生 2 份。手采支持时运，精准采集不伴生。矿块完整掉落或没有产物时，手采与舰载采矿都不额外产钛；当前版本的 `mars_ostrum_ore` 掉落完整矿块。
  - 通过 `ChemicalTower.registerReaction(...)` 向 5×5 缺角底座 + 3×3 分馏塔身的多方块化工塔注册 3 条进阶反应：`1×粗钛 + 1×硫酸 → 3×精炼钛粉 + 1×硫粉`、`2×粗戴斯 + 1×硫酸 → 2×精炼钛粉 + 1×戴斯锭`、`4×精炼合成燃油 + 1×铁桶 → 1×燃油桶`。

## 异星露天矿与母港签收

星系模块的 `TitaniumOutcrop` 仅在外部 Stellaris 月球和火星新生成的地表放置 `sencly:titanium_deposit`，不回填玩家探索过的旧区块。只选对应星体的天然砂和石，月球每 3×3 区块、火星每 2×2 区块各选一个候选区块，最多试 6 个位置。实际产出视地形而定。分布独立于下文的星图规划，不能保证任意着陆点附近必有钛矿。

核心模块共用已有矿格储量、采运难度和出货逻辑。星系模块通过 `sencly:visor_hosts` 允许航天头盔和喷气服头盔中继背包目镜。详见[首批钛矿回港指南](../../docs/guides/titanium-freight.md)。

## 科技树与星际推进闭环（矩阵研究站）

1. **恒星系勘测**（`orbital_survey`，前置：`structure`，耗 蓝×16 红×12 黄×4）：解锁「恒星系星图仪」（`sencly_stellaris:star_chart`）与玩家指令 `/sencly_stellaris chart`，锁定并查看本存档随机生成的恒星系、隔壁首航星名称、轨道与钛矿保底储量。
2. **星际航行**（`interstellar_flight`，双前置：`precision` + `orbital_survey`，耗 蓝×24 红×16 黄×12）：解除离母星轨道封锁（`Stellaris.canDepart(player)`），解锁玩家指令 `/sencly_stellaris flight`、「星际推进模块」（`sencly_stellaris:orbital_thruster`）以及 Stellaris 火箭引擎、火箭组装站、火箭发射平台与化工燃油桶配方。首航免翘曲器。
3. **异星钛冶金**（`titanium_metallurgy`，前置：`interstellar_flight`，耗 蓝×24 红×20 黄×16）：粗钛可先直烧、经 Oritech 粉碎或在化工反应塔酸浸，再炼成精炼钛锭。做「钛合金板」（`sencly_stellaris:titanium_alloy`）则必须由本队解锁异星钛冶金，用工作台或绑定本队的天书装配台。原 Oritech 铸造器的钢锭/戴斯锭路线保留原投入和产量，但改用同一科研门槛；不使用外部材料也可走机架配方。

## 指令列表

- **普通玩家（科技门控）**：
  - `/sencly_stellaris chart`：需队伍解锁 `orbital_survey`，查看（并在首次查看时固化）本存档随机恒星系星图与科技进度。
  - `/sencly_stellaris flight`：需队伍解锁 `interstellar_flight`，检核离开母星前往隔壁首航星的许可、推进模块与钛冶金准备状态。
- **管理员（权限等级 2）**：

1. `/sencly_stellaris preview` 只读，未初始化时提示，不自动改动新旧存档。
2. `/sencly_stellaris init` 首次创建规划，已有规划则仅显示；按主世界种子和独立随机 UUID 计算布局，随正常世界保存写入主世界 data/sencly_stellaris.dat。初始化后正常保存再退出。不要删除该文件，删除后无法区分文件丢失和从未初始化。复制完整存档会保留布局。
3. 重启后再次 preview 核对。损坏、未知版本或种子不符时停止，先恢复备份。模组 API GalaxyData.preview(server) 只可在服务端主线程调用。

测试入口 plan.sencly.stellaris.GalaxyTest（Java 21），仅测试纯逻辑和模拟地形，不验证游戏加载或真实地形。以下为后续地形接入约束，**尚未实施**：

- 未来仅在新存档创建阶段自动初始化，固化最终布局和补矿记录。保留 v1 枚举顺序与生成序列。first 对应绯砂星，逻辑 ID 而非显示名用于导航和任务，额外行星另做维度映射。
- 母星预留木、石、煤、铜、铁、安山岩、红石、金、钻石、水、沙、黏土、甘蔗；不把镍设为启动门槛。首航星钛保底 32 单位。首航距离 40–100 是抽象单位，不是 FE；接入时保证满电可达且不耗翘曲器或钛，返航免费并保留独立应急返航。实际材料、数量、采掘工具和能量预算仍需与新版配方和任务核算，尤其是合金原料与发射台。
- 世界生成接入：在隔离的新档生成阶段，以母星出生点和固定着陆台为锚点，先预留安全平台与补矿格。每个 Site 相对坐标各轴不超过 96 格，格心间隔至少 16；用 Math.addExact 转绝对坐标并验证世界边界、高度和区块范围。每个格独立记账，同一矿块不能重复计入。水按可取水源计，作物保证存活，矿按无附魔最低掉落数计。
- Terrain.accessible 应按木石→铁工具→高级矿验证：在锚点 ±112 格有限窗口检查路线（例如最多 256 步），排除岩浆、陡崖、不可破坏方块和需后期装备的矿。只统计该阶段已能采集的真实方块。reservePadDeposit 在预留地块生成可挖矿脉或对应资源及安全通道，按站点键幂等，复核不过则中止新档初始化并报告，不无限重抽。verifyBeforeOpening 只在首次开放前运行；完成标志与地形一起保存，禁止读档补回已采资源。此处仅定义接口，未实现 NeoForge 方块写入、地形寻路或游戏内触发。
