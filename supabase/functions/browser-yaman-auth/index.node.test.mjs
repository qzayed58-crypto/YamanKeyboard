import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import vm from 'node:vm';
import { webcrypto } from 'node:crypto';
import { TextEncoder, TextDecoder } from 'node:util';

const source = await readFile(new URL('./index.ts', import.meta.url), 'utf8');
const PROJECT = 'https://scpdruukjorxbsbunrne.supabase.co';
const PUBLISHABLE_KEY = 'sb_publishable_vtAgp0wZlpbxXQevi4qkpQ_ZRgVU6OF';
const MAX_REQUEST_URL = 4096;
const MAX_CALLBACK_URL = 25000;
const b64 = bytes => Buffer.from(bytes).toString('base64url');
const un64 = text => Buffer.from(text, 'base64url');

async function fixture() {
  const rsa = await webcrypto.subtle.generateKey({ name: 'RSA-OAEP', modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: 'SHA-1' }, true, ['encrypt', 'decrypt']);
  const spki = new Uint8Array(await webcrypto.subtle.exportKey('spki', rsa.publicKey));
  const pub = b64(spki);
  assert(pub.length >= 300 && pub.length <= 1000);
  let handler;
  const context = vm.createContext({
    Deno: { serve(fn) { handler = fn; } },
    Response, URL, URLSearchParams, crypto: webcrypto, TextEncoder, TextDecoder,
    Uint8Array, ArrayBuffer, JSON, Math, String, Error, RegExp, Promise,
    atob: s => Buffer.from(s, 'base64').toString('binary'),
    btoa: s => Buffer.from(s, 'binary').toString('base64'),
  });
  vm.runInContext(source, context, { filename: 'supabase/functions/browser-yaman-auth/index.ts' });
  assert.equal(typeof handler, 'function');
  return { handler, pub, rsa };
}

function request(url, method = 'GET') { return new Request(url, { method }); }

function makeDom(html) {
  const script = html.match(/<script nonce="[^"]+">([\s\S]*?)<\/script>/)?.[1];
  assert(script, 'production HTML must include executable script');
  const fields = {
    f: { listeners: {}, addEventListener(name, fn) { this.listeners[name] = fn; }, replaceChildren() { this.replaced = true; }, reset() {} },
    status: { textContent: '' }, submit: { disabled: false }, email: { value: 'person@example.test' }, password: { value: 'temporary-password', cleared: false },
  };
  Object.defineProperty(fields.password, 'value', { get() { return this._value; }, set(v) { if (v === '') this.cleared = true; this._value = v; }, configurable: true });
  fields.password.value = 'temporary-password';
  const replacements = [];
  const location = { replace(url) { replacements.push(url); } };
  const calls = [];
  const sandbox = vm.createContext({
    document: { getElementById(id) { assert(fields[id], `unexpected DOM id ${id}`); return fields[id]; } },
    location, crypto: webcrypto, TextEncoder, TextDecoder, Uint8Array, JSON, String, Error, Promise,
    atob: s => Buffer.from(s, 'base64').toString('binary'),
    btoa: s => Buffer.from(s, 'binary').toString('base64'),
    fetch: async (url, options) => {
      calls.push({ url, options });
      return { ok: true, async json() { return { access_token: 'MOCK_ACCESS_SECRET', refresh_token: 'MOCK_REFRESH_SECRET', user: { id: 'mock-user-id', email_confirmed_at: '2026-01-01T00:00:00Z' } }; } };
    },
  });
  vm.runInContext(script, sandbox, { filename: 'production-generated-browser-script.js' });
  return { fields, replacements, calls };
}

test('runs production handler and generated page: encrypts mocked session into callback without exposing tokens', async () => {
  const { handler, pub, rsa } = await fixture();
  const state = b64(webcrypto.getRandomValues(new Uint8Array(32)));
  const response = await handler(request(`https://edge.example/browser-yaman-auth?state=${state}&pub=${pub}`));
  assert.equal(response.status, 200);
  assert.match(response.headers.get('content-type'), /text\/html/);
  assert.equal(response.headers.get('cache-control'), 'no-store, no-cache, must-revalidate');
  assert.match(response.headers.get('content-security-policy'), /connect-src https:\/\/scpdruukjorxbsbunrne\.supabase\.co/);
  const html = await response.text();
  assert(html.includes(pub));
  assert(html.includes(`const state=${JSON.stringify(state)},pub=${JSON.stringify(pub)}`));
  assert(html.includes("atob(pub.replace(/-/g,'+').replace(/_/g,'/')"));
  assert(!html.includes('MOCK_ACCESS_SECRET') && !html.includes('MOCK_REFRESH_SECRET'));

  const dom = makeDom(html);
  let prevented = false;
  await dom.fields.f.listeners.submit({ preventDefault() { prevented = true; } });
  assert(prevented);
  assert.equal(dom.calls.length, 1);
  const call = dom.calls[0];
  assert.equal(call.url, `${PROJECT}/auth/v1/token?grant_type=password`);
  assert.equal(call.options.method, 'POST');
  assert.equal(call.options.headers.apikey, PUBLISHABLE_KEY);
  assert.equal(call.options.credentials, 'omit');
  assert.equal(call.options.cache, 'no-store');
  assert.deepEqual(JSON.parse(call.options.body), { email: 'person@example.test', password: 'temporary-password' });
  assert.equal(dom.fields.password.cleared, true);
  assert.equal(dom.replacements.length, 1);
  const callbackUrl = dom.replacements[0];
  assert(callbackUrl.length <= MAX_CALLBACK_URL);
  assert(!callbackUrl.includes('MOCK_ACCESS_SECRET') && !callbackUrl.includes('MOCK_REFRESH_SECRET'));
  const callback = new URL(callbackUrl);
  assert.equal(callback.protocol, 'yaman:');
  assert.equal(callback.hostname, 'auth');
  assert.equal(callback.pathname, '/callback');
  assert.deepEqual([...callback.searchParams.keys()].sort(), ['payload', 'state']);
  assert.equal(callback.searchParams.get('state'), state);
  const envelope = JSON.parse(new TextDecoder().decode(un64(callback.searchParams.get('payload'))));
  const rawKey = await webcrypto.subtle.decrypt({ name: 'RSA-OAEP' }, rsa.privateKey, un64(envelope.ek));
  const aes = await webcrypto.subtle.importKey('raw', rawKey, 'AES-GCM', false, ['decrypt']);
  const plaintext = await webcrypto.subtle.decrypt({ name: 'AES-GCM', iv: un64(envelope.iv) }, aes, un64(envelope.ct));
  assert.deepEqual(JSON.parse(new TextDecoder().decode(plaintext)), {
    state, user_id: 'mock-user-id', access_token: 'MOCK_ACCESS_SECRET', refresh_token: 'MOCK_REFRESH_SECRET',
  });
});

test('rejects invalid method/path/query multiplicity and parameter bounds', async () => {
  const { handler, pub } = await fixture();
  const state = b64(webcrypto.getRandomValues(new Uint8Array(32)));
  const cases = [
    [request(`https://edge.example/browser-yaman-auth?state=${state}&pub=${pub}`, 'POST'), 404],
    [request(`https://edge.example/browser-yaman-auth/?state=${state}&pub=${pub}`), 404],
    [request(`https://edge.example/browser-yaman-auth?state=${state}&state=${state}&pub=${pub}`), 400],
    [request(`https://edge.example/browser-yaman-auth?state=${state}&pub=${pub}&pub=${pub}`), 400],
    [request(`https://edge.example/browser-yaman-auth?state=${'a'.repeat(39)}&pub=${pub}`), 400],
    [request(`https://edge.example/browser-yaman-auth?state=${'a'.repeat(51)}&pub=${pub}`), 400],
    [request(`https://edge.example/browser-yaman-auth?state=${state}&pub=${'a'.repeat(299)}`), 400],
    [request(`https://edge.example/browser-yaman-auth?state=${state}&pub=${'a'.repeat(1001)}`), 400],
  ];
  for (const [req, status] of cases) assert.equal((await handler(req)).status, status);
  for (const [stateLength, pubLength] of [[40, 300], [50, 1000]]) {
    const boundaryResponse = await handler(request(`https://edge.example/browser-yaman-auth?state=${'s'.repeat(stateLength)}&pub=${'p'.repeat(pubLength)}`));
    assert.equal(boundaryResponse.status, 200);
  }
  const tooLong = await handler(request(`https://edge.example/browser-yaman-auth?${'x'.repeat(MAX_REQUEST_URL)}`));
  assert.equal(tooLong.status, 414);
});
