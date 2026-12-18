// node --test tests/redis.local.cjs with REDIS_SERVER pointing to a disposable Redis binary.
const {test}=require('node:test');
const assert=require('node:assert/strict');
const {spawn}=require('node:child_process');
const {once}=require('node:events');
const net=require('node:net');
const {randomUUID}=require('node:crypto');
const {setTimeout:wait}=require('node:timers/promises');

test('Redis local compartilhado entre dois carregamentos independentes da Luna',
 {skip:!process.env.REDIS_SERVER,timeout:30000}, async t=>{
 const probe=net.createServer();
 probe.listen(0,'127.0.0.1'); await once(probe,'listening');
 const port=probe.address().port;
 await new Promise(r=>probe.close(r));
 const fs=require('node:fs');
 const cwd=fs.mkdtempSync(require('node:path').join(require('node:os').tmpdir(),'luna-test-'));
 t.after(()=>fs.rmSync(cwd,{recursive:true,force:true}));
 const server=spawn(process.env.REDIS_SERVER,['--bind','127.0.0.1','--port',String(port),'--save','','--appendonly','no'],{cwd,windowsHide:true,stdio:'ignore'});
 t.after(()=>{if(server.exitCode==null&&!server.killed)server.kill()});
 function redis(args){
  return new Promise((resolve,reject)=>{
   const conn=net.connect(port,'127.0.0.1');
   conn.on('error',reject).setTimeout(1500,()=>conn.destroy(Error('timeout')));
   conn.on('connect',()=>conn.write('*'+args.length+'\r\n'+args.map(v=>'$'+Buffer.byteLength(String(v))+'\r\n'+v+'\r\n').join('')));
   let data='';
   conn.on('data',chunk=>{
    data+=chunk;
    if(!data.includes('\r\n'))return;
    conn.destroy();
    if(data.startsWith('-'))reject(Error('Redis refused command'));
    else resolve(data[0]===':'?Number(data.slice(1)):data.slice(1).trim());
   });
  });
 }
 for(let i=0;i<100;i++){if(await redis(['PING']).catch(()=>null)==='PONG')break;await wait(50)}
 assert.equal(await redis(['PING']),'PONG');
 assert.equal(server.exitCode,null);
 const path=require.resolve('../api/luna.js');
 const first=require(path);delete require.cache[path];const second=require(path);
 Object.assign(process.env,{LUNA_REDIS_URL:'https://quota.invalid',LUNA_RATE_SECRET:randomUUID(),
  LUNA_REDIS_TOKEN:randomUUID(),LUNA_PROXY_TOKEN:randomUUID(),LUNA_WORKER_URL:'https://worker.invalid',LUNA_DAILY_LIMIT:'14'});
 const forwarded=[],requests=[];
 // Translate the REST envelope to RESP. Only the worker is simulated.
 const original=global.fetch;t.after(()=>{global.fetch=original});
 global.fetch=async(url,opts)=>{
  const data=JSON.parse(opts.body);
  if(url===process.env.LUNA_REDIS_URL){
   requests.push(data);
   return Response.json({result:await redis(data)});
  }
  assert.equal(url,process.env.LUNA_WORKER_URL);forwarded.push(data);
  return Response.json({reply:'ok'});
 };
 async function query(handler,ip){
  const res={setHeader(){},end(){}};
  await handler({method:'POST',headers:{origin:'https://minhas-contas-zeta.vercel.app','x-real-ip':ip},
   body:{message:'resumo',history:[{role:'user',content:'privado'}],context:{month:'2026-12',
   totals:{billsOpen:17,description:'privado'},bills:[{name:'privado'}],incomes:[{name:'privado'}]}}},res);
  return res.statusCode;
 }
 const statuses=await Promise.all(Array.from({length:15},(_,i)=>query(i%2?first:second,'192.0.2.1')));
 assert.equal(statuses.filter(x=>x===200).length,12);
 assert.equal(statuses.filter(x=>x===429).length,3);
 assert.equal(await query(first,'192.0.2.2'),200);
 assert.equal(await query(second,'192.0.2.3'),200);
 assert.equal(await query(first,'192.0.2.4'),429);
 assert(!JSON.stringify(requests).includes('192.0.2.'));
 for(const [key,limit] of [[requests[0][3],60],[requests[0][4],86400]]){
  const ttl=await redis(['TTL',key]);assert(ttl>0&&ttl<=limit);
 }
 const stopped=once(server,'exit');server.kill();await stopped;
 assert.equal(await query(second,'192.0.2.5'),503);
 assert.equal(forwarded.length,14);
 for(const body of forwarded){
  assert.deepEqual(Object.keys(body.context).sort(),['month','monthLabel','totals']);
  assert.deepEqual(body.context.totals,{billsOpen:17});assert(!JSON.stringify(body).includes('privado'));
  assert.deepEqual(body.history,[{role:'user',content:'resumo'}]);
 }
 console.log('12/15 por IP, 14 globais, TTL, 429, 503 e minimização OK');
});
