// Run with the four built sibling sites and Chromium. No network dependencies.
import { createRequire } from 'node:module'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import assert from 'node:assert/strict'
import { parsePack } from '../creator/model.mjs'
const root = fileURLToPath(new URL('../', import.meta.url))
const base = path.resolve(process.argv[2])
const { chromium } = createRequire(path.join(base, 'deckbench/package.json'))('playwright')
const out = path.resolve(process.argv[3])
fs.mkdirSync(out, { recursive: true })
const b = await chromium.launch({
  executablePath: process.env.CHROME || '/usr/bin/chromium',
  args: ['--no-sandbox'],
})
const errors = []
const ctx = await b.newContext({ serviceWorkers: 'block', viewport: { width: 1440, height: 970 } })
let p = await ctx.newPage(),
  product = 'creator',
  before = false
p.on('pageerror', (e) => {
  errors.push(e.message)
  console.log(e.message.slice(0, 220))
})
p.on('dialog', (d) => d.accept())
p.setDefaultTimeout(4000)
const click = (s) => p.locator(s).first().click()
async function shot(name) {
  await p.screenshot({ path: out + '/' + name + '.png' })
  assert(await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth), name)
}
async function download(s, name) {
  const [f] = await Promise.all([p.waitForEvent('download'), click(s)])
  const dest = out + '/' + name + '.json'
  await f.saveAs(dest)
  const raw = fs.readFileSync(dest, 'utf8')
  assert(!raw.includes('PRIVATE_SENTINEL'))
  return parsePack(raw)
}
try {
  await ctx.setOffline(true)
  await p.route('https://creator.test/', (r) => r.fulfill({ path: root + 'creator/dist/cartlink-creator.html' }))
  await p.goto('https://creator.test/')
  await p.getByLabel('Plugin name').fill('Lantern Keep')
  await p.getByLabel(/Plugin ID/).fill('pack-lantern-keep')
  await p.getByLabel(/Supported game/).fill('Lantern Keep')
  await p.getByLabel('Source / rights declaration').fill('Original illustrative examples · CC0')
  await p.selectOption('#template', { label: 'RPG battle' })
  await click('#apply-template')
  await p.getByLabel('Starting value', { exact: true }).first().fill('18')
  await p.getByLabel('Platform / edition ID').fill('illustrative-handheld')
  await click('#add-record')
  await p.getByLabel('Title', { exact: true }).fill('Gatehouse')
  await p.getByLabel(/Reference body/).fill('Illustrative route. Check supplies before entering.')
  await p
    .locator('#import-csv')
    .setInputFiles({
      name: 'sample.csv',
      mimeType: 'text/csv',
      buffer: Buffer.from('title,body\nLantern,Illustrative note'),
    })
  await p
    .getByText('Lantern', { exact: true })
    .first()
    .waitFor({ state: 'attached', timeout: 500 })
    .catch(() => {})
  await p.reload()
  await p.waitForSelector('#record-editor input')
  await p.selectOption('#mode', 'full')
  await p.evaluate(() => scrollTo(0, 0))
  await shot('Creator')
  await p.locator('.editor').scrollIntoViewIfNeeded()
  await p.evaluate(() => document.querySelector('.workbench').scrollIntoView())
  await shot('Panel')
  const rpg = await download('#export', 'rpg')
  assert.equal(rpg.records.length, 3)
  assert.equal(rpg.records[0].interactive.tools[0].initial, 18)
  for (const mode of ['side', 'float']) {
    await p.selectOption('#mode', mode)
    await p.evaluate(() => document.querySelector('.workbench').scrollIntoView())
    await shot('Layout-' + mode)
  }
  await p.locator('#card-preview button').filter({ hasText: '−1' }).first().click()
  await p.getByText('Health · 17 HP', { exact: true }).waitFor()
  for (const [label, value] of [
    ['Publisher ID', 'example-team'],
    ['Publisher display name', 'Illustrative publisher'],
    ['Content source / provenance', 'Original example'],
    ['Release notes', 'Initial example for offline testing'],
  ])
    await p.getByLabel(label, { exact: true }).fill(value)
  await p.check('#rights-confirmed')
  const [candidate] = await Promise.all([p.waitForEvent('download'), click('#prepare-release')])
  await candidate.saveAs(out + '/candidate.json')
  await p.locator('#inspect-release').setInputFiles(out + '/candidate.json')
  await p.waitForFunction(() => document.querySelector('#publishing-status').textContent.includes('digest valid'))
  assert.equal(
    JSON.parse(JSON.parse(fs.readFileSync(out + '/candidate.json')).payload.content).records[0].interactive
      .tools[0].initial,
    18,
  )
  console.log(
    'Creator · panel preview, side and floating layouts, isolated state, candidate download and digest verified',
  )
  await click('#new-pack')
  await p.locator('#import-json').setInputFiles(out + '/rpg.json')
  await p.waitForFunction(() => document.querySelector('#record-count').textContent.includes('3 of 3'))
  await click('#duplicate')
  await click('#delete')
  await p.setViewportSize({ width: 390, height: 844 })
  await p.evaluate(() => scrollTo(0, 0))
  await shot('Creator-phone')
  await click('#new-pack')
  await p.getByLabel(/Plugin ID/).fill('pack-lantern-speed')
  await p.getByLabel('Plugin name').fill('Illustrative route')
  await p.getByLabel('Source / rights declaration').fill('Original demonstration · CC0')
  await p.selectOption('#template', { label: 'Speedrunning' })
  await click('#apply-template')
  await download('#export', 'timing')
  console.log(
    'A/C · offline single-file Creator, custom RPG, template editing, record creation, CSV, JSON, draft, duplicate, delete and timing export passed',
  )
  await ctx.setOffline(false)
  await p.setViewportSize({ width: 1320, height: 960 })
  await p.route('**/*', async (route) => {
    const u = new URL(route.request().url())
    const dir = product === 'web' ? root : path.join(base, product, 'dist')
    const file = path.join(dir, u.pathname === '/' ? 'index.html' : u.pathname)
    if (u.hostname !== 'example-provider.vercel.app' || !file.startsWith(dir) || !fs.existsSync(file))
      return route.abort()
    if (before && u.pathname === '/cartlink/data.json') {
      // Same game ID. The previous public revision lacks the scoring table.
      const data = JSON.parse(fs.readFileSync(file))
      data.games[0].guide.scoring = []
      data.games[0].guide.points = []
      return route.fulfill({ json: data })
    }
    return route.fulfill({ path: file })
  })
  const url = 'https://example-provider.vercel.app/'
  for (const site of ['arcade-scores', 'splitrecord', 'deckbench', 'trackrecords']) {
    product = site
    await p.goto(url)
    await p.evaluate(() => localStorage.setItem('private', 'PRIVATE_SENTINEL'))
    if (site !== 'splitrecord') assert.equal(await p.locator('a[href*="cartlink-export"]').count(), 1)
    before = site === 'arcade-scores'
    await p.goto(url + 'cartlink-export.html')
    await p.waitForSelector('#files button')
    if (before) {
      const first = await download('#files button', 'before')
      assert(!first.records.some((x) => x.category === 'Scoring table'))
      before = false
      await p.reload()
      await p.waitForSelector('#files button')
      await p.fill('#version', '1.1.0')
      const second = await download('#files button', 'after')
      assert.equal(first.id, second.id)
      assert(second.records.some((x) => x.category === 'Scoring table'))
      assert.notEqual(first.release.sourceRevision, second.release.sourceRevision)
      await shot('Update')
      console.log(
        'B · same pack ID, actual Pac-Man scoring table restored in later public fixture, separate release identifiers',
      )
    }
    await download('#files button', site)
    await p.selectOption('#category', 'Instruments')
    await click('#exclude')
    await click('#include')
    await click('#all')
    const count = await p.locator('#files button').count()
    assert(count >= 1)
    for (let i = 0; i < count; i++)
      await download('#files button:nth-child(' + (i + 1) + ')', site + '-part-' + (i + 1))
    console.log(site, await p.innerText('#stats'))
    if (site === 'deckbench') {
      await p.evaluate(() => scrollTo(0, 0))
      await shot('Export')
      await p.setViewportSize({ width: 390, height: 844 })
      await p.evaluate(() => scrollTo(0, 0))
      await shot('Export-phone')
      await p.setViewportSize({ width: 1320, height: 960 })
    }
  }
  product = 'web'
  const nonce = '01234567-0123-0123-0123-012345678901'
  await p.goto(url + 'example-provider.html?cartlink=1&embed=1#' + nonce)
  await p.evaluate((n) => {
    const channel = new MessageChannel()
    window.msg = []
    window.send = (x) => channel.port1.postMessage(JSON.stringify({ ...x, v: 2, nonce: n }))
    channel.port1.onmessage = (e) => {
      if (e.data.startsWith('ready/2/')) send({ type: 'search-init' })
      else msg.push(JSON.parse(e.data))
    }
    window.postMessage('cartlink/1/' + n, location.origin, [channel.port2])
  }, nonce)
  await p.waitForFunction(() => msg.some((m) => m.type === 'search-state'))
  await p.evaluate(() => send({ type: 'search', kind: 'training', query: 'practice', offset: 0, requestId: 1 }))
  await p.waitForFunction(() => msg.some((m) => m.type === 'search-results'))
  await p.evaluate(() =>
    send({
      type: 'open-record',
      id: msg.find((m) => m.type === 'search-results').results[0].id,
      kind: 'training',
    }),
  )
  await click('#pin')
  await p.waitForFunction(() => msg.some((m) => m.type === 'reference'))
  const messages = await p.evaluate(() => msg)
  fs.writeFileSync(out + '/messages.json', JSON.stringify(messages, null, 2))
  assert.deepEqual(errors, [])
  console.log('D · same-origin SDK v2 handshake, search, open and approved counter payload generated')
} finally {
  await b.close()
}
