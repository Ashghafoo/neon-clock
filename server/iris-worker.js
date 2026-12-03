// Ask iris server (Cloudflare Worker). Secrets: ANTHROPIC_API_KEY and IRIS_TOKEN.
const cors = { 'access-control-allow-origin': '*', 'access-control-allow-headers': 'authorization,content-type', 'access-control-allow-methods': 'POST,OPTIONS' };
const reply = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { ...cors, 'content-type': 'application/json' } });

export default {
  async fetch(request, env) {
    if (request.method === 'OPTIONS') return new Response(null, { headers: cors });
    if (request.method !== 'POST') return reply({ error: 'POST only' }, 405);
    if (!env.IRIS_TOKEN || request.headers.get('authorization') !== `Bearer ${env.IRIS_TOKEN}`) return reply({ error: 'unauthorized' }, 401);
    const { prompt } = await request.json().catch(() => ({}));
    if (typeof prompt !== 'string' || prompt.length > 12000) return reply({ error: 'bad request' }, 400);
    const r = await fetch('https://api.anthropic.com/v1/messages', {
      method: 'POST',
      headers: { 'x-api-key': env.ANTHROPIC_API_KEY, 'anthropic-version': '2023-06-01', 'content-type': 'application/json' },
      body: JSON.stringify({ model: 'claude-haiku-5-5', max_tokens: 600, messages: [{ role: 'user', content: prompt }] }),
    });
    if (!r.ok) return reply({ error: 'model request failed', status: r.status }, 502);
    const data = await r.json();
    return reply({ text: data.content.filter(b => b.type === 'text').map(b => b.text).join('') });
  },
};
