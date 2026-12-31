module.exports = profile => {
  const base = process.env.BASE_URL || 'http://localhost:3000'
  const thresholds = {
    'categories:performance':['error',{minScore:.95,aggregationMethod:'median'}],
    'categories:accessibility':['error',{minScore:1,aggregationMethod:'median'}],
    'categories:best-practices':['error',{minScore:1,aggregationMethod:'median'}]
  }
  return {ci:{
    collect:{
      numberOfRuns:3,
      url:['/','/login','/register','/dashboard','/links','/analytics'].map(path=>base+path),
      settings:profile==='desktop'?{preset:'desktop'}:{}
    },
    assert:{assertMatrix:[
      {matchingUrlPattern:'^https?://[^/]+/$', assertions:{...thresholds,'categories:seo':['error',{minScore:1,aggregationMethod:'median'}]}},
      {matchingUrlPattern:'/(login|register|dashboard|links|analytics)$',assertions:thresholds}
    ]},
    upload:{target:'filesystem',outputDir:'reports/lighthouse/'+profile}
  }}
}
