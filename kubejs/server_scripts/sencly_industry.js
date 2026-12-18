// 天书工程：Create 仅用于开荒，通电后由铸造器与装配台 Mk.I 接手。
ServerEvents.recipes(event => {
  const mc = id => 'minecraft:' + id
  const s = id => 'sencly:' + id
  const o = id => 'oritech:' + id
  const make = (id, count, shape, parts, output) => {
    event.shaped(Item.of(output || s(id), count), shape, parts).id(s(id))
  }
  // 格式与 Oritech 1.2.14 随包配方相同；重复的条目分别占用输入槽。
  const powered = (id, machine, out, count, time, items) => {
    event.custom({ type: o(machine), ingredients: items.map(item => ({ item: item })),
      results: [{ id: out, count: count }], time: time }).id(s(id))
  }
  const foundry = (id, out, count, a, b) => powered(id, 'foundry', out, count, 80, [a,b])
  // Move Oritech-exclusive parts to the same powered station. Keep tags and quantities.
  const research = {
    focus_lens: 'chemistry', sealed_frame: 'precision', vector_motor: 'precision',
    maglev_motor: 'orbital_fabrication'
  }
  const station = (id, ingredients, result, ticks) => {
    event.custom({ type: 'sencly:assembly', pattern: ['AB','CD'],
      key: { A: ingredients[0], B: ingredients[1], C: ingredients[2], D: ingredients[3] },
      result: result, ticks: ticks, requires: research[id] || '' }).id(s(id))
  }
  const assemble = (id, out, count, time, a, b, c, d) =>
    station(id, [a,b,c,d].map(item => ({ item: item })), { id:s(out), count:count }, time)
  event.forEachRecipe({ type: 'oritech:assembler', mod: 'oritech' }, recipe => {
    const original = JSON.parse(recipe.json.toString())
    station('station/' + recipe.getId().toString().split(':')[1], original.ingredients,
      original.results[0], original.time)
  })
  event.remove({ type: 'oritech:assembler' })
  event.remove({ output: 'oritech:assembler_block' })


  const iron = mc('iron_ingot')
  const copper = mc('copper_ingot')
  const redstone = mc('redstone')
  const steel = o('steel_ingot')
  const wire = s('copper_wire')
  const coil = s('coil')
  const motor = s('motor')
  const frame = s('machine_frame')
  const circuit = s('circuit')

  // 仅开荒工艺；每项均另有电气化途径。
  make('copper_wire', 4, ['S'], {S:'create:copper_sheet'})
  make('coil', 1, [' W ', 'WSW', ' W '], {W:wire, S:'create:shaft'})
  make('machine_frame', 2, ['IAI', 'A A', 'IAI'], {I:'create:iron_sheet', A:'create:andesite_alloy'})
  make('motor', 1, [' I ', 'CSC', ' I '], {I:'create:iron_sheet', C:coil, S:'create:shaft'})
  make('bootstrap_generator', 1, ['CCC','MFM','IRI'],
    {C:copper,M:motor,F:mc('furnace'),I:iron,R:redstone}, o('basic_generator_block'))
  make('bootstrap_foundry', 1, ['CCC','CBC','EME'],
    {C:copper,B:mc('cauldron'),E:o('electrum_ingot'),M:motor}, o('foundry_block'))

  // 旧存档不用为找到镍矿而强制加载新区块。
  make('bootstrap_pulverizer', 1, ['SIS','BCB','SMS'],
    {S:steel,I:iron,B:mc('copper_block'),C:mc('piston'),M:motor}, o('pulverizer_block'))

  // Foundry 可以自给；挖矿或旧库存不必再交给 Create。
  foundry('saw_wire', wire, 12, copper, copper)
  foundry('mix_coils', coil, 1, wire, iron)
  foundry('electric_frame', frame, 2, steel, iron)
  foundry('electric_motor', motor, 1, coil, steel)
  make('oritech_motor_adapter', 1, ['CMC'], {C:copper,M:motor}, o('motor'))

  // 以合金和电机开启电装，不强制先去下界/末地或依赖世界生成。
  make('assembler', 1, ['CEC','MAM','FBF'],
    {C:copper,E:o('electrum_ingot'),M:motor,A:steel,F:frame,B:mc('blast_furnace')})

  assemble('mix_board', 'circuit_board', 2, 72, mc('paper'), mc('paper'), mc('clay_ball'), mc('clay_ball'))
  assemble('coat_board', 'coated_board', 2, 72, s('circuit_board'), s('circuit_board'), wire, wire)
  assemble('etch_circuit', 'circuit', 2, 80, s('coated_board'), redstone, wire, mc('glass'))
  assemble('vacuum_tube', 'vacuum_tube', 2, 72, mc('glass'), mc('glass'), wire, copper)
  assemble('micro_crystal', 'micro_crystal', 2, 96, s('vacuum_tube'), mc('glass'), redstone, wire)
  assemble('processor', 'processor', 1, 144, circuit, circuit, s('micro_crystal'), s('vacuum_tube'))

  // 沿用旧物品及可用的工作台/装配台预设 ID。
  make('wrench', 1, ['I I',' C ',' I '], {I:iron, C:copper})
  // Stock components stay useful as inputs. These batches belong to the powered station.
  assemble('steel_gear', 'steel_gear', 4, 80, steel, 'create:iron_sheet', 'create:shaft', 'create:andesite_alloy')
  assemble('reinforced_frame', 'reinforced_frame', 2, 100, frame, steel, steel, s('steel_gear'))
  assemble('servo_motor', 'servo_motor', 2, 120, motor, s('steel_gear'), circuit, steel)
  assemble('relay_board', 'relay_board', 2, 100, s('vacuum_tube'), circuit, coil, redstone)
  assemble('focus_lens', 'focus_lens', 4, 128, s('silicon_wafer'), s('micro_crystal'), mc('glass'), mc('glass'))
  assemble('sealed_frame', 'sealed_frame', 2, 144, s('reinforced_frame'), s('alloy_steel'), s('plastic_sheet'), s('plastic_sheet'))
  assemble('vector_motor', 'vector_motor', 2, 160, s('servo_motor'), s('alloy_steel'), s('turbine'), s('relay_board'))

  assemble('maglev_motor', 'maglev_motor', 2, 200, s('vector_motor'), s('titanium_frame'), s('logic_die'), s('particle_container'))

  make('visor', 1, ['CCC','GRG'], {C:copper, G:mc('glass'), R:redstone})
  make('extractor', 1, [' G ','CRC',' I '], {G:mc('glass'), C:copper, R:redstone, I:iron})
  make('visor_mk2', 1, ['SCS','GVG'], {S:steel, C:circuit, G:mc('amethyst_shard'), V:s('visor')})
  make('extractor_mk2', 1, [' D ','CEC',' M '], {D:mc('diamond'), C:coil, E:s('extractor'), M:motor})
  make('power_cell', 1, [' W ','RGR',' W '], {W:wire, R:redstone, G:mc('glass')})
  make('charging_dock', 1, [' W ','CFC','IRI'],
    {W:coil, C:copper, F:mc('furnace'), I:iron, R:redstone})
  make('crusher', 1, ['I I', 'SFS', ' M '], {I:s('steel_gear'), S:steel, F:s('reinforced_frame'), M:motor})
  make('miner_mk2', 1, [' C ', 'MDM', 'IFI'], {C:s('relay_board'), M:s('servo_motor'), D:s('miner'), I:steel, F:s('reinforced_frame')})
  make('electric_miner', 1, ['ICI', ' F ', ' I '], {C:copper,I:iron,F:frame}, s('miner'))
  make('electric_smelter', 1, [' C ', 'IFI', ' C '], {C:copper,I:iron,F:mc('blast_furnace')}, s('smelter'))
  make('belt_roll', 48, ['NNN','CWC','PPP'], {N:mc('iron_nugget'), C:copper, W:wire, P:'#minecraft:planks'}, s('belt'))
  make('splitter_batch', 4, [' B ','BCB',' B '], {B:s('belt'), C:circuit}, s('splitter'))
  // MV 级电磁涡轮：用磁线圈与 MV 电动机，不再用 LV 线圈/电机。
  make('turbine', 1, [' I ','CMC',' I '], {I:steel,C:s('magnetic_coil'),M:s('motor_mv')})
  // 粒子容器是化工晶体/反物质/戴森线的关键中间件：必须用 HV 机壳与处理电路板，不再用早期机架+铜。
  make('particle_container', 1, [' T ','TFH',' C '], {T:s('turbine'), F:s('hull_hv'), H:s('circuit_hv'), C:s('cable_hv')})

  // 旧翘曲器物品仍注册，保留存档；当前不提供工作台或机器配方。
  event.remove({ id: s('space_warper') })
})
