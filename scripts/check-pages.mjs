import assert from 'node:assert/strict'
import {mkdtempSync, readFileSync, rmSync, readdirSync} from 'node:fs'
import {tmpdir} from 'node:os'
import {chromium} from 'playwright'
import {AxeBuilder} from '@axe-core/playwright'
import {buildPages} from './build-pages.mjs'

const out = mkdtempSync(tmpdir() + '/trim-pages-')
const browser = await chromium.launch({executablePath:process.env.CHROME_PATH || undefined})
try {
  const project = {GITHUB_REPOSITORY:'Example/Trim'}
  for (const invalid of ['http://app.test','https://app.test/path','https://u:p@app.test/','https://example.github.io'])
    assert.throws(() => buildPages({...project,TRIM_PUBLIC_BASE_URL:invalid},out))
  assert.throws(() => buildPages({...project,TRIM_PAGES_VERIFICATION:'"<bad>'},out))
  for (const live of [false,true]) {
    const env = live ? {...project, PAGES_BASE_URL:'https://project.test',
      TRIM_PUBLIC_BASE_URL:'https://go.test', TRIM_PAGES_VERIFICATION:'check_123'} : project
    const base = buildPages(env,out)
    assert.equal(base,live ? 'https://project.test/' : 'https://example.github.io/Trim/')
    assert.ok(readFileSync(out + '/sitemap.xml','utf8').includes('<loc>'+base+'</loc>'))
    const context = await browser.newContext()
    const page = await context.newPage()
    const errors = []
    page.on('pageerror', e => errors.push(e.message))
    await page.route('**/*',route => {
      const url = route.request().url()
      const file = url.slice(base.length) || 'index.html'
      if (!url.startsWith(base) || !readdirSync(out).includes(file)) {
        errors.push(url)
        return route.abort()
      }
      return route.fulfill({path:out+'/'+file})
    })
    await page.goto(base)
    assert.equal(await page.locator('link[rel=canonical]').getAttribute('href'),base)
    const schema = JSON.parse(await page.locator('[type="application/ld+json"]').textContent())
    assert.equal(schema.codeRepository,'https://github.com/Example/Trim')
    assert.equal(schema.targetProduct?.url,live ? 'https://go.test/' : undefined)
    assert.equal(await page.locator('a[href="https://go.test/"]').count(),Number(live))
    assert.equal(await page.locator('meta[name=google-site-verification]').count(),Number(live))
    assert.equal(await page.locator('.actions a').count(),2)
    for (const width of [320,360,390,740,741,768,900,1024,1280,1440,1920]) {
      await page.setViewportSize({width,height:844})
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'Overflow at '+width)
    }
    for (const label of ['Mobile','Dashboard','Desktop']) {
      const button = page.getByRole('button',{name:label})
      await button.press('Enter')
      assert.equal(await button.getAttribute('aria-pressed'),'true')
      const photo = page.locator('figure img')
      assert.equal(await photo.getAttribute('src'),label.toLowerCase()+'.png')
      await photo.scrollIntoViewIfNeeded()
      await photo.evaluate(img=>img.decode())
    }
    const results = await new AxeBuilder({page}).withTags(['wcag2a','wcag2aa','wcag21a','wcag21aa','wcag22aa']).analyze()
    assert.deepEqual(results.violations.map(v=>[v.id,v.nodes.map(n=>n.target)]),[])
    assert.deepEqual(errors,[])
    await context.close()
    console.log('Passed showcase checks at',base)
  }
} finally {
  await browser.close()
  rmSync(out,{recursive:true,force:true})
}
