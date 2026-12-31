import { copyFileSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { pathToFileURL } from 'node:url'

function siteURL(raw, app = false) {
  const url = new URL(raw)
  if (url.protocol !== 'https:' || url.username || url.password || /[?#]/.test(raw)
    || !/^\/[a-zA-Z0-9._/-]*$/.test(url.pathname) || (app && url.pathname !== '/'))
    throw Error(app ? 'TRIM_PUBLIC_BASE_URL must be an HTTPS origin' : 'Invalid Pages HTTPS URL')
  return url.href.replace(/\/*$/, '/')
}

export function buildPages(env, out) {
  const slug = env.GITHUB_REPOSITORY
  if (!/^[a-zA-Z0-9-]+\/[a-zA-Z0-9_.-]+$/.test(slug) || /\/\.{1,2}$/.test(slug))
    throw Error('Set GITHUB_REPOSITORY to owner/repository')
  const repo = 'https://github.com/' + slug
  const [owner, name] = slug.split('/')
  const host = owner.toLowerCase() + '.github.io'
  const base = siteURL(env.PAGES_BASE_URL || 'https://' + host + '/' + (name.toLowerCase() === host ? '' : name))
  const app = env.TRIM_PUBLIC_BASE_URL ? siteURL(env.TRIM_PUBLIC_BASE_URL, true) : ''
  if (app && new URL(app).origin === new URL(base).origin) throw Error('Use a separate app host for Spring Boot')
  const proof = env.TRIM_PAGES_VERIFICATION || ''
  if (!/^[\w-]*$/.test(proof)) throw Error('Set TRIM_PAGES_VERIFICATION to the content token only')
  const image = base + 'trim-share.png'
  const schema = {
    '@context':'https://schema.org', '@type':'SoftwareSourceCode',
    name:'Trim – Distributed URL Shortener', url:base, image, codeRepository:repo,
    programmingLanguage:'Java', runtimePlatform:'Java 21',
    ...(app && {targetProduct:{'@type':'WebApplication',name:'Trim',url:app}})
  }
  const metadata = [
    '<link rel="canonical" href="' + base + '">',
    '<meta property="og:url" content="' + base + '">',
    '<meta property="og:image" content="' + image + '">',
    '<meta property="og:image:alt" content="Trim URL shortener and link analytics">',
    '<meta name="twitter:image" content="' + image + '">',
    proof && '<meta name="google-site-verification" content="' + proof + '">',
    '<script type="application/ld+json">' + JSON.stringify(schema) + '</script>'
  ].filter(Boolean).join('\n  ')
  const link = (url, label, style) => '<a class="' + style + '" href="' + url + '">' + label +
    ' <svg aria-hidden="true"><use href="#out"/></svg></a>'
  let html = readFileSync('docs/index.html','utf8')
    .replace('<!-- deployment metadata -->',metadata)
    .replace('<!-- repository link -->',link(repo,'GitHub','btn'))
    .replace('<!-- architecture link -->',link(repo + '/blob/HEAD/docs/architecture.md','See sequence diagrams','more'))
    .replace('<!-- performance link -->',link(repo + '/blob/HEAD/docs/performance.md','Read the test results','more'))
  if (app) html = html.replace('class="btn primary" href="#tour">Explore Trim','class="btn" href="#tour">Product tour')
    .replace('<!-- app link -->',link(app,'Open Trim','btn primary'))
    .replace(/<a class="btn design"[^>]*>How it works<\/a>/,'')
  const assets = ['mark.svg','network.svg','showcase.css','showcase.js','desktop.png','mobile.png','dashboard.png']
  const allowed = [...assets,'index.html','trim-share.png','sitemap.xml','.nojekyll']
  mkdirSync(out,{recursive:true})
  if (readdirSync(out,{withFileTypes:true}).some(file => !file.isFile() || !allowed.includes(file.name)))
    throw Error('Unexpected files in Pages output. Use an empty directory.')
  for (const file of assets) copyFileSync('docs/' + file, out + '/' + file)
  copyFileSync('src/main/resources/static/trim-share.png', out + '/trim-share.png')
  writeFileSync(out + '/index.html',html)
  writeFileSync(out + '/sitemap.xml','<?xml version="1.0" encoding="UTF-8"?>\n' +
    '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9"><url><loc>' + base + '</loc></url></urlset>\n')
  writeFileSync(out + '/.nojekyll','')
  return base
}
if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  console.log('Generated _site/ for',buildPages(process.env,'_site'))
}
