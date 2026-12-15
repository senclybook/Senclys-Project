# sencly-stellaris 0.1.0

可选扩展，依赖 Sencly 核心（模组 ID 仍为 `sencly`，0.3.x）、Minecraft 1.21.1、NeoForge 21.1.211 和 Java 21。客户端、服务端同装。本版已接入**随机初始恒星系规划 + 队伍科技树门控（恒星系勘测 → 星际航行 → 异星钛冶金）+ 隔壁星钛处理物品与配方链**；真实外星维度生成与发射台传送留待下一阶段接入。

## 科技树与星际推进闭环（矩阵研究站）

1. **恒星系勘测**（`orbital_survey`，前置：`structure`，耗 蓝×16 红×12 黄×4）：解锁「恒星系星图仪」（`sencly_stellaris:star_chart`）与玩家指令 `/sencly_stellaris chart`，锁定并查看本存档随机生成的恒星系、隔壁首航星名称、轨道与钛矿保底储量。
2. **星际航行**（`interstellar_flight`，双前置：`precision` + `orbital_survey`，耗 蓝×24 红×16 黄×12）：解锁离开母星前往隔壁首航星的航行许可（`Stellaris.canDepart(player)`）、玩家指令 `/sencly_stellaris flight` 与「星际推进模块」（`sencly_stellaris:orbital_thruster`）。首航免翘曲器。
3. **异星钛冶金**（`titanium_metallurgy`，前置：`interstellar_flight`，耗 蓝×24 红×20 黄×16）：解锁隔壁星粗钛提炼与「钛合金板」（`sencly_stellaris:titanium_alloy`）加工链（异星粗钛 → Oritech 粉碎双倍精炼钛粉 → 熔炼/高炉/精炼站出精炼钛锭 → 钛合金板）。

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
