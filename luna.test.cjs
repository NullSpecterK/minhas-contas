const test = require('node:test');
const assert = require('node:assert/strict');
const handler = require('./api/luna.js');
test('PicPay sem nome, totais por padrão e autorização por pedido', async () => {
  process.env.LUNA_WORKER_URL='https://example.invalid';
  process.env.LUNA_PROXY_TOKEN='synthetic';
  process.env.LUNA_REDIS_URL='https://quota.invalid';
  process.env.LUNA_REDIS_TOKEN='fake';
  process.env.LUNA_RATE_SECRET='fake';
  let payload, result;
  global.fetch=async (_,opts)=>{
    if(_===process.env.LUNA_REDIS_URL)return Response.json({result:1});
    payload=JSON.parse(opts.body);
    return Response.json({reply:'ok',action:{type:'register_picpay_payment',amount:20}});
  };
  for(const includeDetails of [false,true,false]){
    const body={message:'PicPay',includeDetails,history:[{role:'user',content:'anterior'}],
      context:{month:'2026-12',totals:{billsOpen:50},bills:[{name:'privado'}]}};
    await handler({method:'POST',headers:{origin:'https://minhas-contas-zeta.vercel.app'},body},
      {setHeader(){},end(text){result=JSON.parse(text)}});
    assert.equal(JSON.stringify(payload).includes('privado'),includeDetails);
    assert.equal(payload.history.length,1);
    assert.equal(payload.history[0].content,'PicPay');
    assert.deepEqual(result.action,{type:'register_picpay_payment',amount:20});
  }
});

test('limite compartilhado e indisponibilidade impedem envio',async()=>{
  for(const [result,status] of [[0,429],[null,503]]){
    let calls=0;
    global.fetch=async(url,opts)=>{
      calls++;assert.equal(url,process.env.LUNA_REDIS_URL);
      assert(!opts.body.includes('192.0.2.5'));
      return Response.json({result});
    };
    const res={setHeader(){},end(){}};
    await handler({method:'POST',headers:{origin:'https://minhas-contas-zeta.vercel.app','x-real-ip':'192.0.2.5'},body:{message:'ok'}},res);
    assert.equal(res.statusCode,status);assert.equal(calls,1);
  }
});
