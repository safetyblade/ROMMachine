const http = require('node:http'),
  path = require('node:path'),
  fs = require('node:fs')
const { chromium } = require(process.cwd() + '/deckbench/node_modules/playwright')
;(async () => {
  const b = await chromium.launch({ executablePath: '/usr/bin/chromium', args: ['--no-sandbox'] })
  for (const product of ['splitrecord', 'arcade-scores', 'deckbench', 'trackrecords']) {
    const dir = path.resolve(product, 'dist')
    const server = http.createServer((req, res) => {
      const pathname = new URL(req.url, 'http://localhost').pathname
      const file = path.resolve(dir, '.' + (pathname === '/' ? '/index.html' : pathname))
      if (!file.startsWith(dir + '/') || !fs.existsSync(file) || !fs.statSync(file).isFile()) {
        res.writeHead(404)
        return res.end()
      }
      res.setHeader(
        'Content-Type',
        {
          '.html': 'text/html',
          '.js': 'application/javascript',
          '.css': 'text/css',
          '.json': 'application/json',
          '.svg': 'image/svg+xml',
          '.webmanifest': 'application/manifest+json',
        }[path.extname(file)] || 'application/octet-stream',
      )
      fs.createReadStream(file).pipe(res)
    })
    await new Promise((r) => server.listen(0, '127.0.0.1', r))
    const ctx = await b.newContext(),
      p = await ctx.newPage()
    p.setDefaultTimeout(8000)
    const base = 'http://127.0.0.1:' + server.address().port
    try {
      await p.goto(base)
      await p.waitForFunction(async () => !!(await navigator.serviceWorker.getRegistration())?.active)
      await p.reload()
      await p.waitForFunction(() => !!navigator.serviceWorker.controller)
      await ctx.setOffline(true)
      await p.goto(base + '/cartlink-export.html')
      await p.waitForSelector('#files button')
      console.log(product, 'offline production shell + public export', await p.innerText('#stats'))
    } catch (e) {
      process.exitCode = 1
      console.log(product, e.message.slice(0, 200))
    } finally {
      await ctx.close()
      server.close()
    }
  }
  await b.close()
})()
