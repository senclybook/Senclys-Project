// Only starter products can use the unowned external foundry.
// Key, output, batch size, duration, left input, right input.
ServerEvents.recipes(event => {
  const jobs = [
    ["sencly:foundry_coal_steel", "oritech:steel_ingot", 1, 80, "minecraft:iron_ingot", "minecraft:coal"],
    ["sencly:foundry_charcoal_steel", "oritech:steel_ingot", 1, 80, "minecraft:iron_ingot", "minecraft:charcoal"],
    ["sencly:foundry_graphite_steel", "oritech:steel_ingot", 1, 36, "minecraft:iron_ingot", "sencly:graphite"],
    ["sencly:foundry_andesite_alloy", "create:andesite_alloy", 4, 72, "minecraft:iron_ingot", "minecraft:andesite"],
    ["sencly:foundry_steel_coils", "sencly:coil", 2, 64, "sencly:copper_wire", "oritech:steel_ingot"],
    ["sencly:foundry_steel_frame", "sencly:machine_frame", 4, 80, "oritech:steel_ingot", "minecraft:copper_ingot"],
    ["sencly:saw_wire", "sencly:copper_wire", 12, 80, "minecraft:copper_ingot", "minecraft:copper_ingot"],
    ["sencly:mix_coils", "sencly:coil", 1, 80, "sencly:copper_wire", "minecraft:iron_ingot"],
    ["sencly:electric_frame", "sencly:machine_frame", 2, 80, "oritech:steel_ingot", "minecraft:iron_ingot"],
    ["sencly:electric_motor", "sencly:motor", 1, 80, "sencly:coil", "oritech:steel_ingot"]
  ]
  jobs.forEach(job => {
    event.custom({
      type: 'oritech:foundry',
      ingredients: [{item: job[4]}, {item: job[5]}],
      results: [{id: job[1], count: job[2]}],
      time: job[3]
    }).id(job[0])
  })
})
