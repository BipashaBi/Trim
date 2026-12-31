const {defineConfig}=require('@playwright/test')
module.exports=defineConfig({
 testDir:'tests/e2e',workers:1,timeout:120000,
 use:{baseURL:process.env.BASE_URL||'http://localhost:3000'},
 projects:[
  {name:'chromium',use:{browserName:'chromium',launchOptions:{executablePath:process.env.CHROME_PATH}}},
  {name:'firefox',use:{browserName:'firefox'}},
  {name:'webkit',use:{browserName:'webkit'}}
 ]
})
