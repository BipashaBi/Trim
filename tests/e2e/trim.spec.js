const {test,expect}=require('@playwright/test')
const {AxeBuilder}=require('@axe-core/playwright')
const {randomUUID}=require('node:crypto')
const origin=process.env.BASE_URL||'http://localhost:3000'
const sizes=[320,360,375,390,414,768,1024,1280,1440,1920]
async function layouts(page,browserName){
 for(const width of sizes){
  await page.setViewportSize({width,height:844})
  expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),page.url()+' '+width).toBe(true)
 }
 await page.setViewportSize({width:1280,height:900})
 if(browserName==='chromium'){
  const {violations}=await new AxeBuilder({page}).withTags(['wcag2a','wcag2aa','wcag21a','wcag21aa','wcag22aa']).analyze()
  expect.soft(violations.map(v=>[v.id,v.nodes.map(n=>n.target)]),page.url()).toEqual([])
 }
}
async function login(page,email,password){
 await page.goto('/login')
 await page.fill('[name=email]',email)
 await page.fill('[name=password]',password)
 await page.click('main form button')
 await expect(page).toHaveURL(/dashboard$/)
}
test('guest, keyboard and QR download',async({page,browserName})=>{
 const errors=[]
 page.on('pageerror',e=>errors.push(e.message))
 await page.goto('/')
 await layouts(page,browserName)
 if(browserName==='chromium' && process.env.SCREENSHOTS){
  for(const [name,width,height] of [['desktop',1440,1024],['mobile',390,844]]){
   await page.setViewportSize({width,height})
   await page.screenshot({path:'docs/'+name+'.png'})
  }
 }
 await page.setViewportSize({width:320,height:700})
 await page.keyboard.press('Tab')
 await expect(page.locator('.skip')).toBeFocused()
 await page.keyboard.press('Tab')
 await page.keyboard.press('Tab')
 await page.keyboard.press('Enter')
 await expect(page.locator('nav')).toBeVisible()
 await page.keyboard.press('Escape')
 await expect(page.locator('.toggle')).toBeFocused()
 await page.fill('#url','https://example.org/trim?a=1&b=2')
 await page.keyboard.press('Enter')
 await expect(page.locator('#result')).toBeVisible()
 const short=await page.locator('.short').innerText()
 const redirect=await page.request.get(short,{maxRedirects:0})
 expect(redirect.status()).toBe(302)
 expect(redirect.headers().location).toBe('https://example.org/trim?a=1&b=2')
 expect(redirect.headers()['cache-control']).toContain('no-store')
 if(browserName==='chromium'){
  await page.context().grantPermissions(['clipboard-read','clipboard-write'])
  await page.getByText('Copy',{exact:true}).click()
  await expect(page.locator('.copy')).toHaveText('Copied!')
  expect(await page.evaluate(()=>navigator.clipboard.readText())).toBe(short)
 }
 const [qr]=await Promise.all([page.waitForEvent('download'),page.getByText('Download QR code').click()])
 expect(qr.suggestedFilename()).toMatch(/\.png$/)
 expect(await qr.failure()).toBeNull()
 expect(errors).toEqual([])
})
test('form works without scripting',async({browser})=>{
 const context=await browser.newContext({javaScriptEnabled:false,baseURL:origin})
 const page=await context.newPage()
 await page.goto('/')
 await page.fill('#url','https://example.com/no-js')
 await page.click('#shorten button')
 await expect(page.locator('.short')).toBeVisible()
 await context.close()
})
test('owner lifecycle and private access',async({page,request,browserName})=>{
 const key=randomUUID().slice(0,12),email=key+'@example.test',password=randomUUID()
 await page.goto('/register')
 await layouts(page,browserName)
 await page.fill('[name=name]','Trim test')
 await page.fill('[name=email]',email)
 await page.fill('[name=password]',password)
 await page.click('main form button')
 await expect(page).toHaveURL(/login/)
 await layouts(page,browserName)
 await login(page,email,password)
 await expect((await page.request.get('/api/v1/admin/users')).status()).toBe(403)
 await page.goto('/create')
 await layouts(page,browserName)
 await page.fill('[name=originalUrl]','https://example.com/'+key+'a'.repeat(300))
 await page.fill('[name=alias]',key)
 await page.check('[name=privacy]')
 await page.click('main form button')
 const short=origin+'/s/'+key
 await expect(page.locator('.short')).toHaveText(short)
 expect((await request.get(short,{maxRedirects:0})).status()).toBe(404)
 expect((await page.request.get(short,{maxRedirects:0})).status()).toBe(302)
 await expect.poll(async()=> (await (await page.request.get('/api/v1/dashboard/statistics')).json()).clicks,{timeout:20000}).toBe(1)
 for(const path of ['/dashboard','/analytics','/settings','/links']){
  await page.goto(path)
  await layouts(page,browserName)
  if(path==='/dashboard' && browserName==='chromium' && process.env.SCREENSHOTS)await page.screenshot({path:'docs/dashboard.png'})
 }
 await page.click('a:text-is("Edit")')
 await page.fill('[name=originalUrl]','https://example.org/edited')
 await page.uncheck('[name=privacy]')
 await page.click('main form button')
 await expect(page).toHaveURL(/links$/)
 expect((await request.get(short,{maxRedirects:0})).headers().location).toBe('https://example.org/edited')
 expect(await (await page.request.get('/export')).text()).toContain('edited')
 page.once('dialog',dialog=>dialog.accept())
 await page.click('button:text-is("Delete")')
 await expect(page.locator('.item')).toHaveCount(0)
 expect((await request.get(short,{maxRedirects:0})).status()).toBe(404)
 await page.getByText('Sign Out').click()
 expect((await page.request.get('/api/v1/urls')).status()).toBe(401)
})
test('administrator routes',async({page,browserName})=>{
 test.skip(!process.env.TRIM_ADMIN_PASSWORD,'Provide local admin credentials')
 await login(page,process.env.TRIM_ADMIN_EMAIL,process.env.TRIM_ADMIN_PASSWORD)
 for(const path of ['/admin','/admin/users','/admin/logs']){
  expect((await page.goto(path)).status()).toBe(200)
  await layouts(page,browserName)
 }
 expect((await page.request.get('/v3/api-docs/trim')).status()).toBe(200)
})

test('fresh homepage, public search metadata and private routes',async({request})=>{
 const home=await request.get('/')
 expect(home.status()).toBe(200)
 expect(home.headers()['x-robots-tag']).toBeUndefined()
 expect(home.headers()['set-cookie']).toContain('HttpOnly')
 const html=await home.text()
 expect(html).toContain('</html>')
 expect(html).toContain('name="csrf"')
 expect(html).toContain('rel="canonical" href="'+origin+'/"')
 const data=JSON.parse(html.match(/<script type="application\/ld\+json">([\s\S]*?)<\/script>/)[1])
 expect(data['@graph'].map(item=>item.url)).toEqual([origin+'/',origin+'/'])
 const share=await request.get(data['@graph'][1].image)
 expect(share.headers()['content-type']).toContain('image/png')
 expect(share.headers()['x-robots-tag']).toBeUndefined()
 expect(await (await request.get('/robots.txt')).text()).toContain(origin+'/sitemap.xml')
 expect(await (await request.get('/sitemap.xml')).text()).toContain('<loc>'+origin+'/</loc>')
 const login=await request.get('/login')
 expect(login.headers()['x-robots-tag']).toContain('noindex')
 expect(await login.text()).not.toContain('application/ld+json')
})
