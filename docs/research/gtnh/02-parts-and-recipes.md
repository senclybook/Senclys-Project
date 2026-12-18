# GTNH 零部件、电路与机器分级调研笔记（02）

> 调研对象：GT New Horizons（Minecraft 1.7.10，GregTech 5 Unofficial）。只读调研，未修改天书工程源码。
> 时间：2026-12-18。
> 证据等级：
> - **A｜实查源码**：GT5-Unofficial `master`（本地稀疏克隆的提交 `c0015191ee8c5b07ed69215c4617683cc84fdc7c`，2026-12-18 可见）与 NewHorizonsCoreMod `master`（`6d4491a3c75fb6539750651372f44396b0a800e7`）。物品英文名用仓库内 `en_US.lang` 核对，配方数字逐行读取 Java loader。
> - **B｜实查 wiki**：GTNH 英文 wiki 的 raw wikitext，以及 GTNH 中文灰机 wiki 的渲染正文。中文条目页首自标版本：`升压、超频与并行` 2.8.4、`单方块机器` 2.8.4、`多方块机器` 2.9.0、`部件` 2.9.0、`机器` 2.8.0；站内最新稳定版为 2.9.3。
> - **C｜未直接核对**：仅出现在二手页面/表格、未能用源码或 wiki 正文逐条核验的内容，文中会明确标注。
>
> ⚠️ 两个源码仓库均取的是调研当天的 `master`，不是 2.8.x 的 tag；数值可复现，但应与天书工程自己的 MC 1.21.1 环境解耦，不能照搬物品 ID。中文译名除灰机页面明确出现的以外，均为直译，括号保留英文原名。

## 0. 先给主代理的结论

1. GTNH 的“等级”至少有三套，**不能混为一谈**：电压/EU 包等级（LV=32、MV=128……）、配方原始功率、以及机器的额定功率/额定并行。很多“为什么机器不跑/为什么没超频”都源于把三者当成一个数（见 §2）。
2. 电路不是“每级只有一个电路”。现代 GTNH 同一电压级有 **3–4 条并行电路家族**，同级的电路在配方里可互相替代；越往右/越晚的家族单条链更长、成本更高，但化学/生物线给后期产能和特殊配方留了另一条路线（见 §3）。
3. **高级部件不是“加几个高级电路”就完事**：GTNH 用“结构材质 + 线圈材质 + 电缆 + 磁体 + 橡胶/焊料/润滑剂”整套换材料来体现等级。低级到高级的配方形状几乎不变，变的是整套材料；LuV 起改用装配线，形状和耗材数量也同步跃升（见 §4）。
4. 对天书工程最直接的启发：高级机器应当同时卡 **高级电路 + 同档/高一档的功能部件 + 专用结构材料 + 更苛刻的加工设备（洁净室、装配线、研究）**，而不是只抬机器方块的数值。这样“高级机器不能再用基础零件”会自然成立。

---

## 1. 电压等级、阶段材料、外壳与电池

### 1.1 电压/EU 包上限

来源：[Electricity（英文 wiki，raw wikitext）](https://wiki.gtnewhorizons.com/wiki/Electricity)，与中文 `机器`/`升压、超频与并行` 的表格一致。

| 等级 | 英文全称 | 英文缩写 | EU/t 包上限（=1A 电压） | 中文常见叫法 | Tier 页阶段主结构材料（Casing） |
|---|---|---:|---:|---|---|
| 0 | Ultra Low Voltage | ULV | 8 | 超低压 | —（蒸汽/原始机器；不是标准超频级） |
| 1 | Low Voltage | LV | 32 | 低压 | Steel 钢 |
| 2 | Medium Voltage | MV | 128 | 中压 | Aluminium 铝 |
| 3 | High Voltage | HV | 512 | 高压 | Stainless Steel 不锈钢 |
| 4 | Extreme Voltage | EV | 2,048 | 超高压 | Titanium 钛 |
| 5 | Insane Voltage | IV | 8,192 | 强导压 | Tungstensteel 钨钢 |
| 6 | Ludicrous Voltage | LuV | 32,768 | 剧差压 | Rhodium-Plated Palladium 镀铑钯 |
| 7 | Zero Point Module | ZPM | 131,072 | 零点压 | Iridium 铱 |
| 8 | Ultimate Voltage | UV | 524,288 | 极限压 | Osmium 锇 |
| 9 | Highly Ultimate Voltage | UHV | 2,097,152 | 极高压 | Neutronium 中子素 |
| 10 | Extremely Ultimate Voltage | UEV | 8,388,608 | 超极限压 | Bedrockium 基岩素 |
| 11 | Insanely Ultimate Voltage | UIV | 33,554,432 | 极强导压 | Black Plutonium 黑钚 |
| 12 | Mega Ultimate Voltage | UMV | 134,217,728 | 极剧差压 | SpaceTime 时空 |
| 13 | Extended Mega Ultimate Voltage | UXV | 536,870,912 | 极上拓压 | Magnetohydrodynamically Constrained Star Matter |
| 14 | Maximum Voltage | MAX | 2,147,483,648 | 终压 | N/A |

- 公式：`EU_limit(tier) = 8 × 4^tier_index`，其中 ULV=0、LV=1……（Tier 页脚注说数值为近似/取整，Electricity 给出精确上限）。
- 引用来源：[Tier](https://wiki.gtnewhorizons.com/wiki/Tier)、[Electricity](https://wiki.gtnewhorizons.com/wiki/Electricity)。
- **重要纠偏**：Tier 页的 `Casing` 列是“本阶段的主结构资源”，也是各阶段机器外壳的材料风向标；它**不是**某台机器外壳的单条合成表。主代理若要“LV 机器外壳=钢板×N+电路×1”这种精确消耗，应另查具体 `Hull_*` / `Casing_*` loader，本页不把阶段材料误写成配方。UHV 之后中文译名与材料仅作速查，不建议作为天书工程近期目标。

### 1.2 电池容器与电池种类（物品名实查）

来源：GT5U `en_US.lang`（`gt.item.battery_hull.*`、`gt.item.battery.*`）。

- 电池容器（Hull，空壳）随阶段改名：
  - LV：Small Battery Hull（小电池外壳）
  - MV：Medium Battery Hull（中电池外壳）
  - HV：Large Battery Hull（大电池外壳）
  - EV：Small Sunnarium Battery（Empty，小阳光合金电池壳）
  - IV：Medium Sunnarium Battery（Empty）
  - LuV：Large Sunnarium Battery（Empty）
  - ZPM：Medium Naquadria Battery（Empty，中硅岩电池壳；注意等级名与容器名并不线性对应）
  - UV：Large Naquadria Battery（Empty）
  - UHV：Small Neutronium Battery（Empty）；UEV Medium Neutronium；UIV Large Neutronium
- 电池化学类型只查到名称，未逐条读灌装配方：LV/MV/HV 均有 Small/Medium/Large 的 Acid Battery（酸，SU 一次性）、Mercury Battery（汞，SU）、Cadmium Battery（镉，RE）、Lithium Battery（锂，RE）、Sodium Battery（钠，RE）。
- 已知一条外壳配方（源码 `MetaGeneratedItem01.craftingShapedRecipes()`）：LV Small Battery Hull ×1 = 2× Battery Alloy 板 + 1× 锡线（craftingWireTin）+ 锉刀/螺丝刀工具标记（工具不消耗）。`Battery_Hull_LV` 不是成品电池，需再装填。
- 对天书工程：**电池=外壳等级×内部化学体系×容量/是否可充电** 三维度；不要只做一条“电池等级”。

### 1.3 线缆规格（1× 绝缘线缆；2.8.1+ 数据）

来源：[Electricity § Cables and Loss](https://wiki.gtnewhorizons.com/wiki/Electricity)。完整表见该页；以下摘每级代表线缆。

| 等级 | 代表材料（1× 绝缘线缆） | 最大电压 | 最大电流 A | 损耗 EU/格/A | 衰减距离（格） |
|---|---|---:|---:|---:|---:|
| LV | Tin 锡 | 32 | 1 | 1 | 32 |
| LV | Cobalt 钴 / Lead 铅 | 32 | 2 | 1 / 2 | 32 / 16 |
| MV | Annealed Copper 退火铜 | 128 | 1 | 1 | 128 |
| MV | Copper 铜 | 128 | 1 | 2 | 64 |
| MV | Electrical Steel 电工钢 | 128 | 3 | 1 | 128 |
| HV | Gold 金 | 512 | 3 | 2 | 256 |
| HV | Silver 银 / Electrum 琥珀金 | 512 | 1 / 2 | 1 / 1 | 512 / 512 |
| HV | Kanthal 坎塔尔 | 512 | 5 | 3 | 171 |
| EV | Aluminium 铝 | 2,048 | 1 | 1 | 2,048 |
| EV | Titanium 钛 | 2,048 | 4 | 2 | 1,024 |
| EV | Black Steel 黑钢 | 2,048 | 4 | 1 | 2,048 |
| IV | Platinum 铂 | 8,192 | 2 | 1 | 8,192 |
| IV | Tungsten 钨 | 8,192 | 6 | 2 | 4,096 |
| IV | Graphene 石墨烯（无绝缘） | 8,192 | 1 | 2 | 4,096 |
| LuV | HSS-G / Osmium / Niobium-Titanium | 32,768 | 4 | 2 | 16,384 |
| LuV | Yttrium Barium Cuprate (YBCO) | 32,768 | 6 | 3 | 10,923 |
| LuV | Vanadium-Gallium | 32,768 | 4 | 4 | 8,192 |
| ZPM | Naquadah 硅岩 | 131,072 | 2 | 2 | 65,536 |
| ZPM | Trinium 三钛 | 131,072 | 6 | 3 | 43,691 |
| ZPM | Osmiridium 铱锇 | 131,072 | 16 | 1 | 131,072 |
| UV | Naquadah Alloy 硅岩合金 | 524,288 | 6 | 4 | 131,072 |
| UV | Duranium 杜兰钢 | 524,288 | 4 | 2 | 262,144 |
| UV | Stellar Alloy 恒星合金 | 524,288 | 12 | 12 | 43,690 |
| UHV | HSS-S | 2,097,152 | 8 | 4 | 524,288 |
| UHV | Ichorium 灵液素 | 2,097,152 | 12 | 8 | 262,144 |

规则：
- 线缆只能承受不超过其最大电压的 EU 包；超过会着火/熔断。超过最大电流也同理。
- 每条能量包每经过 1 格损失 `Loss` EU；表中 `Loss` 是每格每安培。未绝缘导线损耗为同材料绝缘线的 2 倍（特殊材料见原表）。
- 变压器：升压 4A 低压 → 1A 高压；降压 1A 高压 → 4A 低压；输出都有损耗。高电流/高能变压器分别 4A高→16A低、16A高→64A低。
- 实际设计含义：**线缆不是越贵越强，而是按每级“安全电压×载流×线损”三维选型**；与天书工程的能量网络应保留“电压击穿/绝缘/线损”三条规则，而不只是容量。

---

## 2. 超频、升压、并行：核心数值规则

主体来源：中文灰机 [升压、超频与并行](https://gtnh.huijiwiki.com/wiki/%E5%8D%87%E5%8E%8B%E3%80%81%E8%B6%85%E9%A2%91%E4%B8%8E%E5%B9%B6%E8%A1%8C)（2.8.4）与 [单方块机器](https://gtnh.huijiwiki.com/wiki/%E5%8D%95%E6%96%B9%E5%9D%97%E6%9C%BA%E5%99%A8)、[多方块机器](https://gtnh.huijiwiki.com/wiki/%E5%A4%9A%E6%96%B9%E5%9D%97%E6%9C%BA%E5%99%A8)（2.9.0）；英文 [Electricity § Overclocking](https://wiki.gtnewhorizons.com/wiki/Electricity) 作为交叉核对。

### 2.1 三个容易混淆的概念

- **配方原始功率**：NEI 直接显示的 EU/t，是判定电压等级和超频的基准，任何折扣前。
- **配方实际功率**：部分多方块有折扣后的 EU/t。启动条件：`额定功率 ≥ 实际并行数×配方实际功率` 且 `电压等级 ≥ 配方原始功率`（是且，不是或）。
- **额定功率**：机器运行配方时最多能抽取的功率，是决定“能否启动/能超频几次”的量，不是线缆包大小，也不是最大输入电流。
- **电压等级**：机器允许执行配方的最高“原始功率”档，和能源仓数量/安培数没有简单的“每多一个仓升一级”关系。
- 单方块：额定功率≈电压等级≈`1A×标准电压`（通常如此）；热力离心机为 2A、电弧炉为 3A（2.8.4 页明确；单方块页另记最大输入电流分别为 4A/6A 是“最大输入电流”，与额定功率区分）。单方块内部缓存=`64×机器电压` EU（例如 LV=2048 EU，HV=32768 EU）。
- 多方块：单个普通能源仓额定功率=`2A×仓电压`，但大多数机器只装一个仓时只按 `1A×仓电压` 取额定功率；装多个仓时各仓额定功率相加。单仓的电压等级按 `4A×仓电压平均` 计（相当于比仓电压高一级），这就是“单仓升压/双仓升压”机制的来源；**加第三个同压仓不会再把电压等级提一级，只加额定功率**。

### 2.2 升压（tierskipping）与双仓升压

- 常见多方块单仓：电压等级已是 `4A×仓电压`（高一级），但额定功率只有 `1A×仓电压`，因此仍跑不动高一级的配方。
- **双仓升压**：两个同等级普通能源仓，各按 `2A×仓电压` 计满额定功率，总额定=`4A×仓电压`，同时电压等级也是 `4A×仓电压`，于是能跑高一级配方。例：EBF 两个 LV 能源仓（各 32V）→ 额定 128 EU/t、电压等级 128 EU/t，可烧需要 120 EU/t 的铝锭配方；不是在“两次超频”，而是刚刚够启动。
- 单仓情况下若多方块耗电折扣 ≥75% 也可能“单仓升压”，但这是特例，不是通例。
- 2.8.0 起多个能源仓也最多只提升一个电压等级，过去“八仓升两级”已废弃。
- 不同机器有例外：例如合金炉不能升压（电压等级=仓最低/平均等特殊规则）、进阶装配线取最低仓、电路装配线组装模式甚至有降级规则；需要逐机查 Tooltip。

### 2.3 超频（Overclock）

| 超频类型 | 每次超频的功率 | 时间 | 单份总耗电 | 代表机器 |
|---|---:|---:|---:|---|
| 有损 4/2（旧称 2/4） | ×4 | ÷2 | ×2 | 绝大多数单方块、大多数多方块默认 |
| 无损 4/4 | ×4 | ÷4 | ×1（不变） | 大型化学反应釜、巨型化学反应釜、物质发生器 CPU、电路装配线、大型元素复制机、煮解池、艾萨研磨机、工业浮选机；EBF/放热壁炉在炉温满足条件时把部分有损转无损 |
| 无损 2/2 | ×2 | ÷2 | ×1 | 单方块质量发生器；聚变堆 MK1–3；全部蒸汽机器/蒸汽多方块换高压件后一次 2/2 |
| 特殊 | 各不相同 | 各不相同 | 各不相同 | 进阶装配线的激光超频、鸿蒙之眼、亚稳态黑洞遏制场等 |

关键细节（2.8.4 页）：
- 每次超频的功率倍率相对于 `实际并行数×配方实际功率`；不是只看“机器等级-配方等级”，还要看总功率够不够。单方块只会普通有损 4/2。
- **低功率地板**：实际功率低于 32 EU/t 的配方，在超频/并行计算中强制按 32 EU/t 计。ULV（1–8 EU/t）不是标准超频等级，不参与超频级数计算。后果：2 EU/t 的研磨配方可以在 HV 机里仍只显示 32 EU/t，甚至可用 LV 电网供 HV 矿处研磨机；但也不会出现“连续超频七次”。
- **取整**：以浮点 tick 逐步除以 2 或 4，最后向下取整到整数 tick，最低 1 tick。若浮点结果不足 1 tick，进入 1tOC。
- 逐 tick 的整数除法与最后统一向下取整在多数情况下等价，但实现以 `OverclockCalculator` 为准。
- 超频只影响“时间、功率”；**不影响配方产出数量、不改变配方种类**。

### 2.4 并行（Parallel）

- 单方块没有并行（永远 1）。多方块并非都有并行；默认无特殊说明通常为 1；工业高炉是 1；巨型工业高炉等巨型机固定 256；各机可查 Tooltip。
- 顺序：**先并行 → 再超频 → 最后批处理**（批处理与超频/并行独立，不增加速度或并行，只把若干次相同配方合成一次较长加工，尽量拉近 128 tick，降低 TPS 和配方检查开销；不改变产出速率）。
- 并行后的单次动作：耗电=`并行数×配方实际功率`；所有输入与产出乘以并行数；时间不变。
- 实际并行数 = `min(物料约束并行, 功率约束并行, 机器最大并行 × 1tOC补偿)`。
  - 物料约束：各输入按配方需求能支撑的最大份数（有溢出保护时还得看出空间）。
  - 功率约束：`floor(额定功率 / 配方实际功率)`。
- 并行等效于“把若干次有损超频变成无损”：`n` 并行约等于 `log4(n)` 次无损机会。因此**堆并行比堆有损超频更省电**，这是 GTNH 后期多方块压倒单方块的核心。
- 可主动调低最大并行以换取更高的实际吞吐：例：额定 131072 EU/t、最大并行 72、配方 480 EU/t。满并行 72→34560 EU/t，不足以再超频一次；降到 68→32640 EU/t，刚好再超频 1 次→130560 EU/t，等效产速 136×，高于满并行的 72×。代价是单份产物电耗升高。
- **1tOC**：若超频后浮点时间 <1 tick，则时间固定 1 tick，并把机器最大并行乘以 `ceil(1 tick / 浮点耗时)` 的补偿倍率。默认多方块支持，单方块、鸿蒙之眼、太阳聚变异化器等禁用。
- 产线校验要算“瓶颈并行”：输入不够、功率不够、最大并行，三者取最小。

### 2.5 蒸汽时代数值（单方块 vs 多方块）

- 单方块蒸汽机器：4L 蒸汽 = 1 EU（50% 效率），执行 LV 级配方，青铜基础速度=对应电力配方的 2 倍耗时；高压版本蒸汽耗速×2、耗时÷2（相当于一次 2/2 无损超频）。内部蒸汽缓存 16,000L；无自动输出。
- 八方块蒸汽加工机器（蒸汽壁炉、大型蒸汽研磨机/压缩机/离心机/洗矿厂/锻造锤/搅拌机/合金炉）：最大并行固定 8；相比同级单方块，速度 125%、单并行蒸汽耗率 62.5%，**总蒸汽效率约翻倍**；高压等级再快一倍、每秒耗汽翻倍、单份总耗汽相同；仍只能执行最高 LV 配方，不能超频，不能批处理。每台只接受专用蒸汽仓（64,000L），不接受普通输入仓里的蒸汽。
- 天书工程若做“蒸汽→电力”过渡，这个“单方块低效、多方块靠并行/效率追赶，但不能越级”的结构比单纯把蒸汽机器数值拉高更像 GTNH。

---

## 3. 电路：分级、名称与逐级合成

### 3.1 电路分级总表（目标 UHV+）

依据：英文 wiki [Circuits](https://wiki.gtnewhorizons.com/w/api.php?action=parse&page=Circuits&prop=wikitext&format=json&formatversion=2) 的家族图，加上 GT5U/NewHorizonsCoreMod 源码 `CircuitAssemblerRecipes.java` 的 `itemOutputs` 与 `en_US.lang`。表中为**英文物品原名**；同一行=同一电路家族，纵向/斜向升级；同一等级内可互换。

| 等级 | 基础/传统线 | 集成线｜处理器线 | 纳米线 | 量子线 | 晶体线 | 湿件/生物/光学线（后期） |
|---|---|---|---|---|---|---|
| ULV | Vacuum Tube（真空管，Circuit_Primitive） | — | — | — | — | — |
| LV | Electronic Circuit（IC2 电子电路） | Integrated Logic Circuit（集成逻辑电路）；Microprocessor（微处理器） | — | — | — | — |
| MV | Good Electronic Circuit（优质电子电路） | Good Integrated Circuit（优质集成电路）；Integrated Processor（集成处理器） | — | — | — | — |
| HV | Advanced Circuit（IC2 高级电路） | Processor Assembly（处理器组件） | Nano Processor（纳米处理器） | — | — | — |
| EV | — | Workstation（工作站） | Nano Assembly（纳米组件） | Quantum Processor（量子处理器） | — | — |
| IV | — | Mainframe（主机） | Nano Supercomputer（纳米超级计算机） | Quantum Assembly（量子组件） | Crystal Processor（晶体处理器） | — |
| LuV | — | Nano Mainframe（纳米主机，Circuit_Master） | —（见左） | Quantum Supercomputer（量子超级计算机） | Crystal Assembly（晶体组件） | Wetware Processor（湿件处理器） |
| ZPM | — | Quantum Mainframe（量子主机） | — | —（见左） | Crystal Supercomputer（晶体超级计算机） | Wetware Assembly（湿件组件）；Bioware Processor（生物件处理器） |
| UV | — | Crystal Mainframe（晶体主机） | — | — | —（见左） | Wetware Supercomputer（湿件超级计算机）；Bioware Assembly（生物件组件）；Optical Processor（光学处理器） |
| UHV | — | Wetware Mainframe（湿件主机） | — | — | — | Bioware Supercomputer（生物件超级计算机）；Optical Assembly（光学组件）；Exotic Processor（奇异处理器） |
| UEV | — | Bioware Mainframe（生物件主机） | — | — | — | Optical Supercomputer（光学超算）；Exotic Assembly（奇异组件）；Cosmic Processor（宇宙处理器） |
| UIV | — | Optical Mainframe（光学主机） | — | — | — | Exotic Supercomputer（奇异超算）；Cosmic Assembly（宇宙组件）；Temporally Transcendent Processor（时间超越处理器） |

补充：
- 中文灰机旧图把 LuV 附近传统线写作 Master/Elite 等；当前源码里 `Circuit_Master` 的英文名已是 **Nano Mainframe**，不能用旧名推断配方。请以表中当前 `en_US.lang` 名字为准。
- 更后期还有 Pico Circuit（UMV）、Quantum Circuit（UXV）、Planck-Scale Circuit（MAX）等，超出本次范围。UEV 后电路需要纳米芯片组装复合体（NAC）等，亦超出。
- 关键观察：**同一电压级内电路互换，但制作配方可能跨级/需要不同机器**。例如 HV 级的 Advanced Circuit 由 LV 电路组装机在 30 EU/t 下用 Good Integrated Circuit 合成；而 EV 级 Quantum Processor 的配方在 Circuit Assembler 里要 2,400 EU/t（超过 EV 单方块 2,048 的上限），实际需要更高规格的设备。这表明 GTNH 用“机器规格 + 洁净室 + 材料”共同卡进度，而不是“电路等级=制作机器等级”的单变量。

### 3.2 电路板（基板）名称

源码/语言文件中的基板物品（不是电压等级）：
- `Circuit_Board_Coated_Basic`：Coated Circuit Board（涂覆电路板，基础）
- `Circuit_Board_Phenolic_Good`：Phenolic Circuit Board（酚醛电路板，优质）
- `Circuit_Board_Plastic_Advanced`：Plastic Circuit Board（塑料电路板，高级）
- `Circuit_Board_Epoxy_Advanced`：Epoxy Circuit Board（环氧电路板，高级）
- `Circuit_Board_Fiberglass_Advanced`：Fiberglass Circuit Board（玻璃纤维电路板，高级）
- `Circuit_Board_Multifiberglass_Elite`：Multifiberglass Circuit Board（多层玻璃纤维电路板，精英）
- `Circuit_Board_Wetware_Extreme`：Wetware Circuit Board（湿件电路板）
- `Circuit_Board_Bio_Ultra`：Bio Circuit Board（生物电路板）
- 另有 `Circuit_Board_Wetware`、`Circuit_Board_Bio` 中间件；后期 Optical/Exotic/Cosmic/Transcendent 板未列入速查。
- 对照用法：涂覆板→基础/集成逻辑电路；酚醛板→Good Electronic/Good Integrated；塑料板→Microprocessor/Integrated Processor/Processor Assembly/Workstation；环氧板→Nano 系列；玻璃纤维板→Quantum 系列；多层玻璃纤维板→Crystal 系列；湿件板→Wetware 系列；生物板→Bioware 系列。注意实际有 ASMD/SoC 等替代配方，基板不能简单一对一。

### 3.3 逐级电路配方（源码可复现）

以下均来自 NewHorizonsCoreMod `CircuitAssemblerRecipes.java`，除非另注；流体为焊料（源码 `SubstituteFluidStack.soldering`，按锡/铅/焊锡合金等替代；表中以“焊料×L”写量，72L=半锭、144L=一锭）。`cleanroom` 表示 `.requiresCleanRoom()`。电路组装机单方块版从 LV 起；多数高级电路强制洁净室。

| 产出（数量） | 基板与其他输入 | 焊料 | 耗时 | EU/t | 条件 |
|---|---|---|---:|---:|---|
| Basic Electronic Circuit / Electronic Circuit（IC2 电子电路） ×1 | 涂覆板×1 + 电阻×2 + 1× 红合金导线×2 + 真空管×2 | 72L | 10s | 15 | LV；源码标注 `RECIPE_LV/2` |
| Vacuum Tube ×?（直接合成 IC2 电子电路另见下） | 见 `CraftingRecipeLoader`：电阻×2 + 红合金 1× 线缆×3 + 真空管×2 + 涂覆板×1 + 钢 item casing×1 → IC2 电子电路×1 | — | 工作台 | — | 该配方在 `CraftingRecipeLoader.java`，非 circuit assembler |
| Good Electronic Circuit ×1 | 酚醛板×1 + Electronic Circuit×2 + 二极管×2 + 铜导线×2 | 72L | 15s | 30 | `.eut(TierEU.RECIPE_LV)` |
| Integrated Logic Circuit ×1 | 涂覆板×1 + Logic IC 芯片×1 + 电阻×2 + 二极管×2 + 铜细导线×2 + 锡螺栓×2 | 72L | 10s | 15 | LV；`RECIPE_LV/2` |
| Good Integrated Circuit ×1 | 酚醛板×1 + Integrated Logic Circuit×2 + 电阻×4 + 二极管×4 + 金细导线×4 + 银螺栓×4 | 72L | 20s | 24 | 替代：电阻/二极管换 ASMD 各×1，耗时 10s |
| Advanced Circuit（IC2 advancedCircuit）×1 | Good Integrated Circuit×1 + ILC 芯片×2 + RAM 芯片×2 + 晶体管×4 + 琥珀金细导线×8 + 退火铜螺栓×8 | 72L | 40s | 30 | LV；替代：晶体管换 ASMD×1，耗时 20s |
| Microprocessor ×2 | 塑料板×1 + CPU 芯片×1 + 电阻×2 + 电容×2 + 晶体管×2 + 铜细导线×2 | 72L | 10s | 60（`RECIPE_MV/2`） | cleanroom |
| Integrated Processor ×1 | 塑料板×1 + CPU 芯片×1 + 电阻×4 + 电容×4 + 晶体管×4 + 红合金细导线×4 | 72L | 10s | 60 | cleanroom；ASMD 电阻/电容/晶体管各×1，5s |
| Processor Assembly ×1（`Circuit_Computer`→alias `Circuit_Advanced`） | 塑料板×1 + Integrated Processor×2 + 线圈×4 + 电容×8 + RAM 芯片×4 + 红合金细导线×8 | 144L | 20s | 120（`RECIPE_MV`） | cleanroom；ASMD 变体：电感×1 + 电容×2 + RAM×4 + 细线×8，10s，96 EU/t |
| Workstation ×1（`Circuit_Data`, EV 档） | 塑料板×1 + Advanced Circuit×2 + 二极管×4 + RAM 芯片×8 + 琥珀金细导线×16 + 蓝合金螺栓×16 | 144L | 20s | 120 | cleanroom；ASMD 变体：二极管×1，10s，120 EU/t |
| Mainframe ×1（`Circuit_Elite`, IV 档） | 铝框架×2 + Workstation×2 + 线圈×12 + 电容×24 + RAM 芯片×16 + 1× 退火铜导线×24 | 288L | 80s | 480（`RECIPE_HV`） | cleanroom；ASMD 变体：铝框架×2 + Workstation×2 + 电感×3 + 电容×4 + RAM×16 + 导线×16，40s，480 EU/t |
| Nano Processor ×1 | 环氧板×1 + NanoCPU 芯片×1 + SMD 电阻×8 + SMD 电容×8 + SMD 晶体管×8 + 琥珀金细导线×8 | 72L | 10s | 600 | cleanroom；ASMD 变体各×2，5s，600 EU/t |
| Nano Assembly ×1（`Circuit_Nanocomputer`, EV 档） | 环氧板×1 + Nano Processor×2 + SMD 电感×8 + SMD 电容×8 + RAM 芯片×8 + 琥珀金细导线×16 | 144L | 20s | 600 | cleanroom；ASMD 变体：电感×2 + 电容×2 + RAM×8 + 细线×16，10s，600 EU/t |
| Nano Supercomputer ×1（`Circuit_Elitenanocomputer`, IV 档） | 环氧板×1 + Nano Assembly×2 + SMD 二极管×8 + NOR 芯片×4 + RAM×16 + 琥珀金细导线×16 | 144L | 20s | 600 | cleanroom；ASMD 变体：二极管×2，10s，600 EU/t |
| Nano Mainframe ×1（`Circuit_Master`, LuV 档） | 铝框架×2 + Nano Supercomputer×2 + SMD 电感×16 + SMD 电容×32 + RAM×16 + 退火铜导线×32 | 288L | 80s | 1,920（`RECIPE_EV`，按源码常量推算） | cleanroom；源码 `.eut(TierEU.RECIPE_EV)`；ASMD 变体：电感×4 + 电容×8 + RAM×16 + 导线×32，40s |
| Quantum Processor ×1 | 玻璃纤维板×1 + Quantum CPU 芯片×1 + NanoCPU 芯片×1 + SMD 电容×12 + SMD 晶体管×12 + 铂细导线×16 | 72L | 10s | 2,400 | cleanroom；ASMD 变体各×3，5s，2,400 EU/t |
| Quantum Assembly ×1（`Circuit_Quantumcomputer`, IV 档） | 玻璃纤维板×1 + Quantum Processor×2 + SMD 电感×12 + SMD 电容×16 + RAM×4 + 铂细导线×24 | 144L | 20s | 2,400 | cleanroom；ASMD 变体：电感×3 + 电容×4 + RAM×4 + 细线×24，10s，2,400 |
| Quantum Supercomputer ×1（`Circuit_Masterquantumcomputer`, LuV 档） | 玻璃纤维板×1 + Quantum Assembly×2 + SMD 二极管×8 + NOR×4 + RAM×16 + 铂细导线×48 | 144L | 20s | 2,400 | cleanroom；ASMD 变体：二极管×2，10s，2,400 |
| Quantum Mainframe ×1（`Circuit_Quantummainframe`, ZPM 档） | 铝框架×2 + Quantum Supercomputer×2 + SMD 电感×24 + SMD 电容×48 + RAM×24 + 退火铜导线×48 | 288L | 80s | 7,680（`RECIPE_IV`） | cleanroom；ASMD 变体：电感×6 + 电容×12 + RAM×24 + 导线×48，40s，7,680 |

> 注：表中 `RECIPE_LV`/`RECIPE_MV` 等是 `TierEU.RECIPE_*`，是略低于同档电压上限的“标准配方功率”（30/120/480/1920/7680…），不是 32/128/512/2048。`600`、`2,400` 是硬编码值，不能拿 512/2048 去当 EU/t。`Nano Mainframe` 的 1,920 与 `Quantum Mainframe` 的 7,680 是按 `TierEU.RECIPE_*` 约定推算，源码表达式本身直接可见。

电路配方的设计规律：
1. **每升一条链一级，主体都是“前一级电路×2 + 新基板/新芯片 + 更昂贵的无源件 + 更贵金属线材 + 更贵螺栓/焊料”**（从 Workstation 起反复出现×2 前驱）。
2. 同级有“低门槛线”和“高门槛线”：传统线用电阻/二极管/真空管，晚期线用纳米/量子芯片与 ASMD/XSMD 小型无源件。后期线配方更长，但材料体系转向芯片、洁净室、晶体/生物/光学专用链，不是简单“把前一级翻十倍”。
3. 同族相邻级电路造价/耗时通常上台阶；高一级配方常需要前一级电路作为输入，这是“高级机器不能退回基础零件”的最直接机械化保障。

---

## 4. 零部件：分级命名、材料与逐级配方

### 4.1 总表：GTNH 用哪些材料区分等级

中文灰机 [部件](https://gtnh.huijiwiki.com/wiki/%E9%83%A8%E4%BB%B6)（2.9.0）给出材料清单，与源码配方一致。下表为“基本部件材质”。

| 等级 | 结构材质（杆/板/齿轮等） | 线圈材质（电机绕组） | 电缆 | 磁体 | 橡胶/绝缘 | 装配线焊料/润滑剂 | 对应电路需求 |
|---|---|---|---|---|---|---|---|
| LV | 铁/铸铁/钢 | 铜/退火铜 | 锡 | 磁化铁/磁化钢 | 任意橡胶 | — | LV 电路（如 LV Integrated Logic Circuit） |
| MV | 铝 | 白铜 | 铜/退火铜 | 磁化钢 | 任意橡胶 | — | MV 电路（如 MV Good Electronic/Good Integrated/Integrated Processor） |
| HV | 不锈钢 | 琥珀金 | 银（2×）/金（部分） | 磁化钢 | 任意橡胶 | — | HV 电路（Advanced Circuit/Processor Assembly 等） |
| EV | 钛 | 黑钢 | 铝/铂（部分） | 磁化钕 | 任意橡胶 | — | EV 电路（Workstation 等） |
| IV | 钨钢 | 石墨烯 | 钨 | 磁化钕 | 任意合成橡胶 | — | IV 电路（Mainframe 等） |
| LuV | 高速钢-S（HSS-S） | 钌铱合金（Ruridit） | 钇钡铜氧合金（YBCO，1×） | 磁化钐 | 合成橡胶 | 铋铅合金140（Indalloy 140）+ 润滑油 | LuV 电路（Nano Mainframe/Quantum Supercomputer/Crystal Assembly/Wetware Processor） |
| ZPM | 硅岩合金 | 铕 | 钒镓合金（4×） | 磁化钐 | 合成橡胶 | Indalloy 140 + 润滑油 | ZPM 电路（Quantum Mainframe 等） |
| UV | 中子素（中子） | 镅 | 硅岩合金（4×） | 磁化钐 | 合成橡胶 | 熔融硅岩 + Indalloy 140 + 润滑油 | UV 电路（Crystal Mainframe/Wetware Supercomputer 等） |
| UHV | 宇宙中子态素（Cosmic Neutronium） | 中子素（Neutronium） | 基岩素（Bedrockium） | 磁化钐 | 合成橡胶 | Indalloy 140 + 润滑油；有铸造步骤 | UHV 电路（Wetware Mainframe 等） |

> 上表是从总表与已查源码交叉得来的“基本材质”；`发射器/传感器/力场发生器` 用另一套外壳/内芯材质，见 §4.7。部分材料对应关系（例如 HV 电线用金/银的具体规格）在部件级会略有出入，以下文逐条配方为准。

### 4.2 配方记号与总体结论

- 记法：`板×3` 表示 3 个该材料板；`细导线×64` 是 64 个 fine wire；`线缆(1×)×2` 是 2 根 1× 线缆；`线(4×)×4` 是 4 根 4× 粗线（`wireGt04` 本身是一个物品，不是 4 根 1×）。`锭=144L`、`半锭=72L`。未另写数量者均为 1。
- **LV–IV** 的电机/活塞/泵/传送带/机械臂/发射器/传感器用工作台有序合成（`GTModHandler.addCraftingRecipe`，多标 `REVERSIBLE` 可逆），**1 个成品**。
- **LuV–UV** 的上述全部改为 **装配线（Assembly Line）**，30 秒，按部件档位使用相应电压（LuV 部件=7,680 EU/t，ZPM 部件=30,720 EU/t，UV 部件=122,880 EU/t；源码分别 `.eut(TierEU.RECIPE_IV/LuV/ZPM)`，而 `RECIPE_ZPM=122,880` 是 ZPM 电压 131,072 的 15/16 标准值），并消耗 Indalloy 140（部分另有熔融硅岩）、润滑油，且需扫描研究前一级部件。装配线输出仍多为 1 个（批量 64 个走部件装配线，不在本表展开）。
- **部件装配线（Component Assembly Line）** 可把同配方以 64 个批次产出，并减少 25% 材料用量（中文 `部件` 页明确）；故上表 LuV–UV 单件装配线配方是“标准单件成本”，不能拿它当唯一量产成本。

### 4.3 电动马达（Electric Motor）

源码：GT5U `MetaGeneratedItem01.java`（LV–IV）、`AssemblyLineRecipes.java`（LuV–UV）。

| 等级 | 磁体（磁化棒） | 结构杆/长杆 | 线圈（细导线，除注明外数量为放入格数） | 线缆 | 其他 | 设备/耗时/功率 | 产出 |
|---|---|---|---|---|---|---|---:|---:|
| LV | 磁化铁棒×1 或 磁化钢棒×1 | 铁/任意铁棒×2（第一配方）或钢棒×2（第二配方） | 铜/退火铜 1× 导线×4（每格一根，共 4 个导线物品） | 锡 1× 线缆×2 | — | 工作台 | 1 |
| MV | 磁化钢棒×1 | 铝棒×2 | 白铜 2× 导线×4 | 铜/退火铜 1× 线缆×2 | — | 工作台 | 1 |
| HV | 磁化钢棒×1 | 不锈钢棒×2 | 琥珀金 4× 导线×4 | 银 2× 线缆×2 | — | 工作台 | 1 |
| EV | 磁化钕棒×1 | 钛棒×2 | 黑钢 4× 导线×4 | 铝 2× 线缆×2 | — | 工作台 | 1 |
| IV | 磁化钕棒×1 | 钨钢棒×2 | 石墨烯 4× 导线×4 | 钨 2× 线缆×2 | — | 工作台 | 1 |
| LuV | 磁化钐棒×1 | HSS-S 长杆×2 | 钌铱合金（Ruridit）细导线×128（64×2） | YBCO 1× 线缆×2 | Indalloy 140 144L + 润滑油 250L | 装配线 30s，7,680 EU/t | 1 |
| ZPM | 磁化钐棒×2 | 硅岩合金长杆×4；另环×4、圆片×16（同为硅岩合金） | 铕细导线×192（64×3） | 钒镓合金 4× 线缆×2 | Indalloy 140 288L + 润滑油 750L | 装配线 30s，30,720 EU/t | 1 |
| UV | 磁化钐长杆×2 | 中子素长杆×4；另环×4、圆片×16 | 镅细导线×384（64×6） | 硅岩合金 4× 线缆×2 | 熔融硅岩 1,296L（9锭）+ Indalloy 140 1,296L + 润滑油 2,000L | 装配线 30s，122,880 EU/t | 1 |

马达是“母机”：活塞、泵、传送带、机械臂都要用同档马达，因此马达产能决定其他部件产能（中文 `电动马达` 页）。

### 4.4 电动活塞（Electric Piston）

| 等级 | 主体材质（板/棒/小齿轮同材质） | 输入部件与线缆 | 其他 | 设备/耗时/功率 | 产出 |
|---|---|---|---|---|---:|---:|
| LV | 钢：板×3、棒×2、小齿轮×1 | LV 电动马达×1 + 锡 1× 线缆×2 | — | 工作台 | 1 |
| MV | 铝：板×3、棒×2、小齿轮×1 | MV 电动马达×1 + 铜/退火铜 1× 线缆×2 | — | 工作台 | 1 |
| HV | 不锈钢：板×3、棒×2、小齿轮×1 | HV 电动马达×1 + 金 1× 线缆×2 | — | 工作台 | 1 |
| EV | 钛：板×3、棒×2、小齿轮×1 | EV 电动马达×1 + 铝 1× 线缆×2 | — | 工作台 | 1 |
| IV | 钨钢：板×3、棒×2、小齿轮×1 | IV 电动马达×1 + 钨 1× 线缆×2 | — | 工作台 | 1 |
| LuV | HSS-S | LuV 电动马达×1；HSS-S 板×6、环×4、圆片×32、棒×4、齿轮×1、小齿轮×2；YBCO 1× 线缆×4 | Indalloy 140 144L + 润滑油 250L | 装配线 30s，7,680 EU/t | 1 |
| ZPM | 硅岩合金 | ZPM 电动马达×1；硅岩合金板×6、环×4、圆片×32、棒×4、齿轮×1、小齿轮×2；钒镓合金 4× 线缆×4 | Indalloy 140 288L + 润滑油 750L | 装配线 30s，30,720 EU/t | 1 |
| UV | 中子素 | UV 电动马达×1；中子素板×6、环×4、圆片×32、棒×4、齿轮×1、小齿轮×2；硅岩合金 4× 线缆×4 | 熔融硅岩 1,296L + Indalloy 140 1,296L + 润滑油 2,000L | 装配线 30s，122,880 EU/t | 1 |

### 4.5 电动泵（Electric Pump）

LV–IV 工作台配方组成：电动马达×1、转子×1、螺丝×1、橡胶环×2、中型流体管道×1、1× 线缆×1。各档换料如下：

| 等级 | 马达 | 转子 | 螺丝 | 环×2 | 中型管道 | 线缆 | 产出 |
|---|---|---|---|---|---|---:|---:|
| LV | LV 电动马达 | 锡转子 | 锡螺丝 | 任意橡胶环 | 青铜中型管道 | 锡 1× 线缆 | 1 |
| MV | MV 电动马达 | 青铜转子 | 青铜螺丝 | 任意橡胶环 | 钢中型管道 | 铜/退火铜 1× 线缆 | 1 |
| HV | HV 电动马达 | 钢转子 | 钢螺丝 | 任意橡胶环 | 不锈钢中型管道 | 金 1× 线缆 | 1 |
| EV | EV 电动马达 | 不锈钢转子 | 不锈钢螺丝 | 任意橡胶环 | 钛中型管道 | 铝 1× 线缆 | 1 |
| IV | IV 电动马达 | 钨钢转子 | 钨钢螺丝 | 任意合成橡胶环 | 钨钢中型管道 | 钨 1× 线缆 | 1 |

LuV–UV 装配线（30s，输出 1）：

| 等级 | 马达 | 管道 | 板/螺丝 | 环 | 转子 | 线缆 | 焊料/润滑剂 | EU/t |
|---|---|---|---|---|---|---:|---:|
| LuV | LuV×1 | 铌钛合金小型管道×2 | HSS-S 板×2 + HSS-S 螺丝×8 | 合成橡胶×4 | HSS-S×2 | YBCO 1××2 | Indalloy 140 144L + 润滑油 250L | 7,680 |
| ZPM | ZPM×1 | 末影（Enderium）中型管道×2 | 硅岩合金板×2 + 硅岩合金螺丝×8 | 合成橡胶×8 | 硅岩合金×2 | 钒镓合金 4×线缆×2 | Indalloy 140 288L + 润滑油 750L | 30,720 |
| UV | UV×1 | 硅岩大型管道×2 | 中子素板×2 + 中子素螺丝×8 | 合成橡胶×16 | 中子素×2 | 硅岩合金 4×线缆×2 | 熔融硅岩 1,296L + Indalloy 140 1,296L + 润滑油 2,000L | 122,880 |

### 4.6 传送带（Conveyor Module）与机械臂（Robot Arm）

**传送带 LV–IV** 工作台：电动马达×2、任意橡胶板×6（IV 起为任意合成橡胶板×6）、1× 线缆×1 → 1 个。线缆分别为：LV 锡、MV 铜/退火铜、HV 金、EV 铝、IV 钨。

| 等级 | LuV 装配线 | ZPM 装配线 | UV 装配线 |
|---|---|---|---|
| 马达 | LuV×2 | ZPM×2 | UV×2 |
| 主体 | HSS-S 板×2、环×4、圆片×32 | 硅岩合金板×2、环×4、圆片×32 | 中子素板×2、环×4、圆片×32 |
| 橡胶板 | 合成橡胶×10 | 合成橡胶×20 | 合成橡胶×40 |
| 线缆（×2） | YBCO 1× | 钒镓合金 4× | 硅岩合金 4× |
| 焊料/润滑 | Indalloy 140 144L + 润滑油 250L | Indalloy 140 288L + 润滑油 750L | 熔融硅岩 1,296L + Indalloy 140 1,296L + 润滑油 2,000L |
| 时间/EU/t/产出 | 30s，7,680，×1 | 30s，30,720，×1 | 30s，122,880，×1 |

**机械臂 LV–IV** 工作台：同档电动马达×2、同档电动活塞×1、同材质棒×2、1× 线缆×3、**同档电路×1** → 1 个。材质/线缆：LV 钢/锡、MV 铝/铜、HV 不锈钢/金、EV 钛/铝、IV 钨钢/钨。

| 等级 | LuV 装配线 | ZPM 装配线 | UV 装配线 |
|---|---|---|---|
| 马达/活塞 | LuV 马达×2 + LuV 活塞×1 | ZPM 马达×2 + ZPM 活塞×1 | UV 马达×2 + UV 活塞×1 |
| 主体 | HSS-S 长杆×4、齿轮×1、小齿轮×3 | 硅岩合金长杆×4、齿轮×1、小齿轮×3 | 中子素长杆×4、齿轮×1、小齿轮×3 |
| 电路 | **LuV×2 + IV×4 + EV×8** | **ZPM×2 + LuV×4 + IV×8** | **UV×2 + ZPM×4 + LuV×8** |
| 线缆（×6） | YBCO 1× | 钒镓合金 4× | 硅岩合金 4× |
| 焊料/润滑 | Indalloy 140 576L（4锭）+ 润滑油 250L | Indalloy 140 1,152L（8锭）+ 润滑油 750L | 熔融硅岩 1,296L + Indalloy 140 2,304L（16锭）+ 润滑油 2,000L |
| 时间/EU/t/产出 | 30s，7,680，×1 | 30s，30,720，×1 | 30s，122,880，×1 |

**设计要点**：机械臂是“把前一级电路也继续吃进去”的典型：LuV 机械臂要 2 个 LuV 电路 + 4 个 IV 电路 + 8 个 EV 电路，共 14 个电路跨 3 档；而且还要本档活塞和 2 个本档马达。高级机器若大量用机械臂，会天然消耗大量高级电路，单靠基础电路无法量产。

### 4.7 发射器、传感器与力场发生器

**发射器 Emitter（LV–IV 工作台）**：黄铜/琥珀金/铬/铂/铱 `棒×4`（每档依次）+ 同档电路×2 + 锡/铜/金/铝/钨 1× 线缆×2 + 核心×1 → 1 个。核心依次为：Certus Quartz 赛特斯石英（LV）、Ender Pearl 末影珍珠（MV）、Eye of Ender 末影之眼（HV）、Quantum Eye 量子之眼（EV）、Quantum Star 量子之星（IV）。

**传感器 Sensor（LV–IV 工作台）**：钢/铝/不锈钢/钛/钨钢 `板×4` + 黄铜/琥珀金/铬/铂/铱 `棒×1` + 同档电路×1 + 核心×1 → 1 个。核心依次为 Certus Quartz 赛特斯石英（LV）、Flawless Emerald 无瑕绿宝石（MV）、Eye of Ender（HV）、Quantum Eye（EV）、Quantum Star（IV）。

**发射器/传感器 LuV–UV（装配线 30s，×1）**：

| 等级 | 框架×1 | 马达×1 | 发射器增量 | 传感器增量 | 电路×4 | 箔×192（64×3） | 线缆×7 | 焊料/额外流体 | EU/t |
|---|---|---|---|---|---|---|---|---|---:|---:|
| LuV | HSS-S 框架 | LuV 马达 | 钌铱合金棒×8 + 量子之星×1 | 钌铱合金板×8 + 量子之星×1 | LuV 电路 | 镓箔 | YBCO 1× | Indalloy 140 576L | 7,680 |
| ZPM | 硅岩合金框架 | ZPM 马达 | 铱锇合金棒×8 + 量子之星×2 | 铱锇合金板×8 + 量子之星×2 | ZPM 电路 | 三钛箔 | 钒镓合金 4× | Indalloy 140 1,152L | 30,720 |
| UV | 中子素框架 | UV 马达 | 中子素棒×8 + 重力之星×4 | 中子素板×8 + 重力之星×4 | UV 电路 | 硅岩箔 | 硅岩合金 4× | 熔融硅岩 1,296L + Indalloy 140 2,304L | 122,880 |

**力场发生器 Field Generator**：
- 中文 `部件` 页的额外部件清单给出“外壳/内芯”材质（未列数量）：LV 红钢/末影珍珠；MV 钨钢/末影之眼；HV 铌钛合金/量子之眼；EV 高速钢-G/下界之星；IV 高速钢-S/量子之星；LuV HSS-S/量子之星；ZPM 硅岩合金/量子之星；UV 中子素/重力之星；UHV 宇宙中子态素/重力之星。同一页明确说：**“造价最高的部件，通常要动用比自身电压高一到两阶的电路板。”**
- 源码 `AssemblyLineRecipes.java` 有 LuV–UV 的装配线配方：每档 30s，消耗 1 个本档框架、6 个本档板、2 个量子之星（LuV/ZPM）或 2 个重力之星（UV；源码 `Gravistar×2`）、**4 个本档发射器**、4 个 Tier 比本档高/错位的电路（LuV 配方用 ZPM 电路×4；ZPM 配方用 UV 电路×4；UV 配方用 UHV 电路×4）、4×64 本档细导线、8 根本档线缆，外加 Indalloy 140。仅作定性引用，具体细导线材质与焊料量以源码为准。
- LV–IV 的力场发生器具体工作台/组装机配方本轮**未逐条核实**；不要把“外壳/内芯材质”直接当完整合成表。

### 4.8 齿轮、转子、板、螺丝、线圈、机器外壳

- **齿轮/小齿轮/转子/板/螺丝/细导线**在 GTNH 中多为“材料形态（ore prefix）”自动配方：同一种材料经不同机器/模具加工成板、杆、螺丝、齿轮、转子、细导线。例如 `plate` 由锻造锤/弯曲机/卷板机，`gear` 由切齿/冲压/组装，`rotor` 由车床/组装，`screw` 由螺栓切割/车床。源码 `Processing*.java` 与各材料加工 loader 生成，不是几十条手写成品表；**GTNH 的“等级感”主要来自可加工材料种类，而非每级重写一套零件**。但机器部件（§4.3–4.7）是手工分档物品，这是两层不同的体系。
- 中文 `部件` 页已把泵-转子、泵-管道材质逐档列清：LV 锡/青铜、MV 青铜/钢、HV 钢/不锈钢、EV 不锈钢/钛、IV 钨钢/钨钢、LuV HSS-S/铌钛合金、ZPM 硅岩合金/末影（Enderium）、UV 中子素/硅岩、UHV 宇宙中子态素/中子素。这与 §4.5 源码完全吻合。
- **线圈（加热线圈）** 是多方块炉温的关键（不是电机绕组）。Tier 页阶段 Coil：LV Cupronickel 白铜、MV Kanthal 坎塔尔、HV Nichrome 镍铬、EV TPV-Alloy、IV HSS-G/HSS-S、LuV Naquadah/Naquadah Alloy、ZPM Trinium/Electrum Flux、UHV Awakened Draconium；更高 Infinity、Hypogen、Eternal 等。EBF 炉温需达到配方要求，线圈等级直接决定可烧材料；超过配方要求的高炉温还能把部分 4/2 有损超频转成 4/4 无损（见 §2.3）。
- **机器外壳**：见 §1.1 的 Tier 阶段主材与文首警告。GTNH 还有大量专用结构外壳（如 `Casing_Assembler`、各类 `Casing_Gearbox_*`、玻璃、线圈、管道方块、机械方块），它们由框架/板/凝胶/马达/机器人臂等单独装配，并非通用“机器外壳”一条线。例如源码 `AssemblerRecipes.java` 有 `Casing_Gearbox_TungstenSteel` = 钢板×4 + 钨钢框架×1 + IV 机械臂×2，10s，30 EU/t（`TierEU.RECIPE_LV`）；可见专用机壳本身也能反过来消耗高级部件。主代理设计天书工程时，应把“机器主机壳体/结构方块/功能仓室/控制器”拆成四层，不要只做一个 hull 道具。

---

## 5. 已核实的机器/部件级配方样例（作为“高级机器必须用高级零件”的证据）

本轮在时间限制内直接读到的整机配方如下；以下均为源码逐行核实，不补写未核实项。

### 5.0 五台核心多方块的主机（控制器）工作台配方（实查 `MTERecipeLoader.java`）

> 这是**控制器方块的合成**，不是整座结构的全部材料；结构还要按各机器页面搭外壳、仓室、线圈/管道等。工作台配方里的 `BITS | DO_NOT_CHECK_FOR_COLLISIONS` 与 `aText*` 只是模具/工具标记，不消耗。

| 主机（源码物品） | 工作台配方（展开后） | 关键观察 |
|---|---|---|
| **Electric Blast Furnace（EBF，`Machine_Multi_BlastFurnace`）** | **Heat Proof Casing（耐热机壳）×1 + `craftingBlastFurnace` 矿辞物品×3 + LV 电路×3 + 锡 1× 线缆×2** | 控制器本身是 LV 电路门槛，但 EBF 烧铝需要 MV 原始功率 120 EU/t：单个 LV 能源仓有 128 电压等级却只有 32 额定功率，带不动；两个 LV 能源仓才凑够 128 EU/t 额定，这是“双仓升压”入门教学例（中文 `升压、超频与并行`）。 |
| **Large Chemical Reactor（LCR，`Machine_Multi_LargeChemicalReactor`）** | **HV Machine Hull×1 + HV Electric Motor×1 + 大型 PTFE 管道×2 + 不锈钢 Rotor×1 + HV 电路×4** | 是纯 HV 部件的控制器；LCR 本身还是**总是 4/4 无损超频**的代表机器。结构需要的不锈钢/PTFE 材料比控制器本身更卡阶段。 |
| **Vacuum Freezer（`Machine_Multi_VacuumFreezer`）** | **Frost Proof Casing（防冻机壳）×1 + HV Electric Pump×3 + EV 电路×3 + 金 1× 线缆×2** | 机器功能是 HV 级，控制器却直接吃 **3 个 HV 泵 + 3 个 EV 电路**：电路比部件高一档，正对应中文 `部件` 页“力场发生器等高级部件/高级结构常用高一档电路”的设计手法。 |
| **Implosion Compressor（`Machine_Multi_ImplosionCompressor`）** | **Solid Steel Casing（坚固钢机壳）×1 + 强化混凝土方块×3 + HV 电路×3 + 金 1× 线缆×2** | 结构上以厚重混凝土/钢壳表达“聚爆”主题；控制器用 HV 电路×3，仍属 HV 门槛。 |
| **Assembly Line（`Machine_Multi_Assemblyline`）** | **IV Machine Hull×1 + Assembler Casing（装配机壳）×4 + IV Robot Arm×2 + IV 电路×2** | 造装配线的控制器本身就要求 **2 个 IV 机械臂 + 2 个 IV 电路 + 4 个装配机壳 + IV 外壳**；造出来后才能用它造更高级的部件（LuV 起），形成明确的“高级制造设备卡高级生产”的闭环。 |

> 说明：本节只回答“控制器怎么做、用了哪些零件”；EBF/真空冷冻机/聚爆压缩机等**具体加工配方的 EU/t、耗时和产物**（例如 EBF 烧铝 120 EU/t、LCR 的化学反应、聚爆压缩机的爆炸粉等）本轮未逐条查，不编造。EBF 的 120 EU/t 仅来自中文 `升压、超频与并行` 对铝锭配方的举例，用于解释双仓升压，不是完整 EBF 配方表。

### 5.1 洁净室控制器（Cleanroom，多方块主机）

- 来源：GT5U `AssemblerRecipes.java` 第 584–597 行；装配机（Assembler）配方，洁净室功能开启时注册。
- 输入：**HV Machine Hull ×1 + Component_Filter ×3 + 不锈钢 Rotor ×1 + HV Electric Motor ×2 + HV 级电路 ×1**；流体：熔融不锈钢 144L（1锭）。
- 耗时/功率：60s，`TierEU.RECIPE_MV`（约 120 EU/t；需 MV 级装配机功率）。
- 产出：Cleanroom 控制器 ×1。
- 解读：HV 级多方块主机却只需 MV 功率装配，但材料明确用 HV 外壳 + HV 电机×2 + HV 电路；并且需要不锈钢转子、3 个过滤元件。这是“高一级结构+低一级设备可装配”的典型，不是所有高级机器都必须用同级工作站。

### 5.2 无人机控制中心（Drone Centre）

- 来源：GT5U `AssemblerRecipes.java` 第 662–678 行。
- 输入：Assembler Casing ×1 + HV Solar Panel Cover ×4 + IV Conveyor Module ×2 + IV Robot Arm ×2 + IV Sensor ×2 + Lapotronic Energy Orb ×4 + Wireless Needs Maintenance Cover ×1 +（若有 Galacticraft：基础重型物品 ×1；否则 EV Sensor ×4）；流体：高级胶 8,000L。
- 耗时/功率：30s，`TierEU.RECIPE_IV`（7,680 EU/t）。
- 产出：Drone Centre ×1。
- 解读：典型的后期功能机器——每个关键子系统都用比机器低一档的 IV 部件（传送带/机械臂/传感器各 2，共 6 个），再加 4 个 Lapotronic 能量球。即便只是“控制中心”，也拒绝用 LV/HV 零件凑数。

### 5.3 无人机下行模块（Drone Down Link Hatch）

- 来源：GT5U `AssemblerRecipes.java` 第 680–692 行。
- 输入：Maintenance Hatch ×1 + IV Sensor ×1 + 强化方块 ×2 + EV Conveyor Module ×1；电路配置 3；流体高级胶 1,000L。
- 耗时/功率：5s，`TierEU.RECIPE_EV`（1,920 EU/t 档，`.eut(TierEU.RECIPE_EV)`）。
- 解读：连“仓室/模块”也用 IV 传感器 + EV 传送带 + 维护仓，而不是一个通用电子板。

### 5.4 消声仓（Muffler Hatch）各档

来源：GT5U `AssemblerRecipes.java` 第 1334–1440 行。全部 10s、对应档位 `TierEU.RECIPE_<TIER>`、产出 1；除 `circuit(3)` 外输入为：
- LV：LV Hull + 青铜中型管道 + 青铜转子 + LV 电动马达
- MV：MV Hull + 钢中型管道 + 钢转子 + MV 电动马达
- HV：HV Hull + 不锈钢大型管道 + 不锈钢转子 + HV 电动马达
- EV：EV Hull + 钛大型管道 + EV 电动马达 + 钛转子
- IV：IV Hull + 钨钢大型管道 + IV 电动马达 + 钨钢转子
- LuV：LuV Hull + 末影大型管道 + LuV 电动马达 + 末影转子
- ZPM：ZPM Hull + 硅岩大型管道 + ZPM 电动马达 + 硅岩合金转子
- UV：UV Hull + 下界之星大型管道 + UV 电动马达 + 中子素转子
- UHV：UHV Hull + 神秘水晶大型管道 + UHV 电动马达 + 宇宙中子态素转子

解读：**同一功能仓室逐级升级时，外壳、管道、转子、马达四件套全部随档换材质**，不是只换一个芯片。这对天书工程“仓室也要分档”很有参考价值。

### 5.5 部件级/其他已见配方

- 蒸汽阀门（Steam Valve）：LV = LV 泵 + LV 马达 + 钢齿轮×2 + circuit(5)，20s，30 EU/t；MV/HV/EV/IV 依次换 MV/HV/EV/IV 泵、马达、齿轮材质为铝/不锈钢/钛/钨钢；15s→12.5s→10s，功率按档。之后 `Steam_Regulator_<tier>` = 对应 Steam Valve + 同档电路×2，同档功率，时间 20/17.5/15/12.5/10s。
- 流体调节器（Fluid Regulator）：LV–UXV 均为对应档 Electric Pump×1 + 对应档电路×2 + circuit(3)，时间随档降低（LV 20s、MV 17.5s、HV 15s、EV 12.5s、IV 10s、LuV 7.5s、ZPM 5s、UV 2.5s、UHV/以后 1s），功率为对应档 `RECIPE_*`。
- 机器滤网 `Component_Filter`：碳网×4 + 锌箔×16，20s，30 EU/t；或钢细导线×64 + 锌箔×16 + 熔融聚乙烯 144L，20s，15 EU/t。
- 部件装配线（Component Assembly Line）和电路装配线（Circuit Assembly Line）的整机配方本轮未核实，不编造。

> **缺口声明**：已补齐 EBF、LCR、Vacuum Freezer、Implosion Compressor、Assembly Line 五台核心多方块的**控制器工作台配方**（§5.0），以及洁净室/无人机模块/消声仓等装配机配方。但仍**未完成**：Macerator/Compressor 等单方块整机逐档配方与 EU/t；Distillation Tower、Fusion Reactor 控制器配方；EBF/LCR/VF/Implosion/Assembly Line 的**加工配方数值表**（例如各种矿石在 Macerator 的 EU/t、LCR 反应、聚爆压缩机产物、聚变反应堆燃料/产物）。主代理若需补全，优先直接读 GT5U `gregtech/loaders/postload/recipes/AssemblerRecipes.java`、`AssemblyLineRecipes.java`、`gregtech/loaders/load/MTERecipeLoader.java`、`gregtech/loaders/preload/LoaderMetaTileEntities.java` 与 CoreMod `AssemblingLineRecipes.java`，比继续翻中文 wiki 的图库更快。相关页面的具体数据不要凭空补。

---

## 6. 对 GTNH 的评价：玩家称赞与诟病（基于指定/可查页面，不编评论）

说明：本轮时间有限，未做社区评论抓取；以下只归纳 wiki 与设计本身明示的取舍，二手玩家口碑若主代理需要可另开一轮搜 B 站/Reddit/贴吧。

### 6.1 wiki/设计明示的“被称赞”的优点

- **同一档电路可互换**：同一电压级有 3–4 条线路，玩家不必被单一配方卡死，可根据已有副产物和产线选择更便宜/更顺手的一条（英文 Circuits 页明确）。
- **清晰的分层与可见的回报**：单方块“用途专门、不易升级、需要整台更换”，多方块“换能源仓即可升档、常有耗电折扣和并行”，让玩家有明确动机从单方块过渡到多方块（中文 `单方块机器`/`多方块机器`）。
- **并行的能量效率高于有损超频**：并行相当于把有损超频转为无损，让造大机器、扩产线有意义；后期 1tOC 缓解卡 1 tick 的吞吐瓶颈（中文 `升压、超频与并行`）。
- **电路装配线/部件装配线**：批量 16×/64×、无损超频、减少材料，给后期自动化以规模收益；但装配线结构“分片、每片单输入、只能一个普通能源仓”的小自动化挑战被 Circuits 页当作有意设计而非缺陷。
- **维护成本被压得极低**：正常持续运行每 1000 tick 才 1/6000 概率出问题（平均约 83.3 小时/个），且可工具箱胶带无人机维护；玩家对维护的厌烦更多是“忘了修导致停机/加耗电”，不是频繁随机惩罚（中文 `多方块机器`）。

### 6.2 容易被诟病/需避免复制的痛点（wiki 自述或直接推论）

- **规则不透明、特例多**：`升压、超频与并行` 花大量篇幅解释“额定功率/电压等级/最大输入电流”三个概念，并列出多种特殊超频/特殊电压等级机器；新玩家极易把“双仓升压”和“双仓超频”混为一谈，也常误以为“每加一仓升一级”。天书工程应尽量统一规则、在 GUI 直接显示“原始功率/实际功率/并行/下次超频阈值”。
- **配方/材料链极长且跨档依赖**：机械化电路/部件配方大量需要前几级电路、多个模组成就、洁净室、装配线、扫描研究；GTNH 玩家常抱怨的“卡进度/查 NEI 查到眼花/造一堆中间件”是这种深度的副作用。应对：用任务书/像 GTNH 的投影仪、NEI 冲突分层、可读的物品名来降低认知成本。
- **单方块机器很快变鸡肋**：`单方块机器` 页直说 EV/IV 后多数会被多方块替代，且“高电压单方块通常没有实用价值”。如果天书工程也有单方块，应避免大量只改数值、没有存在理由的高压单方块。
- **浪费/卡顿风险**：管道/能源仓共用不当会溢出销毁；批处理/配方检测如果不开可造成 TPS 压力；1tOC 与并行计算复杂。天书工程若自写机器逻辑，应吸取“批处理仅合并相同配方，不改变产出率”“批处理不涨并行/不涨速度”的明确规则，并在工具层做好溢出保护。
- **后期数值膨胀**：LuV+ 配方中导线/箔动辄 3×64=192 个，电机 128–384 根细导线，产线吞吐压力巨大；GTNH 用 64× 批量的部件装配线来对冲。天书工程若照搬单件成本，必须同时提供批量产出/部件装配线，否则会被玩家骂“纯堆料”。

### 6.3 对天书工程“高级机器不能再用基础零件”的具体建议

1. **电路门槛机械化**：每档机器/功能部件硬性要求同档或“同档主电路+低一档辅助电路”的电路物品；不要允许用 LV 基础电路无视等级替代。可照 GTNH 机械臂的层级配比（本档×2 + 低一档×4 + 再低一档×8），形成“跨三档但以本档为主”的电路消耗。
2. **四个子系统同时换档**：电机、泵/流体、传动（传送带/活塞/机械臂）、传感/控制（发射器/传感器）都要求本档或 N-1 档；不要只升其中一个。GTNH 的 Drone Centre 是“一堆 IV 部件+能量球”的范例。
3. **结构材料也要升级**：主壳体、管道、转子、板、线缆随档换材料（如 §4.2 表），并设“专用结构外壳”作为独立合成层，而不是把高级机器做成“基础外壳+高级电路”。
4. **制造设备门槛**：LV 手工/工作台 → MV/HV 组装机/电路组装机+洁净室 → IV 起装配线+扫描研究 → 更高档部件装配线批量。器件等级与可制造它的机器功率要分别设定，不必强行相等，但要写清楚。
5. **耗材与辅料分层**：低档可不用焊料/润滑剂；LuV 起加高级焊料（Indalloy 140）与润滑油，UV 起加熔融硅岩。辅料本身用产线生产，能自然形成“高级机器的耗材也得先建产线”。
6. **并行/批量作为高级解锁**：高级多方块不是单纯数值×4，而应给并行、无损超频、批量产出（类似部件装配线减材料 25%），把玩家的升级感放在“效率/吞吐/自动化”上。
7. **配方里保留“形状相似、材质升级”的可读性**：同族部件从 LV 到 UV 用同一套布局/材料位，只换档位材料；玩家学会一个就能推其余，降低查表负担。GTNH 的电机/活塞/泵/传送带/机械臂正是这么做的，直到 LuV 才引入装配线的额外形状跃升。
8. **避免无意义长链**：每个高级中间件至少要有两个去处（用于机器 + 用于下一档部件/电路），否则会像某些繁琐模组一样变成“为了合成而合成”的过路物品。

---

## 7. GTNH 式零部件阶梯速查表

> 只填本轮**有来源支撑**的项目；`—` 表示该级无此物品/未核实，不编造。电路写该档可用主名（同档可互换，完整名见 §3.1）。电池写“成品类型/容器”；线缆写该档代表。外壳写 Tier 页阶段主结构材料（非单配方）；各档详细输入见 §4。

| 等级 | 电路（同级可互换） | 马达 | 泵 | 活塞 | 传送带 | 机械臂 | 电池 | 线缆（代表） | 外壳/阶段主材 |
|---|---|---|---|---|---|---|---|---|---|
| ULV | Vacuum Tube | — | — | — | — | — | — | Red Alloy 红合金（8V） | 蒸汽/原始设备（无标准电力机壳） |
| LV | Electronic Circuit；Integrated Logic Circuit；Microprocessor | 铁/钢磁棒 + 铁/钢杆 + 铜/退火铜线 + 锡线缆 | 锡转子 + 青铜管道 + 橡胶环 + LV 马达 | 钢板×3 + 钢棒×2 + 钢小齿轮 + LV 马达 | LV 马达×2 + 橡胶板×6 + 锡线缆 | LV 马达×2 + LV 活塞 + 钢棒×2 + LV 电路 + 锡线缆×3 | Small Battery Hull（电池合金板×2+锡线）；酸/汞一次性，镉/锂/钠可充 | Tin 锡（32V，1A，1 损） | Steel 钢 |
| MV | Good Electronic Circuit；Good Integrated Circuit；Integrated Processor | 磁化钢棒 + 铝杆 + 白铜 2×线 + 铜线缆 | 青铜转子 + 钢管道 + 橡胶环 + MV 马达 | 铝板×3 + 铝棒×2 + 铝小齿轮 + MV 马达 | MV 马达×2 + 橡胶板×6 + 铜线缆 | MV 马达×2 + MV 活塞 + 铝棒×2 + MV 电路 + 铜线缆×3 | Medium Battery Hull（中壳）+ 同级化学体系 | Annealed Copper 退火铜（128V，1A，1 损）；Electrical Steel（3A） | Aluminium 铝 |
| HV | Advanced Circuit；Processor Assembly；Nano Processor | 磁化钢棒 + 不锈钢杆 + 琥珀金 4×线 + 银线缆 | 钢转子 + 不锈钢管道 + 橡胶环 + HV 马达 | 不锈钢板×3 + 不锈钢棒×2 + 不锈钢小齿轮 + HV 马达 | HV 马达×2 + 橡胶板×6 + 金线缆 | HV 马达×2 + HV 活塞 + 不锈钢棒×2 + HV 电路 + 金线缆×3 | Large Battery Hull（大壳）+ 同级化学体系 | Gold 金（512V，3A，2 损）；Silver/Electrum 低损 | Stainless Steel 不锈钢 |
| EV | Workstation；Nano Assembly；Quantum Processor | 磁化钕棒 + 钛杆 + 黑钢 4×线 + 铝线缆 | 不锈钢转子 + 钛管道 + 橡胶环 + EV 马达 | 钛板×3 + 钛棒×2 + 钛小齿轮 + EV 马达 | EV 马达×2 + 橡胶板×6 + 铝线缆 | EV 马达×2 + EV 活塞 + 钛棒×2 + EV 电路 + 铝线缆×3 | Small Sunnarium Battery（小阳光合金壳） | Aluminium 铝（2048V，1A，1 损）；Black Steel（4A） | Titanium 钛 |
| IV | Mainframe；Nano Supercomputer；Quantum Assembly；Crystal Processor | 磁化钕棒 + 钨钢杆 + 石墨烯 4×线 + 钨线缆 | 钨钢转子 + 钨钢管道 + 合成橡胶环 + IV 马达 | 钨钢板×3 + 钨钢棒×2 + 钨钢小齿轮 + IV 马达 | IV 马达×2 + 合成橡胶板×6 + 钨线缆 | IV 马达×2 + IV 活塞 + 钨钢棒×2 + IV 电路 + 钨线缆×3 | Medium Sunnarium Battery（中阳光合金壳） | Platinum 铂（8192V，2A，1 损）；Tungsten（6A，2 损） | Tungstensteel 钨钢 |
| LuV | Nano Mainframe；Quantum Supercomputer；Crystal Assembly；Wetware Processor | 磁化钐棒 + HSS-S 长杆×2 + Ruridit 细导线×128 + YBCO 线缆×2；装配线 | HSS-S 转子×2 + HSS-S 板×2 + HSS-S 螺丝×8 + 合成橡胶环×4 + 铌钛小管道×2 + LuV 马达 + YBCO×2 | HSS-S 板×6 + 环×4 + 圆片×32 + 棒×4 + 齿轮×1 + 小齿轮×2 + LuV 马达；装配线 | 2 LuV 马达 + HSS-S 板×2/环×4/圆片×32 + 合成橡胶板×10 + YBCO×2；装配线 | 2 LuV 马达 + LuV 活塞 + HSS-S 长杆×4/齿轮×1/小齿轮×3 + LuV 电路×2+IV×4+EV×8 + YBCO×6；装配线 | Large Sunnarium Battery（大阳光合金壳） | YBCO（32768V，6A，3 损）；HSS-G/Osmium（4A，2 损） | Rhodium-Plated Palladium 镀铑钯 |
| ZPM | Quantum Mainframe；Crystal Supercomputer；Wetware Assembly；Bioware Processor | 磁化钐棒×2 + 硅岩合金长杆×4/环×4/圆片×16 + 铕细导线×192 + 钒镓 4×线缆×2；装配线 | 硅岩合金转子×2 + 板×2 + 螺丝×8 + 合成橡胶环×8 + 末影中型管道×2 + ZPM 马达 + 钒镓 4××2；装配线 | 硅岩合金板×6/环×4/圆片×32/棒×4/齿轮×1/小齿轮×2 + ZPM 马达；装配线 | 2 ZPM 马达 + 硅岩合金板×2/环×4/圆片×32 + 合成橡胶板×20 + 钒镓 4××2；装配线 | 2 ZPM 马达 + ZPM 活塞 + 硅岩合金长杆×4/齿轮×1/小齿轮×3 + ZPM×2+LuV×4+IV×8 电路 + 钒镓 4××6；装配线 | Medium Naquadria Battery（中硅岩壳） | Naquadah 硅岩（131072V，2A，2 损）；Osmiridium（16A，1 损） | Iridium 铱 |
| UV | Crystal Mainframe；Wetware Supercomputer；Bioware Assembly；Optical Processor | 磁化钐长杆×2 + 中子素长杆×4/环×4/圆片×16 + 镅细导线×384 + 硅岩合金 4×线缆×2 + 熔融硅岩/Indalloy/润滑；装配线 | 中子素转子×2 + 板×2 + 螺丝×8 + 合成橡胶环×16 + 硅岩大型管道×2 + UV 马达 + 硅岩合金 4××2；装配线 | 中子素板×6/环×4/圆片×32/棒×4/齿轮×1/小齿轮×2 + UV 马达；装配线 | 2 UV 马达 + 中子素板×2/环×4/圆片×32 + 合成橡胶板×40 + 硅岩合金 4××2；装配线 | 2 UV 马达 + UV 活塞 + 中子素长杆×4/齿轮×1/小齿轮×3 + UV×2+ZPM×4+LuV×8 电路 + 硅岩合金 4××6；装配线 | Large Naquadria Battery（大硅岩壳） | Naquadah Alloy 硅岩合金（524288V，6A，4 损）；Duranium（4A，2 损） | Osmium 锇 |
| UHV | Wetware Mainframe；Bioware Supercomputer；Optical Assembly；Exotic Processor | 马达名称已列；具体单件装配线配方本轮未读 | 同类换宇宙中子态素/中子素，具体未读 | 同类换宇宙中子态素，具体未读 | 同类换宇宙中子态素，具体未读 | 同类，具体未读 | Small Neutronium Battery（小中子素壳） | HSS-S（2097152V，8A，4 损）；Ichorium（12A，8 损） | Neutronium 中子素 |

---

## 8. 参考链接与文件索引

- 中文灰机：
  - [机器](https://gtnh.huijiwiki.com/wiki/%E6%9C%BA%E5%99%A8)（2.8.0）
  - [单方块机器](https://gtnh.huijiwiki.com/wiki/%E5%8D%95%E6%96%B9%E5%9D%97%E6%9C%BA%E5%99%A8)（2.8.4）
  - [多方块机器](https://gtnh.huijiwiki.com/wiki/%E5%A4%9A%E6%96%B9%E5%9D%97%E6%9C%BA%E5%99%A8)（2.9.0）
  - [升压、超频与并行](https://gtnh.huijiwiki.com/wiki/%E5%8D%87%E5%8E%8B%E3%80%81%E8%B6%85%E9%A2%91%E4%B8%8E%E5%B9%B6%E8%A1%8C)（2.8.4）
  - [部件](https://gtnh.huijiwiki.com/wiki/%E9%83%A8%E4%BB%B6)（2.9.0）
  - [电动马达](https://gtnh.huijiwiki.com/wiki/%E7%94%B5%E5%8A%A8%E9%A9%AC%E8%BE%BE)（2.9.2）
- 英文 wiki raw wikitext：
  - [Tier](https://wiki.gtnewhorizons.com/wiki/Tier)
  - [Electricity](https://wiki.gtnewhorizons.com/wiki/Electricity)
  - [Circuits](https://wiki.gtnewhorizons.com/wiki/Circuits)
  - [Covers](https://wiki.gtnewhorizons.com/wiki/Covers)
- 源码（本地 `.research/gtnh/_raw/`，供复核）：
  - GT5-Unofficial：`gregtech/common/items/MetaGeneratedItem01.java`（LV–IV 部件工作台配方、LV 电池壳）、`gregtech/loaders/postload/recipes/AssemblerRecipes.java`（洁净室、Drone Centre、消声仓等）、`gregtech/loaders/postload/recipes/AssemblyLineRecipes.java`（LuV–UV 部件装配线）、`gregtech/loaders/postload/CraftingRecipeLoader.java`（IC2 电子电路）、`gregtech/api/enums/ItemList.java`、`gregtech/api/enums/TierEU.java`、`src/main/resources/assets/gregtech/lang/en_US.lang`。
  - NewHorizonsCoreMod：`com/dreammaster/gthandler/recipes/CircuitAssemblerRecipes.java`（处理器/纳米/量子等电路逐级配方）、`CircuitAssemblyLineRecipes.java`、`AssemblingLineRecipes.java`。
- 未完成项：EBF、LCR、Distillation Tower、Vacuum Freezer、Implosion Compressor、Assembly Line、Fusion Reactor 与 Macerator/Compressor 的整机配方表；力场发生器 LV–IV 单件配方；`电路板` 单页的图片/页签内容（仅由源码取得名称）。建议后续单独一轮使用已克隆源码中的 `MTERecipeLoader.java`、`AssemblerRecipes.java` 与 `AssemblyLineRecipes.java` 补齐，不要凭空补数字。
