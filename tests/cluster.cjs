// Run with a disposable distributed Compose stack. OUTAGES=1 stops and restarts Redis and Kafka.
const {request}=require('playwright')
const {execFileSync}=require('node:child_process')
const {randomUUID}=require('node:crypto')
const assert=require('node:assert/strict')
const baseURL=process.env.BASE_URL || 'http://localhost:3000'
const files=(process.env.TRIM_COMPOSE_FILES||'compose.distributed.yaml').split(',').flatMap(f=>['-f',f])
const compose=(...args)=>execFileSync('docker',['compose',...files,...args],{encoding:'utf8',timeout:60000}).trim()
const redis=(...args)=>compose('exec','-T','redis','redis-cli','--raw',...args)
const sql=query=>compose('exec','-T','db','psql','-U','trim','-Atc',query)
const pause=ms=>new Promise(done=>setTimeout(done,ms))
async function until(fn){
 for(let i=0;i<90;i++){if(await fn())return;await pause(1000)}
 throw Error('Timed out waiting for '+fn)
}
async function suite(){
 const guest=await request.newContext({baseURL})
 const owner=await request.newContext({baseURL})
 const admin=await request.newContext({baseURL})
 async function mutate(ctx,method,path,data,status=204){
   const csrf=await (await ctx.get('/api/v1/auth/csrf')).json()
   const res=await ctx.fetch('/api/v1/'+path,{method,data,headers:{'X-CSRF-TOKEN':csrf.token}})
   assert.equal(res.status(),status,path+' returned '+res.status())
   return res
 }
 const login={email:randomUUID()+'@example.test',password:randomUUID()}
 await mutate(owner,'POST','auth/register',{name:'Cluster test',...login},201)
 await mutate(owner,'POST','auth/login',login,200)
 const link=await (await mutate(owner,'POST','urls',{originalUrl:'https://example.org/first'},201)).json()
 const path='/s/'+link.shortCode,key='url:public:'+link.shortCode,url='urls/'+link.id
 const follow=(ctx=guest)=>ctx.get(path,{maxRedirects:0})
 const getClicks=async()=> (await (await owner.get('/api/v1/'+url+'/analytics')).json()).clicks
 for(let i=0;i<12;i++)assert.equal((await follow()).status(),302)
 await until(async()=>await getClicks()===12)
 assert.match(redis('GET',key),/first/)
 console.log('Shared session, 12 redirects, Redis fill and Kafka aggregation passed')
 await mutate(owner,'PATCH',url,{isPrivate:true},200)
 assert.equal(redis('EXISTS',key),'0')
 assert.equal((await follow()).status(),404)
 assert.equal((await follow(owner)).status(),302)
 assert.equal(redis('EXISTS',key),'0')
 await mutate(owner,'PATCH',url,{isPrivate:false,originalUrl:'https://example.org/edited'},200)
 assert.equal((await follow()).headers().location,'https://example.org/edited')
 await until(async()=>await getClicks()===14)
 if(process.env.TRIM_ADMIN_PASSWORD){
   await mutate(admin,'POST','auth/login',{email:process.env.TRIM_ADMIN_EMAIL,password:process.env.TRIM_ADMIN_PASSWORD},200)
   await mutate(admin,'PATCH','admin/'+url+'/status',{active:false})
   await mutate(owner,'PATCH',url,{active:true},200)
   assert.equal((await follow()).status(),410)
   await mutate(admin,'PATCH','admin/'+url+'/status',{active:true})
 }
 console.log('Privacy, cache eviction, edits and moderation checks passed')
 if(process.env.OUTAGES){
   try{
     compose('stop','kafka')
     assert.equal((await follow()).status(),302)
     assert.ok(Number(sql('select count(*) from outbox_events'))>0)
   }finally{compose('start','kafka')}
   await until(async()=>await getClicks()===15)
   console.log('Kafka outage and outbox recovery passed')
   try{
     compose('stop','redis')
     assert.equal((await follow()).status(),302)
     assert.equal((await follow(owner)).status(),302)
   }finally{compose('start','redis')}
   // Each Lettuce connection has its own backoff. Wait for session reads on all replicas.
   await until(async()=>{
     for(let i=0;i<9;i++){
       const res=await owner.get('/api/v1/dashboard/statistics')
       if(!res.ok())return false
     }
     return true
   })
   await until(async()=>await getClicks()===17)
   console.log('Redis outage public fallback passed')
 }
 await mutate(owner,'DELETE',url)
 assert.equal((await follow()).status(),404)
 if(process.env.CHECK_LIMIT){
   // Do not count admissions from earlier tests in this IP's sliding window.
   const guests=redis('--scan','--pattern','rate:create:*').split('\n').filter(key=>/^rate:create:[a-f0-9]{64}$/.test(key))
   const ttl=Math.max(0,...guests.map(key=>Number(redis('TTL',key))))
   if(ttl>0)await pause((ttl+1)*1000)
   for(let i=0;i<10;i++)await mutate(guest,'POST','urls',{originalUrl:'https://example.org/limit'},201)
   const limited=await mutate(guest,'POST','urls',{originalUrl:'https://example.org/limit'},429)
   assert.ok(Number(limited.headers()['retry-after'])>0)
   console.log('Shared guest rate limit and Retry-After passed')
 }
 for(const ctx of [guest,owner,admin])await ctx.dispose()
}
suite().catch(error=>{console.error(error);process.exitCode=1})
