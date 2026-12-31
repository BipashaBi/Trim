// Use Lighthouse's Node API to keep an isolated browser session for the three owner routes.
const fs=require('node:fs')
const {spawnSync}=require('node:child_process')
const puppeteer=require('puppeteer-core')
const {randomUUID}=require('node:crypto')
const profile=process.argv[2]
const config='lighthouserc.'+profile+'.cjs'
const {collect,upload}=require('../'+config).ci
const median=values=>values.sort((a,b)=>a-b)[Math.floor(values.length/2)]

async function signIn(browser,origin){
  const page=await browser.newPage()
  const email=randomUUID()+'@example.test', password=randomUUID()
  await page.goto(origin+'/register')
  await page.type('[name=name]','Trim audit')
  for(const path of ['/login','/dashboard']){
    await page.type('[name=email]',email)
    await page.type('[name=password]',password)
    await Promise.all([page.waitForNavigation(),page.click('main form button')])
    if(new URL(page.url()).pathname!==path)throw Error('Audit sign-in failed at '+page.url())
  }
  await page.close()
}
async function audit(){
  const {default:lighthouse}=await import('lighthouse')
  const preset=collect.settings.preset==='desktop'?(await import('lighthouse/core/config/desktop-config.js')).default:undefined
  const browser=await puppeteer.launch({executablePath:process.env.CHROME_PATH||require('playwright').chromium.executablePath(),
    args:process.env.CHROME_NO_SANDBOX?['--no-sandbox']:[]})
  const dir=upload.outputDir
  fs.mkdirSync(dir,{recursive:true})
  fs.mkdirSync('.lighthouseci',{recursive:true})
  for(const file of fs.readdirSync('.lighthouseci'))if(/^lhr-.*\.json$/.test(file))fs.unlinkSync('.lighthouseci/'+file)
  const summary={}
  try{
    for(const url of collect.url){
      const {pathname,origin}=new URL(url)
      const name=pathname.slice(1)||'landing'
      const owner=['dashboard','links','analytics'].includes(name)
      if(name==='dashboard')await signIn(browser,origin)
      const runs=[]
      for(let i=1;i<=collect.numberOfRuns;i++){
        const flags={port:Number(new URL(browser.wsEndpoint()).port),output:['html','json'],logLevel:'error',disableStorageReset:owner}
        const {lhr,report}=await lighthouse(url,flags,preset)
        if(lhr.runtimeError || new URL(lhr.finalDisplayedUrl).pathname!==pathname || lhr.audits['http-status-code'].score!==1)
          throw Error('Audit navigation failed '+name+' '+lhr.runtimeError?.message+' '+lhr.finalDisplayedUrl)
        fs.writeFileSync(dir+'/'+name+'-'+i+'.html',report[0])
        fs.writeFileSync(dir+'/'+name+'-'+i+'.json',report[1])
        fs.copyFileSync(dir+'/'+name+'-'+i+'.json','.lighthouseci/lhr-'+Date.now()+'.json')
        const result=Object.fromEntries(Object.entries(lhr.categories).map(([k,v])=>[k,Math.round(v.score*100)]))
        for(const key of ['largest-contentful-paint','cumulative-layout-shift','total-blocking-time','first-contentful-paint','total-byte-weight'])
          result[key]=lhr.audits[key].numericValue
        runs.push(result)
        console.log(profile,name,i,JSON.stringify(result))
      }
      summary[name]=Object.fromEntries(Object.keys(runs[0]).map(k=>[k,median(runs.map(r=>r[k]))]))
      fs.writeFileSync(dir+'/medians.json',JSON.stringify(summary,null,2))
    }
  }finally{await browser.close()}
  const assert=spawnSync(process.execPath,['node_modules/@lhci/cli/src/cli.js','assert','--config='+config],{stdio:'inherit'})
  process.exitCode=assert.status??1
}
audit().catch(e=>{console.error(e);process.exitCode=1})
