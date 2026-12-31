// Run only against the local production-profile fixture from verify.yml.
import assert from 'node:assert/strict'

const get = (path, options) => fetch('http://127.0.0.1:3155' + path, {redirect:'manual',...options})
const home = await get('/')
assert.equal(home.status,200)
const cookie = home.headers.get('set-cookie')
assert.match(cookie,/; Secure/i)
assert.match(cookie,/; HttpOnly/i)
const html = await home.text()
assert.ok(html.includes('</html>'))
assert.ok(html.includes('name="google-site-verification" content="test-proof"'))
assert.ok(html.includes('rel="canonical" href="https://trim.example/"'))
assert.ok((await (await get('/sitemap.xml')).text()).includes('<loc>https://trim.example/</loc>'))
assert.ok(!(await (await get('/login')).text()).includes('google-site-verification'))
const token = html.match(/name="csrf" content="([^"]+)"/)[1]
const originalUrl = 'https://example.org/render-test'
const created = await get('/api/v1/urls',{
  method:'POST',
  headers:{cookie:cookie.split(';')[0],'X-CSRF-TOKEN':token,'Content-Type':'application/json'},
  body:JSON.stringify({originalUrl})
})
assert.equal(created.status,201)
const {shortCode,shortUrl} = await created.json()
assert.equal(shortUrl,'https://trim.example/s/'+shortCode)
const redirect = await get('/s/'+shortCode)
assert.equal(redirect.status,302)
assert.equal(redirect.headers.get('location'),originalUrl)
assert.match(redirect.headers.get('x-robots-tag'),/noindex/)
console.log('Passed production cookie, verification, sitemap, creation and redirect checks.')
