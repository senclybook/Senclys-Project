// 天书工程 · 动力车间。配方 ID 同时供 JEI 和装配台 Mk.I 读取。
ServerEvents.recipes(event => {
  const make = (id, count, shape, parts) => {
    event.shaped(Item.of('sencly:' + id, count), shape, parts).id('sencly:' + id)
  }

  // 外勤装备。现场补给可重做，二级装备沿用原机。
  make('wrench', 1, ['I I',' C ',' I '], {I:'minecraft:iron_ingot', C:'minecraft:copper_ingot'})
  make('visor', 1, ['CCC','GRG'], {C:'minecraft:copper_ingot', G:'minecraft:glass', R:'minecraft:redstone'})
  make('extractor', 1, [' G ','CRC',' I '], {G:'minecraft:glass', C:'minecraft:copper_ingot',
    R:'minecraft:redstone', I:'minecraft:iron_ingot'})
  make('visor_mk2', 1, ['SCS','GVG'], {S:'create:iron_sheet', C:'sencly:circuit',
    G:'minecraft:amethyst_shard', V:'sencly:visor'})
  make('extractor_mk2', 1, [' D ','CEC',' M '], {D:'minecraft:diamond', C:'sencly:coil',
    E:'sencly:extractor', M:'sencly:motor'})

  make('power_cell', 1, [' C ','RGR',' C '], {C:'create:copper_sheet', R:'minecraft:redstone', G:'minecraft:glass'})
  make('charging_dock', 1, [' W ','CFC','IRI'], {W:'sencly:coil', C:'create:copper_sheet',
    F:'minecraft:furnace', I:'minecraft:iron_ingot', R:'minecraft:redstone'})

  // 第一阶段：每块铜板可分成四根线，动力锯节材。
  make('copper_wire', 4, ['S'], {S:'create:copper_sheet'})
  make('coil', 1, [' W ', 'WSW', ' W '], {W:'sencly:copper_wire', S:'create:shaft'})
  make('machine_frame', 2, ['IAI', 'A A', 'IAI'], {I:'create:iron_sheet', A:'create:andesite_alloy'})
  make('motor', 1, [' I ', 'CSC', ' I '], {I:'create:iron_sheet', C:'sencly:coil', S:'create:shaft'})
  make('circuit', 2, ['WRW', 'PGP'], {W:'sencly:copper_wire', R:'minecraft:redstone',
    P:'create:copper_sheet', G:'minecraft:glass'})

  // 第二阶段：破碎和装配可以独立开工。旧设备可以继续作为升级材料。
  make('crusher', 1, ['G G', 'IFI', ' M '], {G:'create:cogwheel', I:'create:iron_sheet',
    F:'sencly:machine_frame', M:'sencly:motor'})
  make('assembler', 1, [' C ', 'MTM', 'BFB'], {C:'sencly:circuit', M:'sencly:motor',
    T:'minecraft:crafting_table', B:'sencly:belt', F:'sencly:machine_frame'})
  make('miner_mk2', 1, [' C ', 'MDM', 'IFI'], {C:'sencly:circuit', M:'sencly:motor',
    D:'sencly:miner', I:'create:iron_sheet', F:'sencly:machine_frame'})

  event.custom({
    type:'create:cutting', ingredients:[{item:'create:copper_sheet'}],
    processing_time:70, results:[{id:'sencly:copper_wire',count:6}]
  }).id('sencly:saw_wire')
  event.custom({
    type:'create:mixing', ingredients:[{item:'sencly:copper_wire'}, {item:'sencly:copper_wire'},
      {item:'sencly:copper_wire'}, {item:'sencly:copper_wire'}, {item:'create:shaft'}, {item:'create:shaft'}],
    results:[{id:'sencly:coil',count:2}]
  }).id('sencly:mix_coils')
  event.shaped(Item.of('sencly:belt',48), ['NNN','SWS','PPP'], {N:'minecraft:iron_nugget',
    S:'create:copper_sheet', W:'sencly:copper_wire', P:'#minecraft:planks'}).id('sencly:belt_roll')
  event.shaped(Item.of('sencly:splitter',4), [' B ','BCB',' B '],
    {B:'sencly:belt',C:'sencly:circuit'}).id('sencly:splitter_batch')

  // 仿 GTNH 的电路工序：基板靠搅拌器混合，覆铜靠压块机，蚀刻靠鼓风机水洗。
  event.custom({
    type:'create:mixing', ingredients:[{item:'minecraft:paper'}, {item:'minecraft:paper'},
      {item:'minecraft:clay_ball'}],
    results:[{id:'sencly:circuit_board',count:2}]
  }).id('sencly:mix_board')
  event.custom({
    type:'create:compacting', ingredients:[{item:'sencly:circuit_board'}, {item:'sencly:copper_wire'}],
    results:[{id:'sencly:coated_board',count:1}]
  }).id('sencly:coat_board')
  event.custom({
    type:'create:splashing', ingredients:[{item:'sencly:coated_board'}],
    results:[{id:'sencly:circuit',count:2}]
  }).id('sencly:etch_circuit')

  // 第三阶段：DSP 式零部件树。微晶元件 → 处理器；电动机 → 电磁涡轮 → 粒子容器 → 空间翘曲器。
  // 尺寸保持 3×3 或 3×2，便于装配台 Mk.I 备料。
  make('vacuum_tube', 2, [' G ','GWG',' G '],
    {G:'minecraft:glass', W:'sencly:copper_wire'})
  make('micro_crystal', 2, [' V ','GRG',' W '],
    {V:'sencly:vacuum_tube', G:'minecraft:glass', R:'minecraft:redstone', W:'sencly:copper_wire'})
  make('processor', 1, ['CMC',' V '],
    {C:'sencly:circuit', M:'sencly:micro_crystal', V:'sencly:vacuum_tube'})
  make('turbine', 1, [' I ','CMC',' I '],
    {I:'create:iron_sheet', C:'sencly:coil', M:'sencly:motor'})
  make('particle_container', 1, [' T ','TFC',' C '],
    {T:'sencly:turbine', F:'sencly:machine_frame', C:'create:copper_sheet'})
  make('space_warper', 1, ['PMP',' W ',' I '],
    {P:'sencly:processor', M:'create:precision_mechanism', W:'sencly:particle_container', I:'create:iron_sheet'})
})
