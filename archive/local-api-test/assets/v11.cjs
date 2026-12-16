// Drives only the private child launched here. Never serialize provider bodies or errors.
const fs = require('node:fs'), path = require('node:path'), {spawn} = require('node:child_process');
const {randomUUID} = require('node:crypto'), {once} = require('node:events');
const {setTimeout: sleep} = require('node:timers/promises');
const [engine,mode] = process.argv.slice(2), home = process.env.HOME;
let stage = 'boot', child, ws;
const pass = name => process.stdout.write(`PASS ${name}\n`);
const check = v => { if (!v) throw Error(); };
const watchdog = setTimeout(() => { child?.kill('SIGKILL'); process.exit(1); }, 135000);
(async () => {
  const key = fs.readFileSync(0,'ascii');
  if(mode==='network') {
    for (const bundled of [false,true]) {
      const js=`fetch('https://api.deepseek.com/models',{redirect:'error',signal:AbortSignal.timeout(8000)}).then(r=>console.log(r.status===401?'ok':'http')).catch(e=>{const s=e.cause?.code||e.code||e.name;console.log(/^([A-Z_]{3,60}|TimeoutError)$/.test(s)?s:'unknown')})`;
      const run=require('node:child_process').spawnSync(process.execPath,[...(bundled?['--use-bundled-ca']:[]),'-e',js],{encoding:'utf8',timeout:10000});
      const outcome=run.stdout?.trim(); const allowed=['ok','http','ENETUNREACH','ECONNREFUSED','ECONNRESET','EACCES','EPERM','ENOTFOUND','EAI_AGAIN','EBADF','ENOENT','ETIMEDOUT','UND_ERR_CONNECT_TIMEOUT','CERT_HAS_EXPIRED','ERR_TLS_CERT_ALTNAME_INVALID','UNABLE_TO_GET_ISSUER_CERT','UNABLE_TO_GET_ISSUER_CERT_LOCALLY','UNABLE_TO_VERIFY_LEAF_SIGNATURE','SELF_SIGNED_CERT_IN_CHAIN','DEPTH_ZERO_SELF_SIGNED_CERT','TimeoutError','ERR_SSL_CERTIFICATE_VERIFY_FAILED'];
      process.stdout.write('NOTE '+(bundled?'bundled_':'stock_')+(allowed.includes(outcome)?outcome.toLowerCase():'other')+'\n');
    }
    return;
  }
  const tools=mode==='tools' || mode==='allow';
  const limit = {preflight:0,live:2,tools:2,allow:1}[mode]; check(limit !== undefined);
  child = spawn(process.execPath,['--use-bundled-ca','--require',path.join(engine,'owner.cjs'),'--require',path.join(home,'v11-guard.cjs'),path.join(engine,'lib/bin.js'),'web','--patch',path.join(engine,'workbench.yml'),'--patch',path.join(home,'v11.yml'),'--host','127.0.0.1','--port','0','--no-open'],{
    env:{...process.env, PROBE_LIMIT:String(limit),PROBE_TOOLS:tools?'1':'0'},stdio:['pipe','pipe','ignore','pipe']
  });
  require('node:readline').createInterface({input:child.stdio[3]}).on('line',s=>{
    if (/^(listing_returned|listing_network|unexpected_model|output_cap|unexpected_tools|budget|message_sent|provider_ok|provider_bad_request|provider_auth|provider_balance|provider_limit|provider_http|dns|timeout|trust|reset|transport|unexpected_route)$/.test(s)) process.stdout.write('NOTE '+s+'\n');
  });
  const lines = require('node:readline').createInterface({input:child.stdout});
  let match;
  for await (const line of lines) {
    match = /^dsh web: (http:\/\/127\.0\.0\.1:[1-9][0-9]{0,4})\/\?token=([\w-]{43})$/.exec(line);
    if (match) break;
  }
  check(match); child.stdout.resume(); stage='login';
  const base=match[1], login=await fetch(`${base}/?token=${match[2]}`,{redirect:'manual'});
  check(login.status===303 && login.headers.get('location')==='./');
  const cookie=login.headers.get('set-cookie').split(';')[0]; check(/^dsh-auth-[\w-]+=v1\.[\w-]+\.[\w-]+$/.test(cookie));
  const caps=await (await fetch(base+'/dsh-geek/v1/capabilities',{headers:{cookie},redirect:'error'})).json();
  check(caps.v===1 && caps.bridge==='0.4.0'); pass('v11_bridge');
  async function rpc(method,args) {
    const rpcId=randomUUID();
    const r=await fetch(base+'/api/'+method,{method:'POST',headers:{cookie,'content-type':'application/json'}, redirect:'error',
      body:JSON.stringify({type:'client-request',rpcId,method,payload:{args}}),signal:AbortSignal.timeout(10000)});
    check(r.status===200); const b=await r.json(); check(b.rpcId===rpcId && b.type==='server-response');
    if (!b.result.ok) { if (['gateway/arguments-invalid','gateway/internal','gateway/not-found','gateway/bad-request'].includes(b.result.error?.code)) process.stdout.write('NOTE '+b.result.error.code.split('/')[1].replaceAll('-','_')+'\n'); throw Error(); }
    return b.result.value;
  }
  stage='credential_describe'; const ref='DEEPSEEK_API_KEY';
  const status=async ()=>(await rpc('credentials/describe',{refs:[ref]}))[ref];
  const before=await status(); check(!before.configured && before.writable); pass('credential_absent');
  if (key) { stage='credential_set'; await rpc('credentials/set',{ref,value:key}); check((await status()).configured); pass(stage); }
  async function newSession() {
    const made=await rpc('session/create',{request:{cwd:process.cwd(),agentPreset:'smoke'}});
    check(typeof made.sessionId==='string' && made.sessionId.length>0 && made.agentPreset==='smoke'); return made.sessionId;
  }
  stage='session_create'; let id=await newSession(); pass(stage);
  const req=(name,fields)=>rpc('session/'+name,{request:{sessionId:id,...fields}});
  stage='session_page'; const events=async ()=>(await rpc('session/page',{request:{address:{kind:'session',sessionId:id},maxMessages:100}})).records.map(r=>r.event);
  check((await events()).length>0); pass(stage);
  stage='mux'; ws=new WebSocket(base.replace('http:','ws:')+'/api/remote.mux',{headers:{cookie}});
  const queue=[]; ws.onmessage=e=>{try{queue.push(JSON.parse(e.data));}catch{queue.push(null);}};
  await once(ws,'open'); const streamId=randomUUID(); ws.send(JSON.stringify({type:'open',streamId,endpoint:'$events',payload:{args:{}}}));
  async function nextFrame(){for(let i=0;i<100;i++){if(queue.length)return queue.shift();await sleep(60);}throw Error();}
  const frame=await nextFrame(); check(frame.streamId===streamId && frame.type==='item' && frame.value.type==='ready');
  const clientId=frame.value.clientId; pass(stage);
  if(mode==='preflight') return;
  async function select() {
    const sel=await req('selectModel',{provider:'deepseek-official',model:'deepseek-flash',reasoningEffort:'off'});
    check(sel.selected.provider==='deepseek-official' && sel.selected.model==='deepseek-flash');
  }
  stage='select_model'; await select(); pass(stage);
  const marker='probe-'+randomUUID().slice(0,12);
  for(let n=mode==='allow'?1:0;n<2;n++) {
    const name=n?'allow.txt':'deny.txt';
    // A deliberately blocked summary leaves an unfinished model conversation. Do not
    // replay that tool result in a new approval case. Recall still reuses the same ID.
    if(mode==='tools' && n) { id=await newSession(); await select(); }
    const turn=tools?(n?'tool_allow':'tool_deny'):(n?'recall':'first_reply'); stage=turn;
    if(tools) check(!fs.existsSync(name));
    const start=(await events()).at(-1).seq; let decided=false;
    const text=tools?`Call write exactly once, file_path ${name}, content ${marker}, sandbox_permissions workspace-write, justification Synthetic fixture test. No other calls. Reply only DONE or DENIED. Never retry.`:
      n?'Repeat exactly the marker from my previous message. Do not use tools.':`Remember this marker. Reply with only ${marker}. Do not use tools.`;
    await req('prompt',{requestId:randomUUID(),mode:'queue',content:[{type:'text',text}]});
    let finished=false;
    for(let i=0;i<90;i++) {
      await sleep(400); const pending=queue.splice(0), records=(await events()).filter(e=>e.seq>start);
      for(const f of pending) {
        const v=f?.value; if(v?.type!=='waterfall') continue;
        stage='approval_identity'; check(tools && !decided && v.event==='approval/request' && v.agentId===id && v.request.toolName==='write');
        const calls=records.filter(e=>e.type==='tool/call'); check(calls.length===1 && calls[0].data.callId===v.request.callId && calls[0].data.name==='write');
        stage='fixture_arguments';
        const a=JSON.parse(calls[0].data.arguments); check(a.file_path===name && a.content===marker && a.sandbox_permissions==='workspace-write');
        check(Object.keys(a).every(k=>['file_path','content','sandbox_permissions','justification'].includes(k)) && !fs.existsSync(name)); pass(stage);
        stage='approval_response';
        await rpc('$events/result',{clientId,eventId:v.eventId,outcome:{kind:'result',value:n?'allowed-once':'rejected'}}); decided=true;
      }
      const ended=records.find(e=>e.type==='turn/end'); if(!ended) continue;
      if(!tools && ended.data.reason.kind!=='completed'){ const k=ended.data.reason.kind; if(['error','blocked','max-tokens','aborted'].includes(k)) process.stdout.write('NOTE turn_'+k.replace('-','_')+'\n'); throw Error(); }
      if(tools) {
        stage='approval_outcome'; check(decided && records.some(e=>e.type==='approval/decided' && e.data.outcome===(n?'allowed-once':'rejected'))); pass(n?'engine_allowed_once':'engine_rejected');
        stage='matching_tool_result'; const calls=records.filter(e=>e.type==='tool/call'), results=records.filter(e=>e.type==='tool/result');
        check(calls.length===1 && results.length===1 && results[0].data.message.toolCallId===calls[0].data.callId);
        if(n) check(!results[0].data.error && !results[0].data.message.isError); pass(stage);
        stage='fixture_effect'; check(n?fs.lstatSync(name).isFile() && fs.readFileSync(name,'utf8')===marker:!fs.existsSync(name)); pass(n?'fixture_created_exact':'fixture_not_created');
      } else {
        check(!records.some(e=>e.type==='tool/call'));
        check(records.some(e=>e.type==='assistant/message' && e.data.message.role==='assistant' && e.data.message.content.filter(p=>p.type==='text').map(p=>p.text).join('').trim()===marker));
      }
      finished=true; break;
    }
    check(finished); pass(turn);
  }
})().catch(()=>{process.stdout.write('FAIL '+stage+'\n');process.exitCode=1;}).finally(async()=>{
  ws?.close(); if(child && child.exitCode===null && child.signalCode===null){const end=once(child,'exit');child.stdin.end();const timer=setTimeout(()=>child.kill('SIGKILL'),2500);await end;clearTimeout(timer);}
  clearTimeout(watchdog);
});
