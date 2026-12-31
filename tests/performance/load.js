import http from 'k6/http'
import {check,fail} from 'k6'
import {Counter,Rate,Trend} from 'k6/metrics'

const base=__ENV.BASE_URL || 'http://localhost:3000'
const mode=__ENV.MODE || 'hot'
const latency=new Trend('trim_latency',true)
const errors=new Rate('trim_errors')
const requests=new Counter('trim_requests')
export const options={
  vus:Number(__ENV.VUS || 8),duration:__ENV.DURATION || '15s',
  summaryTrendStats:['avg','med','p(95)','p(99)','max'],
  thresholds:{trim_errors:['rate<0.01']},
  noCookiesReset:true
}
function csrf(){
  const response=http.get(base+'/api/v1/auth/csrf')
  if(response.status!==200)fail('CSRF session unavailable')
  return response.json('token')
}
function create(token){
  return http.post(base+'/api/v1/urls',JSON.stringify({originalUrl:'https://example.org/trim-load'}),
    {headers:{'Content-Type':'application/json','X-CSRF-TOKEN':token}})
}
export function setup(){
  if(!['hot','cold','create'].includes(mode))fail('Use hot, cold or create')
  if(mode!=='hot')return {}
  const response=create(csrf())
  if(response.status!==201)fail('Check creation rate limit or session settings')
  return {code:response.json('shortCode')}
}
let token
export default function(data){
  let code=data.code
  if(mode!=='hot'){
    token=token||csrf()
    const response=create(token)
    if(mode==='create'||response.status!==201){
      observe(response,201)
      return
    }
    code=response.json('shortCode')
  }
  const response=http.get(base+'/s/'+code,{redirects:0,tags:{name:'GET /s/:code'}})
  observe(response,302)
}
function observe(response,status){
  const ok=check(response,{'correct response':r=>r.status===status && (status!==302 || r.headers.Location==='https://example.org/trim-load')})
  latency.add(response.timings.duration)
  errors.add(!ok)
  requests.add(1)
}
export function handleSummary(data){
  const result={mode,vus:options.vus,duration_ms:data.state.testRunDurationMs,
    requests:data.metrics.trim_requests.values,latency_ms:data.metrics.trim_latency.values,
    error_rate:data.metrics.trim_errors.values.rate}
  const output=JSON.stringify(result,null,2)+'\n'
  return {stdout:output,[__ENV.REPORT||'reports/k6.json']:output}
}
