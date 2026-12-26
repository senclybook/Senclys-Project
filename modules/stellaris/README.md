# 航运模块

本模块保留原有命名空间和存档入口。玩家在本整合包的星图上选择航线。外部 Stellaris 的维度保留兼容入口，首航无需进入外部太阳系。

- `GalaxyData` 持久化存档身份和星图参数，`SectorAtlas` 与 `WorldAtlas` 由核心模块提供，供物流、恒星工程和航运共同读取。
- `PlanetGenerator` 绑定自有行星槽。星图只列当前存档实际启用的天体。已有槽不会因玩家探索顺序改变。
- `FlightChart` 由服务器检查目标和研究，`FlightRoute` 保存本船各地的返航坐标。跨星系需要相应的研究与曲速器。
- `StarshipEntity` 接收驾驶输入并推进物理状态。货舱持有带标记的样品，卸货后才能收纳船体。HUD 与渲染逻辑只在客户端工作。
- `LegacyTransit` 为旧维度保留应急通道。保存数据损坏时不要重建同名星图。

开发入口见 [构建说明](../../tools/README.md)，验收范围见 [候选检查](../../docs/qa/acceptance.md)。
