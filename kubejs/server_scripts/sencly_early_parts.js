// 天书工程：开局零部件制作与通电提效脚本（独立文件，不修改 preflight 锁定的 sencly_industry.js）。
// 目标：
//   1. 消除地表/地形软锁（地表铜块保底琥珀金、木浆造纸、泥沙和泥，均不破坏既有开荒工艺）；
//   2. 落实 GTNH 风格「手搓保底 → 铸造器/电动装配器低耗高产」阶梯体验，并衔接化工反应塔产物。
ServerEvents.recipes(event => {
  const mc = id => 'minecraft:' + id
  const s = id => 'sencly:' + id
  const o = id => 'oritech:' + id
  const c = id => 'create:' + id
  const powered = (id, machine, out, count, time, items) => {
    event.custom({
      type: o(machine),
      ingredients: items.map(item => ({ item: item })),
      results: [{ id: out, count: count }],
      time: time
    }).id(s(id))
  }
  const foundry = (id, out, count, time, a, b) => powered(id, 'foundry', out, count, time, [a, b])
  const assemble = (id, out, count, time, a, b, cItem, d) =>
    powered(id, 'assembler', out, count, time, [a, b, cItem, d])

  const iron = mc('iron_ingot')
  const copper = mc('copper_ingot')
  const redstone = mc('redstone')
  const glass = mc('glass')
  const steel = o('steel_ingot')
  const wire = s('copper_wire')
  const coil = s('coil')
  const motor = s('motor')
  const frame = s('machine_frame')

  // ==================== 1. 地表与全地形开荒保底（工作台） ====================
  // 地表高成本保底琥珀金：1 铜块 + 4 红石粉 -> 1 琥珀金锭（采金更省，但不致地表卡死首台铸造器）
  event.shaped(Item.of(o('electrum_ingot'), 1), [' R ', 'RCR', ' R '], {
    C: mc('copper_block'),
    R: redstone
  }).id(s('surface_electrum'))

  // 木浆造纸：3 任意木板 + 1 水桶 -> 6 纸（原版水桶自动返还空桶），沙漠/雪原不卡电路基板
  event.shapeless(Item.of(mc('paper'), 6), [
    '#minecraft:planks', '#minecraft:planks', '#minecraft:planks', mc('water_bucket')
  ]).id(s('wood_pulp_paper'))

  // 泥沙和泥：2 泥土 + 2 沙子 + 1 水桶 -> 8 黏土球（原版水桶自动返还空桶）
  event.shapeless(Item.of(mc('clay_ball'), 8), [
    mc('dirt'), mc('dirt'), mc('sand'), mc('sand'), mc('water_bucket')
  ]).id(s('mud_sand_clay'))

  // ==================== 2. 铸造器早期通电提效（零配方输入冲突） ====================
  // 燃煤/木炭直炼钢：通电立省一半铁与煤，不必等磨粉机
  foundry('foundry_coal_steel', steel, 1, 80, iron, mc('coal'))
  foundry('foundry_charcoal_steel', steel, 1, 80, iron, mc('charcoal'))
  // 化工高纯石墨炼钢：1 铁 + 1 石墨 -> 2 钢（提速且翻倍）
  foundry('foundry_graphite_steel', steel, 2, 60, iron, s('graphite'))
  // 铸造安山合金：1 铁锭 + 1 安山岩 -> 4 安山合金，解决前期扩采矿机与分合器瓶颈
  foundry('foundry_andesite_alloy', c('andesite_alloy'), 4, 72, iron, mc('andesite'))
  // 钢芯高产线圈：1 铜线 + 1 钢锭 -> 4 铜线圈（铁芯 2 倍产率）
  foundry('foundry_steel_coils', coil, 4, 80, wire, steel)
  // 铜钢复合机架：1 钢锭 + 1 铜锭 -> 4 标准机架（钢铁 2 倍产率）
  foundry('foundry_steel_frame', frame, 4, 80, steel, copper)

  // ==================== 3. 电动装配器批量零部件升级（4 槽零冲突） ====================
  // 批量标准工业机械方块：机架 + 铁 + 铜 + 钢 -> 8 个（手搓 6 个需 4 铁 4 铜）
  assemble('batch_machine_casing', s('machine_casing'), 8, 80, frame, iron, copper, steel)
  // 批量科研观察玻璃：2 玻璃 + 铜线 + 红石 -> 8 块（4 倍省玻璃，轻松叠高多方块塔）
  assemble('batch_research_glass', s('research_glass'), 8, 72, glass, glass, wire, redstone)
  // 批量动力电缆：2 铜线 + 玻璃 + 红石 -> 16 段（2 倍高产）
  assemble('batch_power_cable', s('power_cable'), 16, 60, wire, wire, glass, redstone)
  // 钢丝真空管：2 玻璃 + 铜线 + 钢锭 -> 4 支（铜极 2 倍产率）
  assemble('steel_vacuum_tube', s('vacuum_tube'), 4, 72, glass, glass, wire, steel)
  // 化工塑料直装电路板：工业塑料片 + 铜线 + 红石 + 玻璃 -> 4 块（跳过基板与覆铜板）
  assemble('plastic_circuit', s('circuit'), 4, 72, s('plastic_sheet'), wire, redstone, glass)
  // 硅晶圆直装微晶：高纯硅晶圆 + 玻璃 + 红石 + 铜线 -> 4 枚（跳过真空管）
  assemble('wafer_micro_crystal', s('micro_crystal'), 4, 80, s('silicon_wafer'), glass, redstone, wire)
  // 电装批量电磁涡轮：电动机 + 2 线圈 + 钢锭 -> 2 台（省一半钢且产出翻倍）
  assemble('electric_turbine', s('turbine'), 2, 96, motor, coil, coil, steel)
  // 电装批量粒子容器：电磁涡轮 + 机架 + 铜锭 + 钢锭 -> 2 个（涡轮消耗降为 1/4）
  assemble('electric_particle_container', s('particle_container'), 2, 112, s('turbine'), frame, copper, steel)
})
