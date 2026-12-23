// Opt-in offline adapters. Only pass public reference objects to these functions.
import { partition } from './content.mjs'

function edition(id, title, gameId, source) {
  const records = []
  function add(key, category, name, body, card) {
    const attributes = [{ k: 'Source', v: source }]
    const row = { id: key, category, title: name, body, gameId, editionId: id, attributes }
    if (card) row.interactive = { id: key, ...card }
    records.push({ id: key, title: name, category, rows: [row] })
  }
  return { id, title, records, add }
}
const command = (tokens) => tokens.map((t) => t.code).join(' ')
export function fighting({ edition: e, fighter: f, moves, combos }, version, revision) {
  if (!e.id || !f.id || e.id !== f.editionId || moves.length + combos.length > 4990)
    throw Error('Check edition and selection size')
  const out = edition(e.id + '-' + f.id, e.title, e.gameId, 'github.com/safetyblade/Fightdex · ' + revision)
  const match = (m) => m.editionId === e.id && m.fighterId === f.id
  out.add(f.id, 'Character', f.name, e.revision + ' · ' + f.summary)
  const ids = new Set(moves.map((m) => m.id))
  for (const m of moves) {
    if (!match(m)) throw Error('Invalid move link')
    out.add(m.id, 'Moves', m.name, command(m.inputTokens) + ' · ' + m.summary)
  }
  for (const c of combos) {
    if (!match(c) || !c.steps.every((s) => ids.has(s.moveId))) throw Error('Invalid combo link')
    out.add(c.id, 'Combos', c.title, f.name + ' · ' + c.difficulty, {
      kind: 'combo',
      steps: c.steps.map((s) => ({ input: command(s.inputTokens), note: s.label })),
    })
  }
  return partition('fightdex', [out], version, revision)
}

// Current type chart only. Intentionally no inference about historical generations.
export function species(p, types, version, revision) {
  if (
    !Number.isSafeInteger(p.id) ||
    p.id < 1 ||
    types.length < 1 ||
    types.length > 2 ||
    new Set(types.map((t) => t.name)).size !== types.length
  )
    throw Error('Invalid public selection')
  const id = 'pokemon-' + p.id
  const out = edition(
    id,
    'Pokémon · current reference',
    'pokemon',
    'https://pokeapi.co/api/v2/pokemon/' + p.id + '/',
  )
  out.add(
    id,
    'Species',
    p.name,
    p.types.map((t) => t.type.name).join(' / ') + ' · Current data. Check historical rules separately.',
    { kind: 'comparison', unit: 'base', values: p.stats.map((s) => ({ label: s.stat.name, value: s.base_stat })) },
  )
  for (const t of types) {
    if (!p.types.some((x) => x.type.name === t.name)) throw Error('Type mismatch')
    const chart = t.damage_relations
    for (const dir of ['from', 'to']) {
      const body = ['double', 'half', 'no']
        .map(
          (k) => k + ' damage ' + dir + ' ' + (chart[k + '_damage_' + dir].map((x) => x.name).join(', ') || '—'),
        )
        .join(' · ')
      out.add(
        id + '-' + t.name + '-' + dir,
        'Type chart',
        t.name + ' · ' + dir,
        body + ' · https://pokeapi.co/api/v2/type/' + t.name + '/',
      )
    }
  }
  out.add(id + '-review', 'Checklist', p.name + ' review', 'Personal study prompts only.', {
    kind: 'checklist',
    entries: types.map((t) => ({ id: t.name, label: 'Review ' + t.name + ' matchups' })),
  })
  return partition('pokecartdex', [out], version, revision)
}
