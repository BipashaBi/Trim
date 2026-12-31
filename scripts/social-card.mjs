// Render Trim's original SVG and typography locally. No external assets or live accounts.
import { chromium } from 'playwright'
import { readFileSync } from 'node:fs'
const svg = file => 'data:image/svg+xml;base64,' + readFileSync('docs/'+file).toString('base64')
const browser = await chromium.launch({executablePath: process.env.CHROME_PATH || undefined})
try {
  const page = await browser.newPage({viewport:{width:1200,height:630}})
  await page.setContent(`<!doctype html><meta charset="utf-8">
    <style>body{margin:0;display:flex;align-items:center;height:630px;color:#102a23;font:26px Arial,sans-serif;background:white}
    main{padding-left:76px;flex:none}header{font-weight:bold;font-size:44px;letter-spacing:-2px;display:flex;gap:12px;align-items:center;color:#064e3b}
    h1{font-size:85px;letter-spacing:-5px;line-height:1.04;margin:50px 0 30px}
    span{color:#065f46}p{color:#425c54}body>img{position:absolute;right:0;top:91px}</style>
    <main><header><img src="${svg('mark.svg')}" width="51" height="51">Trim</header>
    <h1>Short links.<br><span>Better insights.</span></h1>
    <p>URL shortener · QR codes · Link analytics</p></main>
    <img src="${svg('network.svg')}" width="610" alt="">`)
  await page.evaluate(()=>Promise.all([...document.images].map(image=>image.decode())))
  await page.screenshot({path:'src/main/resources/static/trim-share.png'})
} finally { await browser.close() }
