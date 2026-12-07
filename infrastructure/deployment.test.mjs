import {test} from 'node:test'
import assert from 'node:assert/strict'
import {mkdtemp,mkdir,copyFile,readFile,rm} from 'node:fs/promises'
import {tmpdir} from 'node:os'
import {join} from 'node:path'
import {spawnSync} from 'node:child_process'
async function generated(origin,verify){
 const root=await mkdtemp(join(tmpdir(),'dukaan-config-'))
 try{
  await mkdir(join(root,'infrastructure'))
  const script=join(root,'infrastructure','configure-vercel.mjs')
  await copyFile(new URL('./configure-vercel.mjs',import.meta.url),script)
  const result=spawnSync(process.execPath,[script],{env:{...process.env,API_ORIGIN:origin},encoding:'utf8'})
  await verify(result,root)
 }finally{await rm(root,{recursive:true,force:true})}
}
test('deployment rejects HTTP, credentials and path-based backend origins',async()=>{
 for(const origin of ['http://api.example.test','https://user:password@api.example.test','https://api.example.test/private','https://localhost'])await generated(origin,result=>assert.equal(result.status,1))
})
test('deployment preserves API-first routing and public shell-only cache policies',async()=>{
 await generated('https://api.example.test',async(result,root)=>{
  assert.equal(result.status,0)
  const config=JSON.parse(await readFile(join(root,'vercel.json'),'utf8'))
  assert.equal(config.rewrites[0].destination,'https://api.example.test/api/:path*')
  assert.equal(config.rewrites.at(-1).destination,'/index.html')
  const header=(source,key)=>config.headers.find(r=>r.source===source)?.headers.find(h=>h.key===key)?.value
  assert.equal(header('/api/:path*','Cache-Control'),'no-store')
  assert.match(header('/sw.js','Cache-Control'),/must-revalidate/)
  assert.equal(header('/(.*)','Strict-Transport-Security'),'max-age=31536000')
 })
})
