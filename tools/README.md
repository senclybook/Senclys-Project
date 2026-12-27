# 构建与维护

开发环境使用 Windows、JDK 21、Python 3.11 或更新版本。本地需有 Java 1.21.1、NeoForge 21.1.211 的独立 PCL 实例和锁定依赖。默认从 `D:/.minecraft` 读游戏库，通过 `SENCLY_MC` 可指定其他根目录。JDK 可放在 `.build/JAVA21` 或配置 `JAVA_HOME`。

## 单一数据来源

| 修改目标 | 编辑位置 | 生成或核对 |
| --- | --- | --- |
| 工业件、科技和门槛 | 核心源码中的 ProductionParts、ProductionPolicy、ResearchTree、StudyOrders | `python -B tools/industry.py --write` |
| 多方块 | multiblock 中的 FactoryShapes、PortShapes、MultiblockBlueprint | 同一命令导出各段材料和尺寸 |
| 化工、冶金和装备 | `data/*/recipe`、KubeJS 工单及对应的机器实现 | `python -B tools/catalog.py --write` |
| 任务文字、目标、依赖和奖励 | `docs/data/dispatch.txt`、`quest-rewards.csv` | `python -B tools/story.py --apply`，随后更新索引 |
| 部件和机器表面 | `tools/art` 中的原始绘制与模型生成代码 | `python -B tools/art/generate.py --write` |
| 星港与前线客户端外观 | [独立美术工程](art/white_orange/frontier/README.md)中的模型、装备、基站及成型显示 | `python -B tools/art/white_orange/frontier/rebuild.py --check` |
| 玩家索引与旧件对照 | 上述来源和 LegacyNames | `python -B tools/catalog.py --write` |

需要新增任务时，源稿可以使用三栏「定义、中文标题、中文描述」，沿用竖线分隔。换行用 `~`。配方用量由 JEI 展示，完成状态交给 DispatchTask 和对应的服务端事件。根目录与 `pack` 中的任务和服务端脚本必须同步。

## 验证

- `python -B tools/verify.py --only offline` 做构建、静态检查、独立 Java 套件与测试类编译。
- `python -B tools/verify.py` 再启动一次独立服务端。目录由 `SENCLY_SERVER` 指定，默认 `.build/server-21.1.211`，需有 NeoForge 安装生成的 `libraries` 和使用者已经同意的 EULA 记录。
- `python -B tools/verify.py --candidate` 集中执行 [完整验收](../docs/qa/acceptance.md)。升档基线来自本地 Git 提交 `9640e10`，另保留一份未装测试类的旧模组副本便于重复核对。
- 定点重现可以用 `--only server`、`--only upgrade`、`--only opening` 或 `--only fleet`。这些模式复用最近一次构建。仅联机诊断可附加 `--seconds 180` 缩短负载阶段。

- 断点续测使用 `python -B tools/verify.py --resume .build/qa-目录名`。输入和发行物都没有变动时才可接续，旧目录保留证据。

测试工业仓储时，`--only server` 检查装配台、自动续煤和蓝图的四个朝向，`--only opening` 检查应急物资箱、两个航路基站和五波防守。测试命令只使用临时世界。

需要额外检查美术时，先按[外观工程说明](art/white_orange/frontier/README.md)生成资源。用 `python -B tools/art/white_orange/skyport/skyport.py --compile-only` 编译云港场景。去掉该参数会在隔离目录建图，再由新角色进入导出的副本验证仓储与供弹。脚本不会安装存档。

## 交付

`python -B tools/build.py` 生成隔离实例与四个自有 JAR。`python -B tools/bundle.py` 从源码编译并生成源码包与增量更新包，不包含第三方 JAR、启动器、账号或玩家存档。测试类只会注入验收目录的副本，发行文件单独核对。

通过完整验收后可用 `python -B tools/bundle.py --verified .build/qa-目录名` 打包同一批模组，避免重新编译。使用 `python -B tools/deploy.py --candidate .build/qa-目录名` 预览原有 PCL 实例的改动。关闭游戏后加 `--apply` 才会执行。脚本仅接受锁定的依赖与匹配的旧版文件，遇到本地差异会停止。新增的航线章节会登记在备份中，已有英文任务文件保持原样。仅当推进和 Oritech 增强页都占用原默认 G 且 Z 空闲时，将推进改到 Z。

部署前会在 `.build/pcl-backups` 创建带校验清单的 ZIP。要回退文件，运行 `python -B tools/deploy.py --restore 备份路径` 查看预览，确认后附加 `--apply`。它只会撤回仍匹配的改动，操作前仍会再做一次备份。世界存档应使用玩家的独立备份，详见[升级说明](../docs/qa/upgrade.md)。
