import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import { validateTool, instrumentNames, newInstrument, validateInteractive } from './cartlink.mjs'
import {
  parsePack,
  serializePack,
  newPack,
  templates,
  templateRecord,
  releasePack,
  validatePack,
} from './creator/model.mjs'
import { partition, publicCatalogue } from './export/content.mjs'
import { species, fighting } from './export/compatible.mjs'
import { validateWebManifest } from './publishing/release.mjs'

test('editable templates and actual offline exports round trip', () => {
  assert.equal(Object.keys(templates).length, 13)
  for (const t of Object.keys(templates)) {
    const p = releasePack({ ...newPack(), records: [templateRecord(t)] })
    assert.deepEqual(parsePack(serializePack(p)), p)
  }
  for (const name of ['rpg', 'timing'])
    parsePack(fs.readFileSync(new URL('./examples/' + name + '.json', import.meta.url), 'utf8'))
})
test('no executable, unknown or out-of-range fields', () => {
  for (const t of instrumentNames) {
    const x = newInstrument(t)
    validateTool(x)
    for (const bad of [
      { script: '...' },
      { scope: 'global' },
      { revision: -1 },
      { id: '../foo' },
      { label: ' ' },
      { type: 'rom' },
    ])
      assert.throws(() => validateTool({ ...x, ...bad }))
  }
  for (const [t, a] of [
    ['score', { players: ['A'] }],
    ['split', { points: [] }],
    ['notes', { initial: 'ok' }],
    ['counter', { down: -1 }],
    ['countdown', { presets: [0] }],
  ])
    assert.throws(() => validateTool({ ...newInstrument(t), ...a }))
  const card = templateRecord('RPG battle').interactive
  assert.throws(() => validateInteractive({ ...card, tools: [...card.tools, card.tools[0]] }))
  assert.throws(() => validateInteractive({ ...card, tools: instrumentNames.map((t) => newInstrument(t)) }))
})
test('approval declarations must be narrow', () => {
  const p = releasePack({ ...newPack(), records: [templateRecord('General companion')] })
  for (const instruments of [null, [], ['notes'], ['counter', 'notes', 'dice']])
    assert.ok(validatePack({ ...p, instruments }).length)
  const m = JSON.parse(fs.readFileSync(new URL('./example-web-manifest.json', import.meta.url)))
  assert.equal(validateWebManifest(m).length, 0)
  for (const instruments of [['notes', 'notes'], ['disk'], []])
    assert.ok(validateWebManifest({ ...m, instruments }).length)
})
test('edition links, public isolation, lossless partitions and stable identities', () => {
  const g = {
    title: 'Fixture',
    edition: 'Arcade',
    category: 'Any',
    checkpoints: ['Start', 'End'],
    runs: ['PRIVATE'],
    profile: 'PRIVATE',
  }
  const games = Array.from({ length: 101 }, (_, i) => ({ ...g, id: 'id-' + i, title: g.title + i }))
  assert.throws(() => publicCatalogue('splitrecord', { games: [games[0], games[0]] }))
  const items = publicCatalogue('splitrecord', { games })
  const parts = partition('splitrecord', items, '1.0.0', 'r1')
  assert.equal(parts.length, 2)
  assert.deepEqual(
    parts.map((x) => x.pack.id),
    partition('splitrecord', items, '1.1.0', 'r2').map((x) => x.pack.id),
  )
  assert.equal(
    parts.flatMap((x) => parsePack(x.raw).records).length,
    items.flatMap((e) => e.records.flatMap((r) => r.rows)).length,
  )
  assert.ok(!JSON.stringify(parts).includes('PRIVATE'))
})
test('compatibility adapters check public links and omit team, deck and profile', () => {
  const p = {
    id: 1,
    name: 'Fixture',
    stats: [{ stat: { name: 'HP' }, base_stat: 10 }],
    types: [{ type: { name: 'water' } }],
    team: 'PRIVATE',
  }
  const t = {
    name: 'water',
    damage_relations: Object.fromEntries(
      ['from', 'to'].flatMap((d) => ['double', 'half', 'no'].map((k) => [k + '_damage_' + d, []])),
    ),
  }
  assert.ok(!species(p, [t], '1.0.0', 'test')[0].raw.includes('PRIVATE'))
  assert.throws(() => species(p, [{ ...t, name: 'fire' }], '1.0.0', 'test'))
  const data = {
    edition: { id: 'e', title: 'Fixture', revision: '1', gameId: 'g' },
    fighter: { id: 'f', editionId: 'e', name: 'Sample', summary: 'Test', deck: 'PRIVATE' },
    moves: [],
    combos: [],
  }
  assert.ok(!fighting(data, '1.0.0', 'test')[0].raw.includes('PRIVATE'))
  assert.throws(() => fighting({ ...data, moves: [{ editionId: 'wrong' }] }, '1.0.0', 'test'))
  assert.throws(() =>
    fighting(
      { ...data, combos: [{ editionId: 'e', fighterId: 'f', steps: [{ moveId: 'missing' }] }] },
      '1.0.0',
      'test',
    ),
  )
})
