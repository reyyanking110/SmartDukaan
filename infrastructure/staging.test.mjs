import {test} from 'node:test'
import assert from 'node:assert/strict'
import {readFile,readdir} from 'node:fs/promises'
import {PGlite} from '@electric-sql/pglite'
import {randomUUID} from 'node:crypto'
const migrations=new URL('../backend/src/main/resources/db/migration/',import.meta.url)
test('upgrade V1 to V4 retains existing tenant data and financial immutability',async()=>{
 const db=new PGlite()
 try{
  const files=(await readdir(migrations)).filter(f=>f.endsWith('.sql')).sort()
  await db.exec(await readFile(new URL(files[0],migrations),'utf8'))
  const business=randomUUID(),user=randomUUID()
  await db.query("insert into businesses(id,name,owner_name,contact,category) values($1,'Synthetic upgrade','Synthetic owner','test','test')",[business])
  await db.query("insert into users(id,business_id,email,name,password_hash,role) values($1,$2,'upgrade@example.test','Synthetic','not-a-real-password','OWNER')",[user,business])
  for(const file of files.slice(1))await db.exec(await readFile(new URL(file,migrations),'utf8'))
  assert.equal((await db.query('select name from businesses where id=$1',[business])).rows[0].name,'Synthetic upgrade')
  assert.equal((await db.query("select count(*) from information_schema.columns where table_name='purchases' and column_name='method'")).rows[0].count,1)
  const audit=randomUUID()
  await db.query("insert into audit_logs(id,actor_id,business_id,action) values($1,$2,$3,'SYNTHETIC_UPGRADE_TEST')",[audit,user,business])
  await assert.rejects(db.query('delete from audit_logs where id=$1',[audit]))
 }finally{await db.close()}
})
test('staging ingress protects admin with auth_request and excludes sensitive access-log fields',async()=>{
 const config=await readFile(new URL('./staging/nginx.conf.template',import.meta.url),'utf8')
 assert.match(config,/location \/api\/v1\/admin\/ \{\s*auth_request \/_mfa_check/)
 assert.match(config,/limit_req_status 429/)
 assert.match(config,/client_max_body_size 256k/)
 const format=config.split('\n').find(l=>l.startsWith('log_format'))
 for(const field of ['$request_uri','$args','$http_cookie','$http_authorization','$request_body'])assert.ok(!format.includes(field))
})
