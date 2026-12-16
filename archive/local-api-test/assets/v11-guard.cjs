// Test-only egress and cost gate. Do not change the adapter's request or response.
const original = globalThis.fetch;
let posts = 0;
const diag = s => require('node:fs').writeSync(3,s+'\n');
const netError = e => ({ENOTFOUND:'dns',EAI_AGAIN:'dns',ETIMEDOUT:'timeout',UNABLE_TO_GET_ISSUER_CERT_LOCALLY:'trust',ECONNRESET:'reset',UND_ERR_CONNECT_TIMEOUT:'timeout'})[e.cause?.code]||'transport';
globalThis.fetch = async (input, init) => {
  const url = String(input);
  if (url === 'https://api.deepseek.com/models' && (!init?.method || init.method === 'GET')) {
    try { const response=await original(input, {...init, redirect:'error'}); diag('listing_returned'); return response; }
    catch(e) { diag('listing_network'); diag(netError(e)); throw Error('listing transport'); }
  }
  if (url === 'https://api.deepseek.com/anthropic/v1/messages' && init?.method === 'POST') {
    const b = JSON.parse(init.body);
    if(process.env.PROBE_TOOLS==='1' && b.messages.at(-1)?.content?.some(p=>p.type==='tool_result')) throw Error('post-tool summary not requested');
    if (b.model!=='deepseek-flash') diag('unexpected_model');
    else if (b.max_tokens>160) diag('output_cap');
    else if (!(b.tools??[]).every(t=>t.name==='write')) diag('unexpected_tools');
    else if (++posts > Number(process.env.PROBE_LIMIT)) diag('budget');
    else { diag('message_sent'); try {
      const r=await original(input,{...init,redirect:'error'}); diag(r.ok?'provider_ok':({400:'provider_bad_request',401:'provider_auth',402:'provider_balance',429:'provider_limit'}[r.status]||'provider_http')); return r;
    } catch(e) { diag(netError(e)); throw e; } }
  }
  else diag('unexpected_route');
  throw Error('test egress limit');
};
