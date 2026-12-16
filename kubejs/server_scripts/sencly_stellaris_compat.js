// 天书工程：外部 Stellaris 太空框架兼容与进度绑定脚本（不影响 sencly_industry.js）。
// 原则：保留 Stellaris 的真实火箭/宇航服/氧气/星球维度框架；禁用与自研电网重复的发电机、线缆与蓄电仓；
// 将火箭发射核心绑定到「星际航行」科技与自研「星际推进模块」，并打通邻星矿石 -> 异星钛冶金链路。
if (Platform.isLoaded('stellaris')) {
  ServerEvents.recipes(event => {
    const s = id => 'sencly:' + id
    const o = id => 'oritech:' + id
    const st = id => 'stellaris:' + id
    const ss = id => 'sencly_stellaris:' + id
    const oritechMachine = (id, machine, out, count, time, items) => {
      event.custom({
        type: o(machine),
        ingredients: items.map(item => ({ item: item })),
        results: [{ id: out, count: count }],
        time: time
      }).id(s(id))
    }

    // 1. 禁用与自研电力体系重复的 Stellaris 发电机、线缆与蓄电仓
    const disabledOutputs = [
      'coal_generator',
      'diesel_generator',
      'solar_panel',
      'radioactive_generator',
      'cable',
      'cable_t2',
      'cable_t3',
      't1_bank',
      't2_bank',
      't3_bank',
      't4_bank'
    ]
    disabledOutputs.forEach(name => {
      event.remove({ mod: 'stellaris', output: st(name) })
    })

    // 2. 将依赖 stellaris:cable 的太空实用设备改接为自研 sencly:power_cable（燃油精炼机、抽水泵、月球车）
    event.replaceInput({ mod: 'stellaris' }, st('cable'), s('power_cable'))

    // 3. 移除原版无科技门控的火箭核心配方，改由 sencly_stellaris 的 research_shaped 配方（需解锁 interstellar_flight）接管
    event.remove({ id: st('misc/rocket_station_block') })
    event.remove({ id: st('misc/rocket_launch_pad') })
    event.remove({ id: st('misc/rocket_engine') })

    // 4. 化工高分子航天服替代配方：用钛前化工反应塔产出的「工业塑料片」替代羊毛制作气密宇航服
    event.shaped(st('space_suit_helmet'), ['PTP', 'PGP', 'SGS'], {
      P: s('plastic_sheet'),
      T: 'minecraft:redstone_lamp',
      G: 'minecraft:tinted_glass',
      S: '#c:ingots/steel'
    }).id(s('stellaris_polymer_spacesuit_helmet'))

    event.shaped(st('space_suit_chestplate'), ['STS', 'PCP', 'PRP'], {
      P: s('plastic_sheet'),
      S: '#c:ingots/steel',
      T: st('oxygen_tank'),
      C: 'minecraft:copper_ingot',
      R: 'minecraft:redstone'
    }).id(s('stellaris_polymer_spacesuit_chestplate'))

    event.shaped(st('space_suit_leggings'), ['SSS', 'PCP', 'P P'], {
      P: s('plastic_sheet'),
      S: '#c:ingots/steel',
      C: 'minecraft:copper_ingot'
    }).id(s('stellaris_polymer_spacesuit_leggings'))

    event.shaped(st('space_suit_boots'), ['PCP', 'SCS', 'S S'], {
      P: s('plastic_sheet'),
      S: '#c:ingots/steel',
      C: 'minecraft:copper_ingot'
    }).id(s('stellaris_polymer_spacesuit_boots'))

    // 5. 只对储存配方按来源分开。零件、设备仍可使用通用材料标签。
    // 两边原来都认同一组钢锭、粗铀和对应储存块，压块和拆块时会出现两个结果。
    // c:ingots/steel 还包含生物钢，不能让普通钢块抢走它的专用配方。
    if (Platform.isLoaded('oritech')) {
      var storagePair = (item, block, packId, unpackId) => {
        event.remove({ id: packId })
        event.remove({ id: unpackId })
        event.shaped(block, ['XXX', 'XXX', 'XXX'], { X: item }).id(packId)
        event.shapeless(Item.of(item, 9), [block]).id(unpackId)
      }
      storagePair(o('steel_ingot'), o('steel_block'), o('steel_blockblock'), o('steel_blockblockinv'))
      storagePair(st('steel_ingot'), st('steel_block'), st('misc/steel_block'), st('misc/steel_ingot'))
      storagePair(o('raw_uranium'), o('raw_uranium_block'), o('raw_uranium_blockblock'), o('raw_uranium_blockblockinv'))
      storagePair(st('raw_uranium'), st('raw_uranium_block'), st('misc/raw_uranium_block'), st('misc/raw_uranium_ingot'))

      // 单个钢锭在工作台拆为九粒；1:1 转换单独放在切石机，避免与拆粒争用同一格。
      event.stonecutting(o('steel_ingot'), st('steel_ingot')).id(s('stellaris_to_oritech_steel'))
    }

    // 6. 邻星矿石 -> 异星钛冶金链路（与 sencly_stellaris 的月球/火星伴生掉落与化工塔酸浸互补）
    if (Platform.isLoaded('oritech') && Platform.isLoaded('sencly_stellaris')) {
      oritechMachine('stellaris_pulverize_desh_titanium', 'pulverizer',
        ss('titanium_dust'), 1, 120, [st('raw_desh_ingot')])
      oritechMachine('stellaris_pulverize_tharsite_titanium', 'pulverizer',
        ss('titanium_dust'), 2, 120, [st('raw_tharsite')])
    }
  })
}
