// Snapshot per-replica Micrometer counters using a short-lived operator session.
const {request}=require('playwright')
const {execFileSync}=require('node:child_process')
const files=(process.env.TRIM_COMPOSE_FILES||'compose.distributed.yaml').split(',').flatMap(f=>['-f',f])
async function main(){
 const client=await request.newContext({baseURL:process.env.BASE_URL || 'http://localhost:3000'})
 async function post(action,data){
  const token=(await (await client.get('/api/v1/auth/csrf')).json()).token
  const res=await client.post('/api/v1/auth/'+action,{data,headers:{'X-CSRF-TOKEN':token}})
  if(!res.ok())throw Error(action+' failed '+res.status())
 }
 await post('login',{email:process.env.TRIM_ADMIN_EMAIL,password:process.env.TRIM_ADMIN_PASSWORD})
 try{
  const cookie=(await client.storageState()).cookies.find(c=>c.name==='TRIMSESSION')
  const report={}
  for(const node of ['trim1','trim2','trim3']){
   const command='read -r cookie; for metric in trim.redirect "trim.cache?tag=result:hit" "trim.cache?tag=result:miss"; do wget -Y off -qO- --header="Cookie: $cookie" "http://'+node+':3000/actuator/metrics/$metric" || echo "{}"; echo; done'
   const out=execFileSync('docker',['compose',...files,'exec','-T','proxy','sh','-c',command],{encoding:'utf8',input:cookie.name+'='+cookie.value+'\n'})
   const [requests,hits,misses]=out.trim().split(/\n+/).map(x=>JSON.parse(x).measurements?.find(m=>m.statistic==='COUNT')?.value??0)
   report[node]={requests,hits,misses}
  }
  console.log(JSON.stringify(report,null,2))
 }finally{await post('logout',{});await client.dispose()}
}
main().catch(err=>{console.error(err.message);process.exitCode=1})
