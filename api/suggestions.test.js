'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const handler = require('./suggestions');

function response(status, data) {
  return {
    ok: status >= 200 && status < 300,
    status,
    async text() { return data === null ? '' : JSON.stringify(data); },
  };
}

function makeRes() {
  return {
    headers: {},
    statusCode: 200,
    body: '',
    setHeader(key, value) { this.headers[key] = value; },
    end(value) { this.body = value; },
  };
}

function request(body) {
  return { method: 'POST', headers: { 'content-type': 'application/json' }, body };
}

test('filters reject email-like strings, digits, symbols, uppercase English and non-common English words', () => {
  assert.equal(handler.validWord('hello', 'en'), true);
  assert.equal(handler.validWord('Hello', 'en'), false);
  assert.equal(handler.validWord('theremin', 'en'), false);
  assert.equal(handler.validWord('john', 'en'), false);
  assert.equal(handler.validWord('london', 'en'), false);
  for (const properName of ['bruce', 'kate', 'maria', 'peter', 'seattle', 'disney']) {
    assert.equal(handler.validWord(properName, 'en'), false);
  }
  assert.equal(handler.validWord('hello2', 'en'), false);
  assert.equal(handler.validWord('name@example.com', 'en'), false);
  assert.equal(handler.validWord('hello!', 'en'), false);
  assert.equal(handler.validWord('عربي', 'en'), false);
});

test('Arabic accepts Arabic letters only and rejects email, digits, symbols and English', () => {
  assert.equal(handler.validWord('أهلا', 'ar'), true);
  assert.equal(handler.validWord('مَرْحَبًا', 'ar'), true);
  assert.equal(handler.validWord('عربي2', 'ar'), false);
  assert.equal(handler.validWord('user@example.com', 'ar'), false);
  assert.equal(handler.validWord('أهلا!', 'ar'), false);
  assert.equal(handler.validWord('hello', 'ar'), false);
});

test('contexts contain only one or two plain words with no embedded punctuation', () => {
  assert.equal(handler.validContext('thank you', 'en'), true);
  assert.equal(handler.validContext('thank  you', 'en'), false);
  assert.equal(handler.validContext('thank you now', 'en'), false);
  assert.equal(handler.validContext('hello, you', 'en'), false);
  assert.equal(handler.validContext('أريد أن', 'ar'), true);
});

test('contribution payload groups normalized pairs and enforces batch limits', () => {
  const grouped = handler.normalizeItems('en', [
    { context: 'hello', next: 'world', count: 2 },
    { context: 'hello', next: 'world', count: 3 },
    { context: 'hello world', next: 'today', count: 1 },
  ]);
  assert.equal(grouped.get('hello').get('world'), 5);
  assert.equal(grouped.get('hello world').get('today'), 1);
  assert.equal(handler.normalizeItems('en', [{ context: 'hello', next: 'secret123', count: 1 }]), null);
  assert.equal(handler.normalizeItems('en', [{ context: 'Hello', next: 'world', count: 1 }]), null);
});

test('lookup reveals only aggregated common suggestions above the threshold', async () => {
  const req = request({ action: 'lookup', language: 'en', context: 'hello' });
  const res = makeRes();
  const path = handler.contextPath('en', 'hello');
  const fakeFetch = async (url) => {
    if (url.endsWith('/git/ref/heads/context-stats')) return response(200, { object: { sha: 'head-sha' } });
    if (url.includes(`/contents/${path}?ref=context-stats`)) {
      const doc = { schemaVersion: 1, language: 'en', context: 'hello', nextWords: { world: 5, the: 2 } };
      return response(200, { encoding: 'base64', content: Buffer.from(JSON.stringify(doc)).toString('base64') });
    }
    throw new Error('Unexpected GitHub API request');
  };
  await handler(req, res, { env: { GITHUB_SUGGESTIONS_TOKEN: 'test-token' }, fetchImpl: fakeFetch });
  assert.equal(res.statusCode, 200);
  assert.equal(res.headers['Cache-Control'], 'no-store, max-age=0');
  assert.deepEqual(JSON.parse(res.body), { suggestions: [{ word: 'world', count: 5 }] });
});

test('contribution writes an atomic aggregate-only commit on the context-stats branch', async () => {
  const req = request({
    action: 'contribute',
    language: 'en',
    items: [{ context: 'hello', next: 'world', count: 2 }],
  });
  const res = makeRes();
  const calls = [];
  const fakeFetch = async (url, options = {}) => {
    const method = options.method || 'GET';
    calls.push({ url, method, body: options.body ? JSON.parse(options.body) : null });
    if (url.endsWith('/git/ref/heads/context-stats')) return response(200, { object: { sha: 'head-sha' } });
    if (url.endsWith('/git/commits/head-sha')) return response(200, { tree: { sha: 'base-tree' } });
    if (url.includes('/contents/community/context-stats/en/') && url.endsWith('?ref=context-stats')) return response(404, { message: 'Not Found' });
    if (url.endsWith('/git/blobs')) return response(201, { sha: 'blob-sha' });
    if (url.endsWith('/git/trees')) return response(201, { sha: 'tree-sha' });
    if (url.endsWith('/git/commits')) return response(201, { sha: 'new-commit-sha' });
    if (url.endsWith('/git/refs/heads/context-stats') && method === 'PATCH') return response(200, { ref: 'refs/heads/context-stats' });
    throw new Error(`Unexpected request ${method} ${url}`);
  };
  await handler(req, res, { env: { GITHUB_SUGGESTIONS_TOKEN: 'test-token' }, fetchImpl: fakeFetch });
  assert.equal(res.statusCode, 200);
  assert.deepEqual(JSON.parse(res.body), { accepted: 1 });
  assert.ok(calls.some((call) => call.method === 'PATCH' && call.url.endsWith('/git/refs/heads/context-stats')));
  assert.ok(calls.some((call) => call.method === 'POST' && call.url.endsWith('/git/trees') && call.body.tree.length === 1));
  const blobCall = calls.find((call) => call.method === 'POST' && call.url.endsWith('/git/blobs'));
  const stored = JSON.parse(blobCall.body.content);
  assert.deepEqual(stored, { schemaVersion: 1, language: 'en', context: 'hello', nextWords: { world: 2 } });
  assert.equal(calls.some((call) => call.url.includes('main/contents') || call.url.includes('context-stats/batches')), false);
});

test('missing server token fails closed and never makes an outbound request', async () => {
  const res = makeRes();
  let outgoing = false;
  await handler(request({ action: 'lookup', language: 'ar', context: 'أريد' }), res, {
    env: {}, fetchImpl: async () => { outgoing = true; throw new Error('must not run'); },
  });
  assert.equal(res.statusCode, 503);
  assert.equal(outgoing, false);
});

test('global write cooldown returns 429 before creating another GitHub commit', async () => {
  const req = request({ action: 'contribute', language: 'en', items: [{ context: 'hello', next: 'world', count: 1 }] });
  const res = makeRes();
  const recent = new Date(Date.now() - 1000).toISOString();
  const fakeFetch = async (url, options = {}) => {
    if (url.endsWith('/git/ref/heads/context-stats')) return response(200, { object: { sha: 'head-sha' } });
    if (url.endsWith('/git/commits/head-sha')) return response(200, {
      message: 'Aggregate contextual suggestion counts',
      commit: { committer: { date: recent } },
      tree: { sha: 'base-tree' },
    });
    throw new Error(`Unexpected request ${options.method || 'GET'} ${url}`);
  };
  await handler(req, res, { env: { GITHUB_SUGGESTIONS_TOKEN: 'test-token' }, fetchImpl: fakeFetch });
  assert.equal(res.statusCode, 429);
  assert.equal(res.headers['Retry-After'], '30');
  assert.deepEqual(JSON.parse(res.body), { error: 'rate_limited' });
});
