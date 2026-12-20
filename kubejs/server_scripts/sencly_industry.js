// Route modded assembly through the same server-side station and team checks.
// Pack-owned orders live in data/sencly/recipe. Keep external IDs and tags intact.
ServerEvents.recipes(event => {
  event.forEachRecipe({ type: 'oritech:assembler', mod: 'oritech' }, recipe => {
    const original = JSON.parse(recipe.json.toString())
    const inputs = original.ingredients
    if (inputs.length !== 4 || original.results.length !== 1) {
      throw new Error('Unsupported powered order ' + recipe.getId())
    }
    event.custom({
      type: 'sencly:assembly', pattern: ['AB','CD'],
      key: { A: inputs[0], B: inputs[1], C: inputs[2], D: inputs[3] },
      result: original.results[0], ticks: original.time
    }).id('sencly:station/' + recipe.getId().toString().split(':')[1])
  })
  event.remove({ type: 'oritech:assembler' })
  event.remove({ output: 'oritech:assembler_block' })
})
