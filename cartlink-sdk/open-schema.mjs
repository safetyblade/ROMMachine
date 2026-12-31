// Rebuild the optional public additions without modifying legacy card shapes.
import { instrumentFields, instrumentNames } from './cartlink.mjs'
import { readFileSync, writeFileSync } from 'node:fs'
const edit = (name, fn) => {
  const path = new URL(name + '.schema.json', import.meta.url),
    s = JSON.parse(readFileSync(path))
  fn(s)
  writeFileSync(path, JSON.stringify(s, null, 2) + '\n')
}
const string = (maxLength) => ({ type: 'string', minLength: 1, maxLength })
const id = { ...string(64), pattern: '^[a-z0-9][a-z0-9-]{0,63}$' }
const integer = (minimum, maximum) => ({ type: 'integer', minimum, maximum })
const array = (items, minItems, maxItems) => ({ type: 'array', items, minItems, maxItems })
const object = (properties, required = Object.keys(properties)) => ({
  type: 'object',
  additionalProperties: false,
  properties,
  required,
})
const instruments = { ...array({ enum: instrumentNames }, 1, instrumentNames.length), uniqueItems: true }
const fields = {
  initial: integer(-1e6, 1e6),
  min: integer(-1e6, 999999),
  max: integer(-999999, 1e6),
  target: integer(-1e6, 1e6),
  step: integer(1, 1e6),
  down: integer(1, 1e6),
  unit: string(16),
  points: array(string(64), 1, 16),
  presets: array(integer(1, 86400), 1, 6),
  players: array(string(24), 2, 4),
  targetName: string(32),
  turns: integer(1, 9999),
  sides: integer(2, 1000),
  count: integer(1, 20),
  modifier: integer(-10000, 10000),
  operation: { enum: ['add', 'subtract', 'multiply', 'divide', 'percent'] },
}
const oneOf = instrumentNames.map((type) => {
  const config = instrumentFields[type],
    keys = Object.keys(config)
  if ('initial' in config) keys.push('unit', 'down', 'target')
  return object(
    {
      id,
      type: { const: type },
      label: string(40),
      ...(type === 'notes' ? { starter: string(240) } : {}),
      revision: integer(1, 9999),
      scope: { const: 'cartridge' },
      reset: { enum: ['initial', 'confirm'] },
      collapsed: { type: 'boolean' },
      shortLabel: string(18),
      icon: { enum: ['time', 'health', 'score', 'goal'] },
      group: { enum: ['A', 'B', 'C'] },
      compact: { enum: ['read', 'actions'] },
      presentation: { enum: ['micro', 'mini', 'expanded'] },
      ...Object.fromEntries(keys.map((k) => [k, fields[k]])),
    },
    ['id', 'label', 'type', ...Object.keys(config).filter((k) => !['unit', 'down', 'target'].includes(k))],
  )
})
edit('interactive-card', (s) => {
  s.oneOf = s.oneOf.filter((x) => x.properties.kind.const !== 'panel')
  s.oneOf.push(object({ id, kind: { const: 'panel' }, tools: array({ oneOf }, 1, 8) }))
})
edit('web-provider', (s) => (s.properties.instruments = instruments))
edit('data-pack', (s) => {
  Object.assign(s.properties, {
    instruments,
    description: string(240),
    release: object({
      provider: id,
      sourceRevision: string(80),
      minimumContract: { const: 'CL-OPEN-01' },
      exportedAt: { ...string(40), format: 'date-time' },
    }),
  })
  Object.assign(s.properties.records.items.properties, { gameId: string(100), editionId: string(100) })
})
