# 天书工程 0.3.0 现状审计（只读）

审计对象：`C:\Users\陈梓杰\Documents\deepseek-harness\default-workspace\Senclys-Project`，`main` = `b6c845a`（工作区干净），待测分支 `origin/development/orbital-industry` = `15dab24`。
方法：源码/JSON/SNBT/Python 静态统计、Git diff、隔离编译与门禁复跑；未改仓库任何源码，未启动游戏。分支快照只解压到 `.research/gtnh/branch-orbital-snapshot` 用于只读核查，编译产物写到 `.research/gtnh/branch-compile`。
说明：主分支 `python -B tools/test_pack_integrity.py` 实测 **12/12 通过**。本文中的“缺失”分三类：真实未注册/未接线、只在待测分支出现、以及未实机核实的设计判断，文中会区分。

## 1. 内容总盘

### 1.1 注册内容（main）

| 范围 | 数量与证据 |
|---|---|
| 核心 `sencly` 物品/方块物品 | **88 件**。`CreativeTabs.factory` 含 74 项（含条件加入的 `titanium_deposit`），`CreativeTabs.space` 含 13 个 `sencly:*` + 条件加入的 `star_core`（`CreativeTabs.java:24-64`）；`assets/sencly/models/item` 也是 88 个。 |
| 核心方块 | **43 种**（`assets/sencly/blockstates` 43 个；含 5 种露天矿、10 种 `MachineBlock`、4 种通用多方块仓/壳/玻璃）。 |
| `sencly_stellaris` | **7 件物品**：`star_chart`、`orbital_thruster`、`starship`、`raw_titanium`、`titanium_dust`、`titanium_ingot`、`titanium_alloy`（`StellarisItems.java:18-35`）；1 个 `StarshipEntity`；`star_space` 维度。 |
| `sencly_arrival` | **0 注册物品/方块**；开场动画/残骸/客户端 Mixin/`WorkshopTitle`、`WorkshopOrbit`（`modules/arrival/.../SenclyArrival.java`）。 |
| `sencly_outpost`（main） | **0 注册物品/方块**；母港 32 格安全区、前哨三波防守（`SenclyOutpost.java`、`OutpostService.java`、`Raid.java`）。 |

全包 main 实际约 **95 个可获得物品**（88 + 7），其中工厂独立机器/物流/发电设备约 30 台；垂直切片不少，但横向内容非常薄——终局只有一个 3×3×5 多方块群和 7 个物品的 Stellaris 模块。

### 1.2 配方总盘（main）

**数据驱动 JSON**

| 位置 | 文件数 | 类型明细 |
|---|---:|---|
| `src/main/resources/data/sencly/recipe` | **42** | `minecraft:crafting_shaped` 24、`sencly:research_shaped` 12、`minecraft:crafting_shapeless` 5、`create:pressing` 1 |
| `modules/stellaris/src/main/resources/data/sencly_stellaris/recipe` | **28** | `sencly:research_shaped` 23、`oritech:pulverizer` 1、`minecraft:smelting` 2、`minecraft:blasting` 2 |
| `modules/outpost/src/main/resources/data/sencly_outpost/recipe` | 0 | main 无 |
| **合计** | **70** | 带 `requires` 研究门槛的 35 个（核心 12 + Stellaris 23）；其余 35 个无门槛 |

KubeJS 脚本（`kubejs/server_scripts` 与 `pack/kubejs/server_scripts` 三对文件逐字节一致）：

- `sencly_industry.js`：**34 个显式静态配方**（24 个 `make/shaped`、4 个 `foundry`、6 个 `assemble`），另在 23-27 行 `forEachRecipe({type:'oritech:assembler', mod:'oritech'})` **运行期复制所有已加载的 Oritech 装配器配方**并改类型为 `sencly:assembly`、移除原装配器配方。锁定的 Oritech 1.2.14 JAR 内共 57 个 `oritech:assembler` JSON（28 个本体 + 29 个 `compat/geore/*`）；实际进游戏的复制数取决于 Geore 等兼容条件，未实机核实。README 第 339 行写的“23 个合成配方和 5 个机械动力工序”已过时。
- `sencly_early_parts.js`：**11 个**显式配方（3 shaped、2 shapeless、6 foundry）。
- `sencly_stellaris_compat.js`：**15 个**显式配方（4 shaped + 4 次 `storagePair` 各生成 1 shaped/1 shapeless = 8 + 1 stonecutting + 2 pulverizer），另有 `event.replaceInput` 对 `stellaris:cable` → `sencly:power_cable` 的批量替换和若干 `event.remove`。只做了静态计数；KubeJS 运行期最终条目数未在游戏核实（含条件加载）。

**代码内嵌配方（非 JSON/KubeJS）**

- `MatrixManufacturer.java:94-100`：3 条基础批次（蓝/红/黄，每次固定 `OUTPUT_COUNT=4`，第 42 行）；`Stellaris.java:109-118` 通过 `registerBatch` 追加紫/绿 2 条；合计 **5 条**。紫/绿是否可做还受 `requiredTech` 限制（`MatrixManufacturer.java:113-124`）。
- `ChemicalTower.java:70-95`：8 条基础反应；`Stellaris.java:89-106` 追加 `titanium_acid_leach`（恒注册）与 `desh_titanium_leach`、`rocket_fuel_synthesis`（外部 Stellaris 存在时）；合计 **11 条**（README 第 15 行的 11 条成立，但依赖外部模组）。全部是物品槽→物品槽，无流体。
- `Smelter.java:30-32`：3 种原矿可破碎（粗铜/粗铁/粗金→各 2 份 Create 粉碎矿），3 种粗矿+3 种粉碎矿共 6 种冶炼输入。`Refiner.java:20-36` **动态代理原版 `smelting` 配方**并在半耗时下执行；`Assembler.java:82-120` 动态接受任意 ≤3×3、非 special、无容器返还的 `CraftingRecipe`（含经 `Research` 校验的科研配方），因此装配台能力面很宽但 authored 配方少。

### 1.3 FTB Quests（main）

- 双镜像 `config/ftbquests/quests` 与 `pack/config/ftbquests/quests` 所有文件**逐字节一致**（`chapter_groups.snbt`、`data.snbt`、8 个章文件、`lang/zh_cn.snbt`；100 个任务 ID）。`data.snbt` 为 `version: 13`、默认不消耗物品、自动领奖 disabled、linear。
- **2 分组 8 章 100 任务**：主线组 44 个（`guide` 第一章蓝矩阵 24、`sencly` 第二章红矩阵 4、`workshop` 第三章黄矩阵 6、`research` 第四章星际航行 10）；专题组 56 个（`stage_materials` 10、`stage_logistics` 14、`stage_starcore` 14、`stage_expedition` 18）。
- 任务类型：item 73、checkmark 25、advancement 1、custom 1；奖励条目共 80。**可选任务 67 个**（其中整个专题组 56 个全可选，主线组还有 11 个可选），真正必做的只有 **33 个**。`lang/zh_cn.snbt` 318 条；静态核对 100 个任务标题/描述无缺失。
- **文本风格样例**（很具体、第二人称、带失败排查，不是空泛“合成一个 X”）：
  - `lang/zh_cn.snbt:9-14`“找露天铜矿”：告诉玩家看聊天栏方位距离、附近 96 格没扫到就往平原走。
  - `lang/zh_cn.snbt:23` 附近：粗铜任务连“7 份粗铜里 6 份烧锭压板，最后一份只烧成锭”都写明。
  - `lang/zh_cn.snbt` 的“第一桶粗铜”“微晶元件”“给前线送一箱弹药”等：给出槽位摆法、次数、产物数量与卡料排查。
- **严重断层**：SNBT 解析器全量统计与全文搜索显示，`zh_cn.snbt` 中 **“戴森” 0 次、“矩阵研究塔” 0 次、“多方块” 0 次、“绿矩阵” 0 次、“反物质” 0 次、“宇宙矩阵” 0 次**；仅 1 次提到“行星物流塔”，且是第四章末尾可选的“先在地面调通/两座塔一条航线”。代码里 5 色矩阵、化工塔、PLS/ILS、戴森云/球全部存在，**任务书只教到黄矩阵+钛/首航/两座物流塔签收**，紫绿矩阵、化工塔、戴森工程没有任何任务。README 第 364 行“完整覆盖……实时 3D 戴森球”与任务书实际覆盖严重不符。

## 2. 配方与零件阶梯审计

### 2.1 结论先说

现有体系**只有“研究节点解锁”这一道门槛，没有电压/机器等级/机壳等级**：`PowerMath.java:7-11` 只有几个固定 FE 容量/速率常量；`MultiblockBlocks.EnergyHatchBE` 的 `CAP=64_000, RATE=1_000`（第 129 行）只有**一种能源仓**；`item_hatch` 只有一种。`ResearchTree.java:7-46` 的 `Cost` 只有蓝/红/黄/紫/绿矩阵，没有电压或中间部件成本；能源科技只需 8 蓝，化工 10 蓝 4 红，黄矩阵 12 蓝 8 红，戴森 64/48/40/24/12。**零件阶梯只到“铜线→线圈→基础电路→处理器/涡轮/粒子容器”就断了**：此后直到戴森球，导线永远是 `copper_wire`，机架永远是同一 `machine_frame`，最高芯片永远是 `processor`，储存永远是同一 `energy_cell/accumulator`，没有 MV/HV/EV 外壳、马达、电路、线圈、电池、能源仓。30/42 核心配方无研究门槛（连 `matrix_lab`、`energy_hatch`、`item_hatch`、`structure_projector` 都无门槛），KubeJS 的电力配方也几乎不检查研究。

### 2.2 具体证据（配方材料表均按图案实际格数计）

| # | 高级/后期物品或设备 | 实际配方（文件/行） | 为什么不合理 |
|---:|---|---|---|
| 1 | 通用机器外壳 `machine_casing` | 铁锭×4 + 铜锭×4 + 标准机架×1 → 6（`src/main/resources/data/sencly/recipe/machine_casing.json:5-28`） | 从矩阵塔、化工塔到能源仓/物料仓共用，永远铁+铜+一个机架，没有耐压/耐腐/耐热等级。 |
| 2 | 耐腐化工外壳 `chem_casing` | 铜锭×4 + 铁锭×4 + 机器外壳×1 → 4（`chem_casing.json:5-24`），研究门槛仅 `chemistry` | “耐腐”只换皮不换料，不用钢、铅、塑料、钛或酸处理；化工厂与普通厂同料。 |
| 3 | 3×3×3 化工塔主控 `chemical_reactor` | 玻璃×2 + 基础电路板×1 + 储能基片×2 + 标准机架×1 + 耐腐外壳×2 + 流体泵×1（`chemical_reactor.json:5-34`） | 一整座多方块化工塔只需要 1 块基础电路、1 个早期泵和 2 个简易基片，没有高级控制器/传感器/结构件。 |
| 4 | 矩阵研究站主控 `matrix_lab` | 玻璃×3 + 铜锭×2 + 红石×1 + 标准机架×1（`matrix_lab.json:5-24`）；无研究门槛 | 产出全科技树研究货币，却比一台装配台还便宜、无门槛；科技深度完全由“搓矩阵”而非工业能力决定。 |
| 5 | 唯一能源仓 `energy_hatch` | 动力电缆×2 + 铜线圈×1 + 机壳×1 + 红石×1（`energy_hatch.json:5-24`） | 为所有多方块（含戴森球/射线接收站）供能也只有这一种 1,000 FE/t 仓；没有电压等级，也没有为后期重新设计更高功率仓。 |
| 6 | 唯一物料仓 `item_hatch` | 基础运输带×2 + 漏斗×2 + 机壳×1（`item_hatch.json:5-24`） | 直到星际物流塔/太阳能帆工厂仍用木桶级漏斗+基础带；没有堆叠/过滤/容量升级。 |
| 7 | 跨星能量枢纽 `energy_exchanger` | 线圈×2 + 处理器×1 + 蓄电池×2 + 粒子容器×1 + 结构基片×2 + 标准机架×1 → 1（`energy_exchanger.json:5-34`，`requires: structure`） | 该设备是“跨星能量枢纽”，主材仍是 2 个普通线圈、1 个早期处理器和 1 个铁机架；无高压变压器、变流器或专用电池组。 |
| 8 | 工业蓄电池 `energy_cell` | 铜线×4 + 铁锭×2 + 储能基片×2 + 蓄电池×1 → 1（`energy_cell.json:5-30`，`requires: structure`） | 可跨星运输的 200,000 FE 电池只用铜线+铁+红石系零件；无正负极材料/电解液/隔膜/外壳等级，且没有更高容量型号。 |
| 9 | 蓄电池 `accumulator` | 铁锭×4 + 线圈×2 + 红石块×2 + 标准机架×1（`accumulator.json:5-24`） | 红石块直接当储能介质，容量标注 20 万 FE 的工业电池仍由基础线圈/机架构成；储能无阶梯。 |
| 10 | 太阳能板 `solar_panel` | 玻璃×3 + 基础电路板×2 + 储能基片×1 + 铜线×2 + 标准机架×1（`solar_panel.json:5-30`，`requires: energy`） | 已是红矩阵能源科技，却没有硅片/晶圆/半导体封装；硅晶圆只在更晚的化工塔里，且太阳能板完全不用。 |
| 11 | 高阶热能发电机 `thermal_generator` | 基础电路板×2 + 电磁涡轮×1 + 燃煤发电机×2 + 高炉×1 + 储能基片×2 + 标准机架×1（`thermal_generator.json:5-36`，`requires: energy`） | 180 FE/t 的“高阶”发电机配方塞了两台 40 FE/t 的入门燃煤发电机，仍靠基础电路；是入门机的加法升级而非新一级动力设备。 |
| 12 | 风力涡轮机 `wind_turbine` | 铁锭×3 + 线圈×1 + 电动机×2 + 标准机架×1（`wind_turbine.json:5-24`） | 清洁发电与开荒同料，没有钢/合金叶片、永磁材料或塔架。 |
| 13 | 喷气背包 `jetpack` | 铁锭×4 + 线圈×1 + 电动机×2 + 标准机架×1 + 电池×1（`jetpack.json:5-30`） | 载人飞行装备只用铁+铜线圈+铜线电池；没有任何密封/耐热/轻质材料要求。 |
| 14 | 最高电子件“处理器” | 早期装配：基础电路板×2 + 微晶元件×1 + 真空管×1 → 1（`kubejs/server_scripts/sencly_industry.js:72`）；化工替代：塑料片×5 + 基础电路板×3 + 硅晶圆×1 → 2（`processor_from_wafer.json:5-30`，`requires: chemistry`） | 全包从头到尾只有这一种“高级芯片”；光刻、封装、良率、并行都不存在。新路线 5 塑料+3 基础电路+1 晶圆换 2 个，和旧路并存但看不出稳定的“更高阶/更高效”定位。 |
| 15 | 电磁涡轮/粒子容器 | 涡轮=钢锭×2+铜线圈×2+电动机×1（`sencly_industry.js:89`）；粒子容器=涡轮×2+标准机架×1+铜锭×2（`:90`） | 这两件之后，所有高级部件的“复杂度”都只是同一基础涡轮/线圈/机架的堆叠；没有第二代涡轮、超导线圈或密封机架。 |
| 16 | 玩家星舰 `starship` | 钢锭×2 + 着色玻璃×1 + 塑料片×2 + 处理器×1 + 星际推进模块×2 + 标准机架×1（`modules/stellaris/.../starship.json:5-30`，`requires: interstellar_flight`） | 可自由起飞出大气层的星舰只放 1 个处理器和 1 个铁机架，没有飞控计算机、导航阵列、生命维持级封装。 |
| 17 | 太阳帆 `solar_sail` | 石墨×4 + 硅晶圆×2 + 钛合金板×2 + 微晶元件×1 → 8（`solar_sail.json:5-32`） | 太空光伏帆仍用微晶元件和玻璃级/早期电子件；与下一项组合暴露阶梯断裂。 |
| 18 | 运载火箭 `carrier_rocket` | 钛合金板×1 + 太阳帆×2 + 处理器×1 + 精炼燃油×2 + 粒子容器×1 → **2**（`carrier_rocket.json:5-20`） | 建造戴森球的航天运载火箭直接在 3×3 合成台/装配台一次做 2 枚，还把昂贵的太阳帆当火箭原料；没有分级箭体、发动机、飞控、总装线。 |
| 19 | 戴森工程结构块 `dyson_casing` | 钛合金板×4 + 金锭×4 + 物流结构块×1 → 4（`dyson_casing.json:5-30`，`requires: dyson_swarm`） | 恒星级巨构的专用外壳主要靠原版金锭，不用超导、光子、能量场或恒星材料；与其它机壳同为单一方块 32×32 纯色换皮。 |
| 20 | 恒星系星图仪 `star_chart` | 玻璃×3 + 铜线×2 + 指南针×1 + 基础电路板×1（`star_chart.json:5-28`，`requires: orbital_survey`） | 恒星系级导航只用指南针+基础电路；研究成本已到 16/12/4，材料门槛完全不协同。 |
| 21 | 引力透镜 `graviton_lens` | 钛合金板×4 + 玻璃×2 + 微晶元件×2 + 紫矩阵×1 → 2（`graviton_lens.json:5-28`） | 射线接收站 1.5× 聚能的核心光学件仍含普通玻璃和微晶元件；无抛光/镀膜/光学阵列部件。 |
| 22 | 星际物流无人机 `logistics_drone` | 电磁涡轮×2 + 钛合金×2 + 处理器×1 + 工业蓄电池×1 → 2（`logistics_drone.json:5-32`，`requires: planetary_logistics`） | 全自动星际物流的“无人机”使用早期电磁涡轮、普通处理器、单块电池，没有导航/AI/矢量推进/货舱分级。 |
| 23 | 科研研究本身 | 红矩阵=储能基片+电路+线圈+真空管各 1 → 4（`MatrixManufacturer.java:97-98`）；黄矩阵=结构基片+处理器+微晶+钢锭各 1 → 4（`:99-100`）；紫/绿见 `Stellaris.java:109-118` | 研究货币产物固定 4 个；研究与工厂建设缺少耦合（反复冶炼即可），没有效率/能耗/良率设计。 |
| 24 | 化工工艺配方本身 | `ChemicalTower.java:70-95`：制硫酸=硫粉×2+**铁锭×1**+玻璃×1→硫酸×2；焦化=煤×2+**沙子×1**→石墨×2+硫粉×1；塑料=精炼燃油+石墨+黏土→塑料片×4；硅晶圆=沙子×4+石墨+硫酸→晶圆×2 | 化工链是“把原版常见物直接映射成高级材料”，尤其沙子生成硫、铁锭参与制酸，缺少真实化工中间体链与副产约束，显得儿戏；也解释了为什么高级内容像换名字。 |

**解锁门槛审计**：研究节点数虽 12 个，但核心唯一在配方层真正卡住后期的是 `chem_casing/chemical_reactor/processor_from_wafer`（chemistry）、`crystal_lattice/energy_cell/energy_exchanger/structure_substrate`（structure）、`solar_panel/thermal_generator/line_probe/energy_substrate`（energy）、`jam_alarm`（precision）；大量机器/外壳无门槛。且**没有任何服务端“放置/使用机器时检查研究”**：`Research.isUnlocked`/`isTeamUnlocked` 在核心只用于配方匹配、矩阵站和研究 UI（静态搜索；`LogisticsTower`、`DysonSwarm`、`ChemicalTower` 的放置/交互均无科技检查）。这使“解锁树”更像合成表解锁，而不是工业能力阶梯。

### 2.3 main 的真实错漏/不一致

1. **文档数值过时**：`src/main/java/plan/sencly/LogisticsMath.java:5` 注释写 “PLS, 5x5x5”，实际与 README/JEI/蓝图都是 **3×3×5**（`MultiblockBlueprint.java:99,268-316`）。
2. **README 新手补给清单漏项**：`README.md:69` 列出石斧、原木、面包、煤炭、调度器、手册、扳手、初级目镜、满电初级开采器、红石粉×2；实际 `Sencly.java:170-181` 还直接给了 `Jetpack.ITEM`（喷气背包），任务/手册却把它当可选装备。
3. **任务书与已实现系统错位**：`docs/qa/dsp-stage-checklist.md` 和 `README.md:238-250` 说“8章100任务”；实际 67 可选、33 必做，且紫/绿矩阵、化工塔、戴森云/球、反物质/宇宙矩阵零任务覆盖（见 §1.3 和 §2.1）。这不是笔误，是内容缺失。
4. **语言/ID 静态门禁**：对 main 的 30 个 `ItemHints` 引用键、88 个物品模型名称核对，无缺失；`test_pack_integrity.py` 12 项全过。main 不存在明显拼错 ID/缺语言键（未发现），问题是语义和体验。
5. **化学配方不合理**（不是拼写错误）：见 §2.2 第 24 条，`ChemicalTower.java:83-94` 的“煤+沙→石墨+硫”“硫+铁+玻璃→硫酸”是逻辑谬误；若要保留趣味也至少应改成煤焦/焙烧/催化等可自洽表述。
6. **Dyson 全局归属/共享问题**：`DysonSwarm.java:145-203` 的 `SwarmData` 存在主世界 SavedData，`activeSails/activeNodes` 是服务器全局计数，`launchSail/launchRocket` 不接收队伍/恒星系 ID；`RayReceiverBE` 直接用 `getActiveSails(server.getServer())`（`DysonSwarm.java:591-605`）。多人服里任何一队发射的帆/火箭，所有队的射线接收站共享产出；没有逐节点/逐环归属与拆除回收。（设计缺陷；未启动服务器验证多人场景。）

## 3. 多方块、科技树、巨构

### 3.1 main 的 7 个多方块

`src/main/java/plan/sencly/multiblock/MultiblockBlueprint.java` 定义，`MultiblockJei.java:64-80` 展示：

| 蓝图 | main 尺寸/层数 | 控制器 | 可叠层 | 当前功能 |
|---|---|---|---:|---|
| `MATRIX_TOWER`（`MultiblockBlueprint.java:106-113,174-220`） | 3×3×3（tier1；y=-1 底座、y=0 主控层、y=1 顶盖） | `sencly:matrix_lab` | 1–4 层 | 蓝/红/黄矩阵制造（+Stellaris 紫/绿）；层数 1/1.5/2/2.5× 提速 |
| `CHEMICAL_TOWER`（`:115-123,223-266`） | 3×3×3（同上） | `chemical_reactor` | 1–4 层 | 8 条(+3 Stellaris) 物品-物品反应；60 FE/t；2.5× 封顶 |
| `PLANETARY_TOWER`（`:125-133,268-316`） | 3×3×5 | `planetary_tower` | 否 | PLS：16 频道、无人机同星运输；每架 8 件/次 |
| `INTERSTELLAR_TOWER`（`:135-139,318-374`） | 5×5×7 | `interstellar_tower` | 否 | ILS：跨维度运输，每艘 16 件，12,000 FE/趟 |
| `RAIL_EJECTOR`（`:141-148,377-423`） | 3×3×5 | `rail_ejector` | 否 | 耗太阳帆+12,000 FE/发，射太阳帆；400 上限 |
| `RAY_RECEIVER`（`:150-157`） | 3×3×5 | `ray_receiver` | 否 | 按帆/节点数线性发电；引力透镜 10 分钟 1.5×；上限 38,400 FE/t（有节点时） |
| `VERTICAL_SILO`（`:159-166`） | 3×3×5 | `vertical_silo` | 否 | 耗运载火箭+48,000 FE/枚，增加球体节点；120 上限 |

**结构/外观现状**

- 贴图：`tools/art/MultiblockArt.java` 用 Java AWT 逐像素画 32×32；`machine_casing/chem_casing/logistics_casing/dyson_casing` 全是 `cube_all` 六面同图（`assets/sencly/models/block/*.json`），`research_glass` 是半透明 cube。控制器（`chemical_reactor`、`planetary_tower`、`rail_ejector`、`ray_receiver`、`vertical_silo`）用 `cube_bottom_top` + “front”贴图，但 blockstate 无 facing 属性，四面都是同一侧图，玩家看不出朝向；所有多方块外壳只是换色 32×32 单图，没有凹凸模型、发光层、动态材质、组装动画（`MultiblockArt.java:31-43,52-108` 即全部生成逻辑）。
- 结构：7 个中全是“方底座 + 四角柱 + 四壁玻璃 + 中心空气 + 顶部环”的模板，PLS/Dyson 塔只是高度/直径/顶冠贴图变化；无分支结构、无内部功能块、无机械臂/管道/转子动画。只有矩阵塔/化工塔能叠层且只叠同一种环（4 层→2.5×），PLS/ILS/戴森设备没有升级/模块/维护/并行。
- JEI：`MultiblockJei.java:41-81,116-230,479-558` 在 176×152 的 JEI 分类里用 Minecraft `BlockRenderer` 实时把真实方块模型拼成 3D 体素预览（104×94 视口），支持左键拖拽旋转、滚轮缩放、自动旋转暂停、逐层切片、顶视 2D 网格、叠层预览、底部 BOM；这是目前**最完整**的多方块展示。但只渲染结构方块本身，没有独立模型/贴图；`setRecipe` 底部 BOM 只放 Tier 1 前 4 个物品堆叠（`MultiblockJei.java:251-259`），超过 4 种材料或层数变化时只能看文字/悬停。
- 全息投影：`MultiblockBlocks.ProjectorItem`（`:298-471`）右键主控 20 秒线框投影，`MultiblockPreviewRenderer.java:42-159` 在 `RenderLevelStageEvent.AfterParticles` 画 `RenderType.lines()` 线框 + 右上角缺块 HUD；不是填充虚影。潜行右键从物品栏扣材料自动搭建/加高（`MultiblockBlocks.java:348-471`）；**不检查科技**，只要手里有材料即可自动建造。投影仪配方仅玻璃×2+红石×1+铜线×1+铁锭×1（`structure_projector.json:5-24`），开局可做。

### 3.2 科技树 UI（main）

- `ResearchTree.java:34-47` **12 节点**：energy→{chemistry, structure}；structure→{precision, orbital_survey}；{precision, orbital_survey}→interstellar_flight→titanium_metallurgy→planetary_logistics→{interstellar_logistics, information_matrix}；{information_matrix, interstellar_logistics}→gravity_matrix→dyson_swarm。`TeamTechNet.java:127-146` 固定 3 列×4 行布局（col 0/1/2，row 0..3）。
- `TeamTechScreen.java:25-435`：双页签「解锁新内容 / 个人强化」、队伍共享进度、5 种矩阵钱包、12 节点卡片（图标+名称+成本+状态）、可研究脉冲、悬停缺料明细、方向键/鼠标/双击/Enter、个人强化 3 条线。完成度较高的 12 节点小 DAG UI；不足是节点少、每节点只解锁少量配方、无分支专精、无产线任务；5 个新图标在分支中会 fallback 回蓝矩阵（见 §4）。个人强化另有 `PersonalTech`，本审计未展开。

### 3.3 戴森球/巨构实现概念与不足（main）

- **玩法数据模型极简**：`DysonMath.java:10-39`：太阳帆上限 400、球体节点上限 120、前 30 节点是框架后 90 节点是壳板；射线站基础 160，+16/帆（封顶 6,400），+160/节点，总封顶 25,600，聚能 38,400 FE/t。`SwarmData` 只有 `activeSails/totalLaunched/activeNodes/totalRockets` 四个整数（`DysonSwarm.java:145-174`）。没有 per-node 位置、轨道参数、维护、建设成本递增、太阳风/损坏、戴森球完成度与恒星系差异；发射器/井/接收站都是“投料→计时→全局计数+1”。
- **视觉渲染**：`modules/stellaris/.../StarshipClient.java:331-465,552-977` 在 `star_space` 维度用 `RenderType.debugQuads` 程序化绘制星空、太阳/行星、戴森球与太阳帆环。戴森球不是完整球壳：最多 2–3 条经线拱肋（`archCount = activeNodes >=60 ? 3 : 2`，`:597-615`）、辐射桁架、外骨架导弧、赤道桁架，按节点比例长出来；31–120 节点把弯曲蓝色光伏板按确定性顺序填到前后半球的 panel bays（`:673-777`）。太阳帆是围绕恒星的发光小四边形环带，密度随 `ringVisualDensity` 变化（`:940-977`）。没有纹理/光照/PBR，纯顶点色三角形/四边形；只在 `star_space` 可见，主世界天空看不到；观测站是固定坐标 `[0,114,-613]` 用原版深板岩/铁栏/染色玻璃写入的静态建筑（`StarshipEntity.java:927-1034`），只有观景/停机坪，无机器交互。
- **交互/进度**：玩家只能通过合成投放太阳帆/运载火箭推动两个全局整数；没有轨道工业产线设计、发射窗口、能源分配、逐节点地图/选择；`dyson_swarm` 是最后一个研究节点，唯一用途是发电与空间翘曲器，没有反物质燃料棒/宇宙矩阵（白）等后续内容——这是“内容少/深度不够”的最大原因之一。

## 4. GPT 待测分支 `origin/development/orbital-industry` 评估

### 4.1 Git 事实

- 只有 **1 个 WIP 提交**：`15dab24`（2026-12-18 20:55，Codex，`wip: checkpoint outpost defenses, research tiers and orbital industry blueprints`），父提交就是 main `b6c845a`；`main..branch` 仅此提交。
- 132 个文件变化，`+3934 / -563`；范围：`modules/outpost` 大量新增（防御哨塔/继电器/指挥屏/雷达/敌机渲染）、核心 `FabricationRecipe`、`ResearchTree`/`CreativeTabs` 等，新增 27 个核心 JSON 配方 + 1 个 Stellaris JSON + 3 个 outpost JSON，修改 22 个核心/Stellaris 既有配方，任务 100→103，工具链/测试同步改动。

### 4.2 做完了什么、质量好的部分

1. **研究层级有真实设计意图**：`ResearchTree.java` 12→**16 节点**（增加 `metallurgy`、`lithography`、`orbital_fabrication`、`stellar_materials`）；重连依赖：`structure` 需 `metallurgy+chemistry`，`interstellar_flight` 需 `lithography+orbital_survey`，`planetary_logistics` 过 `orbital_fabrication`，`interstellar_logistics` 改由 `information_matrix` 前置。`TeamTechNet.java` 的 `layout` 改为 `{index/4,index%4}`（Node 参数顺序是 row, col），`TeamTechScreen` 支持 4×4 四行与 4 个阶段标题（01 母星材料/02 精密制造/03 异星工业/04 恒星工程），节点说明重写为更可操作的阶段指引。**方向对**，但仍只有矩阵成本、没有电压等级。
2. **配方阶梯的文本级设计比 main 强得多**：新增 `steel_gear→reinforced_frame→servo_motor→relay_board→vector_motor/sealed_frame→maglev_motor` 等中间件以及 `alloy_steel/induction_coil/focus_lens/logic_die/flight_computer/photonic_core/quantum_core/superconducting_ring/warp_drive/titanium_frame/stellar_alloy` 等；把早期 crusher/miner_mk2/turbine/particle_container/jetpack/sorter/energy_hatch 等配方上移到这些中间件。这是对“高级设备用超基础零件”的直接回应，值得作为**配方目标蓝图**。
3. **引入 `sencly:fabrication` 配方类型**（`FabricationRecipe.java`，82 行）：带 `station/requires/inputs/result/ticks/rate/hot`，支持输入/输出数量、每 tick 能量、要求节点与热配方标记；有 codec/streamCodec、输入去重、非递归校验、最多 6 输入。配合 22 个 JSON（核心 14 + Stellaris 8）覆盖感应炉、光刻间、轨道精装线三类规划工站。设计精神好。
4. **多方块蓝图从模板化改成真正的 pattern 布局**：`MultiblockBlueprint.java` 增加 `pattern(name, layers...)` 和 12 个新 Role（POWER_PORT/ITEM_PORT/HEAT_COIL/CLEAN_CASING/CLEAN_BASE/FILTER/OPTICS/LINE_RAIL/ARM/ACCELERATOR/MIRROR/BRACE）；`dimensionsLabel()` 改为从槽位动态计算；`HEAT_COIL` 强制 8 个线圈全部同级（感应或相位二选一）。新蓝图按 pattern 实测尺寸：`INDUCTION_FURNACE` **3×3×4**（36 槽）、`LITHOGRAPHY_ARRAY` **5×3×4**（60 槽）、`ORBITAL_LINE` **3×7×4**（72 槽）、`RAIL_EJECTOR` **5×7×5**（93 槽）、`RAY_RECEIVER` **7×7×5**（69 槽）、`VERTICAL_SILO` **5×5×9**（173 槽）。相比 main 的 3×3/5×5 方塔确有形态多样性；`MultiblockJei` 加 3 个新展示条目（7→10），`DysonSwarm` 同步修正三台戴森机器的 `muzzleTop/collectorTop` 坐标（rail z=6, receiver z=3, silo y=8/z=2）。
5. **前哨防御模块是有实质代码的子系统**（不是空壳）：新增 12 个 Java 文件，`ArcSentry.java`（309 行：射程 16 格/400 FE 每发/16k 储能/弹仓/聚焦镜/红石停火/只打本轮星潮/实心墙阻挡）、`Relay.java`（航路基站，继承 `Warehouse.Stock`，27 格、可作母港/前哨容器）、`DefenseNet.java`（网络帧/Order 服务端校验/雷达数据）、`CommandScreen.java`（指挥屏/雷达/常规 vs 强潮选择）、`Skimmer.java` + `SkimmerRenderer/SentryRenderer/RelayRenderer/SentryJade`；`Raid.java` 扩为常规三波与强潮 `SURGE={3,4,5,6,8}`（26 只；首领 56 血、重装 26 血/疾行者 8 血等），`OutpostService` 接入星核强潮与基站；新增 outpost 资源（模型/掉落/配方/进度 `stormbreak`/中英 lang）；任务新增 3 个可选（911 磁轨弹、912 哨塔、913 强潮）使 100→103，`QuestAudit` 更新为 103/79 rewards，双镜像同步。编译通过，新增 outpost 资源自检通过；**未实机跑 `--defense` SentryTrial，玩法/渲染手感未核实**。

### 4.3 关键缺口/风险（实测）

1. **严重：34 个核心新 ID 完全未注册、无材质/模型/lang，数据包与配方引用悬空。** 分支的 `registered_ids()` 仍为 95（未新增任何 `sencly` 物品/方块注册；`CreativeTabs` 只多了 outpost 3 项）。新配方/蓝图/代码引用了 34 个不存在的 `sencly:*`：`alloy_steel, clean_casing, clean_filter, ejector_rail, flight_computer, focus_array, focus_lens, induction_coil, induction_furnace, line_arm, line_rail, lithography_array, logic_die, maglev_motor, orbital_line, phase_coil, photon_film, photonic_core, photoresist, quantum_core, receiver_mirror, reinforced_frame, relay_board, sealed_frame, servo_motor, silicon_boule, silo_brace, steel_gear, stellar_alloy, stellar_frame, superconducting_ring, titanium_frame, vector_motor, warp_drive`。即全部新增核心中间件/3 个控制器/多种部件。  
   - **实测分支 `python -B tools/test_pack_integrity.py`：13 项中 11 过、2 败**，两个断言分别是 `MultiblockBlueprint.java` 引用未注册 `sencly:induction_coil`，以及 `alloy_steel.json` 引用未注册 `sencly:alloy_steel`（`tools/test_pack_integrity.py:78-143,148-206`）。  
   - Java 源码里没有新控制器/BlockEntity/网络/注册类；`FabricationRecipe` 仅在 `Research.java:47-53` 注册了 serializer 和 recipe type，全仓搜索显示它只被自身和 `Research.canAutomate` 引用，**没有任何机器/方块实体实际读取并执行 `sencly:fabrication`**。3 个新多方块只有 `MultiblockBlueprint` 常量、JEI 条目和 `TeamTechNet.iconForTech` 字符串引用，无主控方块、无仓室绑定实现、无 `MultiblockHost` 实现类。  
   - 后果：即便强行构建，新配方在数据加载阶段会因未知物品失败/被跳过（具体是否整包报错取决于 NeoForge 容错，未启服实测）；3 个新科技图标在 `TeamTechScreen.iconStack` 里因找不到物品 fallback 为 `sencly:matrix_blue`（`TeamTechScreen.java:96-102`），新研究节点实际像“蓝矩阵复制品”；`Stellaris.java:109-118` 把紫/绿矩阵输入改成 `photonic_core/titanium_frame`，但这两个物品不存在，导致**主线中后期紫/绿矩阵也不可生产**（比 main 更断）。  
   - 这些不是小修：需要新增 30+ 物品、3 套多方块控制器/方块实体/渲染/模型/语言/掉落/研究校验/自动化接口，才算把“配方蓝图”变成内容。当前分支只是**规格层与数据先行**。
2. **门禁/预检未闭环**：改了 `kubejs/server_scripts/sencly_industry.js` 与 `sencly_early_parts.js`，但 `tools/onboarding/preflight.py` 的 `ASSEMBLY_SCRIPTS` 期望值仍是 main 的旧哈希；按分支 `normalized_digest` 核算：industry 实际 `60526d4c5e397dbd…` vs 期望 `eb6dc356103499c8…`，early_parts 实际 `d126d350e6e06dba…` vs 期望 `292cb044fbad9c3c…`，stellaris_compat 匹配。**预检会把自身 103 任务/新脚本判为混装失败**。新增的 `tools/onboarding/test_preflight.py` 未捕获真实脚本哈希失配（本次未跑该测试，结论来自直接哈希对比）。
3. **蓝图/全息接线遗漏**：新 Role 有 12 个，但 `MultiblockNet.sendPreview` 的 switch（`MultiblockNet.java:71-81`）只映射旧 Role，全部新 Role 落入 `default -> kind 1`；`MultiblockPreviewRenderer.satisfied` 只对 kind 4/7/9 允许 `energy_hatch/item_hatch` 替身（`:28-34`），新的 `CLEAN_BASE`/`POWER_PORT`/`ITEM_PORT` 等不会正确识别仓室替换，HUD 标签 `kindLabel` 也没有新 Role，全部显示为“标准工业机械方块”；需同步改预览协议/渲染/HUD。
4. **蓝图与既有功能坐标需实机验证**：`VERTICAL_SILO` 变为 5×5×9（原 3×3×5），自动投影/20 秒线框、BOM/构建范围、`MultiblockJei` 固定 104×94 视口是否仍好用未实测；没有对应新图的布局单测（新增测试只覆盖部分资源/模型边界）。
5. **原有配方大改无迁移/兼容层**：把 crusher、miner_mk2、turbine、sorter、energy_hatch、thermal_generator、energy_cell、energy_exchanger、chemical_reactor、crystal_lattice、structure_substrate 等原料替换成新增中间件，同时降低部分铸造收益（`foundry_graphite_steel` 2→1、`foundry_steel_coils` 4→2、`saw_wire` 6→12、`mix_coils` 2→1）。旧档中已建产线/库存的中间件物品在分支里不存在，若后续不提供旧 ID 兼容或迁移脚本，玩家升级会卡死。
6. **编译/测试事实**：在 `.research` 隔离目录用本机 JDK21 对分支快照做 `javac --release 21`（classpath = `D:\.minecraft` 的 90 个库 + NeoForge/vanilla-srg + 32 个锁定依赖）：**core 76 源文件 rc=0（252 class，3.6s）、outpost 12 源文件 rc=0（26 class，2.1s）、arrival 13 源文件 rc=0、stellaris 10 源文件 rc=0、测试 14 源文件 rc=0**；仅 javac 旧 API 提示，无编译错误。说明它是“可编译的半成品”，不是“编译都过不了”；真正阻断是注册/资源/运行逻辑/门禁。`run_java_tests.py` 仍排除 `SentryTrial.java`/`Smoke.java`，`SentryTrial` 只在 `smoke.py --defense` 下运行；未启动客户端，其通过与否**未核实**。

### 4.4 明确建议

**不要直接合并/发布当前分支，也不要在它上面盲目补洞后当成主线。** 最稳路线：**以 main 为基线另起短期集成分支**（例如 `feat/gt-stages`），把 GPT 分支当“设计草案+可拣选补丁库”：

- **立即可复用**：outpost 防御子系统（12 个 Java 文件+资源+3 个 103 任务 ID，但需先跑 `smoke.py --defense`、更新 `ASSEMBLY_SCRIPTS` 哈希和镜像/预检）；`ResearchTree` 的 16 节点依赖与说明文本可摘入（在注册/图标补齐后）；`MultiblockBlueprint` 的 pattern DSL/新尺寸设计可摘入（先实现主机与方块并更新全息/预览）；`FabricationRecipe` 的数据模型可保留，但必须配套真正可消耗/生产的机器与 JEI/UI。
- **不要原样带入**：22 个 fabrication JSON + 大批引用未注册 ID 的配方（会破坏紫/绿矩阵和后期可玩性）、未完成的门禁改动、会把 main 现有完整循环打散的旧配方替换（除非配迁移/兼容和实测）。
- 若时间只够做一件事：先把 **main 的阶梯/内容框架** 规划好（见 §6），待新 ID/方块/资源管线齐备时，再把分支的配方设计作为目标材料表逐条落地；分支 WIP 提交适合 cherry-pick outpost + 蓝图/研究设计文件，不适合直接 merge。

## 5. 构建/测试现状

- 环境：Python **3.14.4**；PATH 默认 `java` 是 **17.0.3.1**（不够 JDK21），但 `tools/build.py:24-30` 的候选解析顺序会跳过不存在的 `.build/JAVA21`/空 `JAVA_HOME`，最终选中 `%APPDATA%\.minecraft\runtime\java-runtime-delta`：实测该目录有 `bin/javac.exe`，`javac -version = 21.0.7`；其 `release` 含 `jdk.compiler`，满足构建。`D:\.minecraft\libraries` 存在。  
- `tools/build.py` 的 `profile()` 实测成功：选中 `D:\.minecraft\versions\天书工程 · Sencly‘s Project 0.3.0`，对应 JAR SHA-1 符合要求，依赖 `build.dependency_files()` 找到 **32/32** 个锁定依赖且哈希全匹配（包括 7 个 addon：kubejs、rhino、oritech 1.2.14、athena、geckolib、potentials、stellaris 1.4.25；它们已在版本 `mods/` 里，所以 `.build/oritech-addons` 目录不存在也不挡构建），`libraries(p)` 找到 **90** 个库。`dependency_files(D:\.minecraft)` 直接查游戏根目录会失败（因为它不在根 `mods/`），这是预期；正常走 `profile()` 的版本目录。  
- `.build/天书工程 · Sencly‘s Project 0.3.0` 已有完整暂存：`mods/` 36 个 JAR（32 外部+4 自制），4 个自制 JAR 与 `dist/` 中的大小一致；仓库跟踪的 `mods/sencly-*.jar` 比 `dist/` 略小（应是历史提交的构建产物，不视为错误，但发布前应以 `build.py` 重新生成）。  
- **main 上已实测**：`python -B tools/test_pack_integrity.py` → `Ran 12 tests in 0.572s OK`；检查覆盖配方/ID/研究节点、战利品/方块标签、KubeJS Stellaris 兼容 ID、根/pack 镜像字节一致、蓝图/化工 ID、多方块/掉落与镐标签、语言/配置同步、32×32 贴图、模型/lang 覆盖、任务零交叉/安全间距、核心零 Mixin 与登出清理。未跑其余 Python 单测（`test_bundle.py` 无游戏依赖但会 mock build；`test_quest_layout.py`、`test_flight_quest_contract.py`、`test_reward_overlay.py` 静态可跑，本次未执行）。  
- `tools/run_java_tests.py`：已读代码（71 行，main 版）：要求 `.build/<版本>/mods/sencly-core-0.3.0.jar` 已建（现有），会编译 `src/test/java`（排除 Smoke）+ Stellaris 测试 + `QuestAudit.java` + 2 个 audit-regression 探针到 `.build/java_tests`，然后依次跑 13 个 suite/两次 QuestAudit/3 个 probe，并在 finally 删除临时目录。未实际运行（会写 `.build` 且耗时）；其依赖条件已通过 `build.profile()` 侧证。  
- `tools/smoke.py`：会创建 `.build/smoke-*` 临时目录、复制 32 依赖、用测试模式重编核心（含 Smoke）、启动真实 NeoForge 客户端（首次有窗口/图形环境、超时 350s），本次**未运行**。`smoke.py --fast` 仅加 `sencly.fastFrameworkSmoke`；分支另有 `--defense`。  
- **编译核心最快的命令/注意事项**：`tools/build.py` 全流程是 `profile()` 校验全部 32 个依赖哈希 → 复制库/依赖到暂存 → `compile_mod` 逐个模块 `javac` + 运行 `tools/art/Art.java` 生成贴图 → 写 ZIP → 复制到 `dist/`（`build.py:195-261`），比较重。若只为核心做快速迭代：  
  1. 先跑 `python -B tools/test_pack_integrity.py`（<1s）拦截 ID/资源/研究节点错误；  
  2. 从 `tools/build.py` import `build`，调用 `p,_=build.profile(); libs=build.libraries(p); deps=build.dependency_files(jar.parent)` 拼 classpath（90 库 + `net/neoforged/neoforge/21.1.211/*.jar` + `net/minecraft/client/1.21.1-20240808.144430/*-srg.jar` + 版本 mods 内 jade/ftbteams/ftblibrary/architectury/jei/ftbquests），用 runtime-delta 的 `javac -proc:none -encoding UTF-8 --release 21 -d <临时目录> $(src/main/java/**/*.java)`；本次对分支快照实测 **3.6 秒**（main 未单独跑，但依赖相同，预计同量级）；  
  3. 需要完整 JAR 时再 `python -B tools/build.py`，或设 `SENCLY_CORE_ONLY=1`（`build.py:146-153`）只构建核心；注意它仍会走绑定 profile、装包并生成 Art，不是“无副作用”的纯编译。  
  可能的坑：当前终端默认 `java` 是 17，直接调用会失败，务必用 `build.JDK`/runtime-delta；`Art.java` 在 `compile_mod` 中对 core 每次运行并改写输出目录里的贴图（不是仓库源码），但会拖慢构建；`dist/` 中 JAR 与 `mods/` 中已提交 JAR 大小不一致，改源码后务必重编并同步两者，避免“源码改了但游戏仍加载旧 JAR”。

## 6. 升级机会清单（按玩家体验/投入产出比排序）

1. **机器与零件阶梯（电压/等级体系）——最高优先**  
   现状：`machine_casing/chem_casing` 铁铜同料、单一线圈/机架/电路/处理器/能源仓贯穿全局；FE 只是单一数值，没有电压等级，前 33 个必做任务后材料升级乏力（§2）。  
   目标：建立蒸汽/初电→LV→MV→HV→EV/IV（可按项目节奏简化成 T1–T4）的外壳、导线、线圈、马达、电路板、电池、能源仓/物料仓、泵、传送元件；配方按阶段消耗对应部件，高阶段设备不得退回铁+铜+红石；保留旧物品 ID 并给旧档兼容/替代配方。  
   涉及：`Industry.java`、`CreativeTabs.java`、`Sencly.java`、`MatrixContent.java`、`ChemicalTower.java`、`LogisticsTower.java`、`TieredPower.java`、`PowerGrid.java`、`ResearchTree.java`、`data/sencly/recipe/*.json`、`sencly_industry.js`、`sencly_early_parts.js`、`lang/zh_cn.json`、`tools/test_pack_integrity.py`。  
   风险：破坏旧存档产线/配方；新物品数量大需模型/贴图/lang 一并补齐；必须加迁移与回归测试；工作量大，建议先做“材料表+外壳/电路/线圈/马达/电池/能源仓”最小闭环，再扩到高阶机器。
2. **中后期主线闭环：完成待测分支的配方设计，但先补齐 34 个注册/机器/资源**  
   现状：只有到黄矩阵+钛物流；紫/绿矩阵、化工、戴森均缺少教学/目标感；待测分支给出好方向但 34 个 ID 不存在、3 台关键工站无实体、紫绿矩阵被改断（§4）。  
   目标：用 main 为基线，落地感应炉/光刻间/轨道精装线三个真实多方块（主机、方块实体、配方缓存、能量/进度、JEI、投影、权限/归属、音效与动画），注册全部计划物品并补模型/贴图/lang；让 `FabricationRecipe` 真正被机器执行；把 `ResearchTree` 扩成 16 节点并调整图标；保留旧配方兼容或提供迁移说明。  
   涉及：新增工站类、`FabricationRecipe.java`、`Sencly.java`、`Industry.java`、`CreativeTabs.java`、`TeamTechNet.java`、`ResearchTree.java`、`Stellaris.java`、`MultiblockBlueprint.java`、`MultiblockNet.java`、`MultiblockPreviewRenderer.java`、`MultiblockJei.java`、全部新 recipe JSON、资源与 lang。  
   风险：最高——跨注册/数据包/客户端/渲染/存档；必须分 PR：A 注册+资产+无门槛可运行，B 机器逻辑+JEI/全息，C 配方/研究/任务切换；每步跑完整性+Java 单测+离线编译，最后 `smoke`；禁止直接 merge WIP。
3. **任务书重写/扩章：覆盖后期且修掉“字数多但有效覆盖少”**  
   现状：100 个任务里 67 可选，主线实际到钛物流签收；紫/绿矩阵/化工塔/戴森零任务（§1.3）。  
   目标：保留现有 100+3 个 ID 与奖励（防旧档丢失），新增第 5–7 章或用专题补足：紫/绿矩阵制造、感应炉与光刻工站、PLS→ILS 自动供能/运电、太阳帆与运载火箭产线、射线接收站聚能、强潮防守；每章给可执行的材料数量/自动化检查点；任务奖励与实际配方对齐，清除与代码不一致的数字。  
   涉及：`config/ftbquests/quests/chapters/*.snbt`、`lang/zh_cn.snbt`、`docs/data/quest-rewards.csv`、`tools/QuestAudit.java`、双镜像 `pack/config/ftbquests`、`tools/test_quest_layout.py`、`test_flight_quest_contract.py`。  
   风险：ID/依赖/奖励错位破坏旧档；SNBT 格式/双镜像易漏；新章节需做布局间距测试。ROI 高，不需要新增代码就能立刻改善玩家“知道下一步干啥”的体验。
4. **多方块外观与展示重做（保留 JEI/投影骨架）**  
   现状：7 种蓝图基本同一方塔模板；外壳是 32×32 换色 cube_all，控制器无方向模型；JEI 预览真实但 BOM 只显示 4 种；投影是线框；自动搭建无科技门槛（§3.1）。  
   目标：保留 `MultiblockBlueprint` 校验与 `MultiblockJei` 的真实方块 3D 预览/投影 HUD，先做轻重差异化：每个多方块独特轮廓/顶部造型/侧面接口/发光粒子，控制器 directional 模型+working 动画；材质从纯色平涂升级到有纹路/发光/金属度层次的 32×32（或 64×64）资产；投影支持标注功能仓/朝向/材料汇总和严格科技校验；改进 JEI 176×152 视口/多材料 BOM/分层交互。  
   涉及：`tools/art/MultiblockArt.java`/`ChemArt.java`/`LogisticsArt.java`/`DysonArt.java`、`assets/sencly/models/block` + `blockstates`、`MultiblockJei.java`、`multiblock/MultiblockPreviewRenderer.java`、`MultiblockBlocks.java`、`MultiblockBlueprint.java`、lang。  
   风险：纯客户端视觉回归/资源不匹配风险中等；先做 2–3 个旗舰设备（化工塔、ILS、垂直发射井）比全量翻新 ROI 更高；不改存档格式。
5. **机器深度：并行/超频/维护/升级模块（让工厂有决策空间）**  
   现状：多方块层数只给 1/1.5/2/2.5×提速（`speedNumerator`，矩阵/化工）、其余机器基本“投料+供电+计时产出”；无并行仓、超频、维护、故障、升级插槽；`ChemicalTower` 8 条反应也只有一个 60 FE/t 固定速率。  
   目标：先给核心多方块增加明确的并行/超频开关或模块仓（耗电/发热/维护成本 vs 吞吐），例如矩阵塔叠层改为并行批次或降低能耗；化工厂加 2 级塔盘/塔顶冷凝器；能源仓分电压/功率；机器 UI/Jade 展示产能、耗能、维护度；让后期自动化有可优化指标。  
   涉及：`ChemicalTower.java`、`MatrixManufacturer.java`、`MultiblockBlocks.java`、`DysonSwarm.java`、`LogisticsTower.java`、`Machine.java`、`Assembler.java`、`MachineFx.java`、`SenclyJade.java`、`MatrixJei.java`、lang。  
   风险：数值平衡与存档兼容；新 NBT 字段需默认值；先做单机可验证的“超频/并行”一个设备原型再推广。
6. **电力与储能阶梯（让发电/电池真正分代）**  
   现状：`PowerMath.java` 仅常数：燃煤 40、风 24–64、太阳能 48、热能 180、电池 20 万 FE/400 FE/t、能量枢纽 400 FE/t；`energy_cell` 用铜线+铁；无变压器/高压输电/线损/优先级。  
   目标：建立清晰发电阶梯（手摇/燃煤→风/光→热能/化学能→戴森）及 T1–T4 电池/能源仓/变压器；加线损或距离衰减、优先级/红石控制、跨星电力调度界面；`energy_exchanger` 移到对应电压级；太阳能/硅晶圆链联动。  
   涉及：`PowerMath.java`、`TieredPower.java`、`PowerGrid.java`、`CoalGenerator.java`、`EnergyHatchBE`（`MultiblockBlocks.java`）、`data/sencly/recipe/energy_*`/`solar_panel`/`thermal_generator`、`ResearchTree`、Jade/UI。  
   风险：旧电网数值/存档（电量和电池 NBT）兼容；线损影响旧产线需开关或默认兼容；建议在完成零件阶梯后做。
7. **物流塔深化：从“两座塔三档模式”到有深度的星际物流**  
   现状：`LogisticsTower.java` 每种塔只有 6 个货舱 + 1 个过滤器 + 无人机/船槽，3 种模式（仓储/供应/需求）、16 频道、`bulkOnly` 阈值、单次每秒至多一次调度；`LogisticsMath`：PLS 200k、ILS 600k、每架 8 件/每船 16 件、上限 16/8、跨星 12k FE；无流体/气体、无优先级/最短路/运费选择、无塔升级、无物流船实体。  
   目标：先补可视化与可读性（航线/飞船/无人机轨迹、塔状态面板、网络总览），再增加流体/气体仓、优先级/保留量、单趟批量/堆叠升级、塔模块（速度/容量/省电）、供需看板；保留旧 NBT 默认值。  
   涉及：`LogisticsTower.java`、`LogisticsMath.java`、`TeamTechNet`/JEI 说明、`DysonSwarm` 供电联动、新 GUI/渲染、lang。  
   风险：性能（大量塔/实体寻路）与旧存档兼容；先做客户端可视化+调度去重/性能保护，后加流体。
8. **戴森球/巨构：团队归属、逐节点可读进度与轨道工业玩法**  
   现状：两个全局整数（帆 400、节点 120）驱动线性发电公式；3D 渲染是程序化梁/板/环，非实体结构；没有逐节点/环规划、没有队伍并列、没有航道/火箭实体、没有维护/衰减；反物质/宇宙矩阵尚不存在（README 第 364 行自认下一步）。  
   目标：把 `SwarmData` 升级为按队伍/恒星系分桶且保存离散节点（可点击/查询/升级/拆除），太阳帆可衰变/维护，形成“轨道工业产线：材料→火箭/太阳帆→发射窗口→建设进度”；补反物质燃料棒/宇宙矩阵（白）作为 `stellar_materials/dyson_swarm` 之后的研究与消耗出口；3D 侧分阶段展示（骨架→壳板→点亮环）、观测站加入状态面板/交互开关。  
   涉及：`DysonSwarm.java`、`DysonMath.java`、`modules/stellaris/.../StarshipClient.java`、`StarshipNet.java`、`StarshipEntity.java`、`ResearchTree.java`、`MatrixManufacturer.java`、`ChemicalTower.java`、新物品/配方/任务/文档。  
   风险：存档迁移（新结构版本化）、多人一致性与网络同步、渲染性能；先做 per-team 和每节点可读数据字段，再升级 3D，最后加终局物品。
9. **配方/任务/文档/预检的语义门禁（工程保险，间接但高 ROI）**  
   现状：`test_pack_integrity.py` 只做静态词法/ID/资源检查，并未阻止本次分支“34 个新 ID 缺失 + 新节点图标 fallback”；`preflight.py` 的 `ASSEMBLY_SCRIPTS` 哈希在分支里已与真实脚本失配；README/任务数量与覆盖不一致。  
   目标：把“注册表 ID 与配方/任务/掉落/图标引用一致、所有 KubeJS 文件哈希已更新、任务里引用的物品/节点存在、研究节点在任务书有讲解、配方变更影响报告”做成离线门禁脚本/CI；`ResearchTree`、`CreativeTabs`、lang、recipes 的变更必须通过；分支的失败作为回归用例。另加一条快速“javac 核心编译”脚本，避免只靠静态测试。  
   涉及：`tools/test_pack_integrity.py`、`tools/onboarding/preflight.py`、`tools/run_java_tests.py`、新增 `tools/check_project.py`/CI 配置、`docs/README.md`。  
   风险：低技术风险，只需维护脚本/白名单；能避免再次出现“数据写了一堆但没注册/图标为空/预检自锁”的返工，建议作为本迭代的收尾。
10. **美术与反馈的统一升级（高感知但宜在第 1–4 项后）**  
    现状：README 称全物品统一 GTNH 32×32，核心 45 个物品图标+方块 32×32，确实统一但工艺是 AWT 逐像素平涂；模型字节数很小（如 `machine_casing.png` 314B、`chem_casing.png` 313B、`dyson_casing.png` 327B），机器“working”动画和音效存在但表达单一；`tools/art/Art.java` 每次构建重画图标。  
    目标：在保持辨识度的前提下重画第一批旗舰资产（多方块外壳/主控、矩阵站、化工塔、货运塔、戴森发射井），加状态灯/旋转环/粒子/开合动画与机械音；UI（科技树、JEI 多方块、投影 HUD）统一视觉语言；截图更新 README。  
    涉及：`tools/art/*`、`assets/**/textures`、`models/block`、`blockstates`、`MachineFx.java`/`FxSounds.java`、`docs/images`、`docs/qa/workshop-feedback.md`。  
    风险：美术验收主观、工时长；不要以纯色重涂替代结构改造（先做 §4/§3 的形态与模型层级，再细化贴图）；不改变注册 ID/碰撞箱。

---

### 附：后续接手最短路径

1. 先读本报告 §2、§4、§6；以 `main` 建集成分支，不要 merge `15dab24`。
2. 第一天可先落地的三件事：**（a）重写/新增任务章节补齐 5 色矩阵+化工+戴森（§6-3）**；**（b）以 main 为基线做 T1–T4 零件/外壳阶梯的规格表和最小实现（§6-1）**；**（c）修复 `preflight` 哈希与静态门禁，并将 GPT 分支的 outpost 防御作为独立 PR 实测后摘入（§6-9、§4.4）**。  
3. 每个 PR 至少跑：`python -B tools/test_pack_integrity.py`、新核心快速 `javac`（§5）、`python -B tools/run_java_tests.py`（在可用构建阶段后）、任务/奖励校验；涉及游戏内行为再排 `smoke.py`（含分支 `--defense`）。本次未启动游戏，所有实机表现/未执行测试均已在文中标注“未核实”。
