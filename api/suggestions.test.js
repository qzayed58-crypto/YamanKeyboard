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

test('filters accept dictionary words only and keep known personal names local', () => {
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
  assert.equal(handler.validWord('may', 'en'), false);
  assert.equal(handler.validWord('محمد', 'ar'), false);
  assert.equal(handler.validWord('احمد', 'ar'), false);
  assert.equal(handler.isPersonalName('أحمد', 'ar'), true);
});

test('Arabic accepts Arabic letters only and rejects email, digits, symbols and English', () => {
  assert.equal(handler.validWord('أهلا', 'ar'), true);
  assert.equal(handler.validWord('مَرْحَبًا', 'ar'), true);
  assert.equal(handler.validWord('عربي2', 'ar'), false);
  assert.equal(handler.validWord('user@example.com', 'ar'), false);
  assert.equal(handler.validWord('أهلا!', 'ar'), false);
  assert.equal(handler.validWord('hello', 'ar'), false);
});

test('English context has no word-count cap and Arabic context is limited to ten words', () => {
  assert.equal(handler.validContext('thank you', 'en'), true);
  assert.equal(handler.validContext('thank  you', 'en'), false);
  assert.equal(handler.validContext('thank you now', 'en'), true);
  assert.equal(handler.validContext(Array(100).fill('thank').join(' '), 'en'), true);
  assert.equal(handler.validContext('hello, you', 'en'), false);
  assert.equal(handler.validContext('أريد أن', 'ar'), true);
  assert.equal(handler.validContext(Array(10).fill('أريد').join(' '), 'ar'), true);
  assert.equal(handler.validContext(Array(11).fill('أريد').join(' '), 'ar'), false);
  assert.equal(handler.validContext('أنا محمد', 'ar'), false);
});

test('emoji trigger contexts allow short lowercase prefixes of common English words only', () => {
  assert.equal(handler.validEmojiContext('ha', 'en', 'trigger'), true);
  assert.equal(handler.validEmojiContext('zz', 'en', 'trigger'), false);
  assert.equal(handler.validEmojiContext('Ha', 'en', 'trigger'), false);
  assert.equal(handler.validEmojiContext('h', 'en', 'trigger'), false);
  assert.equal(handler.validEmojiContext('مض', 'ar', 'trigger'), true);
  assert.equal(handler.validEmojiContext('thank you', 'en', 'next'), true);
  assert.equal(handler.validEmojiContext('name@example.com', 'en', 'trigger'), false);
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
  assert.equal(handler.normalizeItems('en', [{ context: 'thank you now', next: 'world', count: 1 }]).size, 1);
  assert.equal(handler.normalizeItems('ar', [{ context: Array(11).fill('أريد').join(' '), next: 'مرحبا', count: 1 }]), null);
});

test('emoji tokens must be one catalog emoji; plain numbers, email, and unrelated symbols are rejected', () => {
  for (const emoji of ['😂', '🤣', '❤️', '🇸🇦', '👨‍👩‍👧‍👦', '1️⃣', '#️⃣']) assert.equal(handler.validEmoji(emoji), true, emoji);
  for (const invalid of ['123', '1', '@😂', '😂😂', '∑', 'hello', '😂!']) assert.equal(handler.validEmoji(invalid), false, invalid);
});

test('emoji contributions aggregate repeated cue-to-emoji counts and reject unsafe cues and tokens', () => {
  const grouped = handler.normalizeEmojiItems('ar', 'trigger', [
    { context: 'هه', emoji: '😂', count: 2 },
    { context: 'هه', emoji: '😂', count: 3 },
  ]);
  assert.equal(grouped.get('هه').get('😂'), 5);
  assert.equal(handler.normalizeEmojiItems('en', 'trigger', [{ context: 'ha', emoji: '😂', count: 1 }]).get('ha').get('😂'), 1);
  assert.equal(handler.normalizeEmojiItems('en', 'trigger', [{ context: 'zz', emoji: '😂', count: 1 }]), null);
  assert.equal(handler.normalizeEmojiItems('ar', 'trigger', [{ context: 'هه2', emoji: '😂', count: 1 }]), null);
  assert.equal(handler.normalizeEmojiItems('en', 'next', [{ context: 'john', emoji: '😂', count: 1 }]), null);
  assert.equal(handler.normalizeEmojiItems('en', 'next', [{ context: 'funny', emoji: '∑', count: 1 }]), null);
  assert.equal(handler.normalizeEmojiItems('en', 'other', [{ context: 'funny', emoji: '😂', count: 1 }]), null);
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
  assert.deepEqual(stored, {
    schemaVersion: 2, language: 'en', context: 'hello', nextWords: { world: 2 }, emojiSuggestions: {}, nextEmojis: {},
  });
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

test('transport byte limit rejects oversized payloads without making an outbound request', async () => {
  const res = makeRes();
  let outgoing = false;
  const context = Array(4000).fill('thank').join(' ');
  await handler(request({ action: 'contribute', language: 'en', items: [{ context, next: 'world', count: 1 }] }), res, {
    env: { GITHUB_SUGGESTIONS_TOKEN: 'test-token' },
    fetchImpl: async () => { outgoing = true; throw new Error('must not run'); },
  });
  assert.equal(res.statusCode, 413);
  assert.deepEqual(JSON.parse(res.body), { error: 'payload_too_large' });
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

test('emoji lookup exposes only aggregate emoji associations at the public threshold', async () => {
  const context = 'مضحك';
  const path = handler.contextPath('ar', context);
  const res = makeRes();
  const fakeFetch = async (url) => {
    if (url.endsWith('/git/ref/heads/context-stats')) return response(200, { object: { sha: 'head-sha' } });
    if (url.includes(`/contents/${path}?ref=context-stats`)) {
      const doc = {
        schemaVersion: 2, language: 'ar', context, nextWords: {},
        emojiSuggestions: { '😂': 5 }, nextEmojis: { '😂': 4, '🤣': 2, '∑': 8 },
      };
      return response(200, { encoding: 'base64', content: Buffer.from(JSON.stringify(doc)).toString('base64') });
    }
    throw new Error(`Unexpected GitHub API request ${url}`);
  };
  await handler(request({ action: 'lookup_emoji', language: 'ar', mode: 'next', context }), res, {
    env: { GITHUB_SUGGESTIONS_TOKEN: 'test-token' }, fetchImpl: fakeFetch,
  });
  assert.equal(res.statusCode, 200);
  assert.deepEqual(JSON.parse(res.body), { suggestions: [{ emoji: '😂', count: 4 }] });
});

test('emoji lookup accepts a safe English trigger prefix and returns an empty list before any shared counts exist', async () => {
  const context = 'ha';
  const path = handler.contextPath('en', context);
  const res = makeRes();
  const fakeFetch = async (url) => {
    if (url.endsWith('/git/ref/heads/context-stats')) return response(200, { object: { sha: 'head-sha' } });
    if (url.includes(`/contents/${path}?ref=context-stats`)) return response(404, { message: 'Not Found' });
    throw new Error(`Unexpected GitHub API request ${url}`);
  };
  await handler(request({ action: 'lookup_emoji', language: 'en', mode: 'trigger', context }), res, {
    env: { GITHUB_SUGGESTIONS_TOKEN: 'test-token' }, fetchImpl: fakeFetch,
  });
  assert.equal(res.statusCode, 200);
  assert.deepEqual(JSON.parse(res.body), { suggestions: [] });
});

test('emoji contribution writes aggregate counts into the same hashed context file', async () => {
  const req = request({ action: 'contribute_emoji', language: 'ar', mode: 'trigger', items: [{ context: 'هه', emoji: '😂', count: 2 }] });
  const res = makeRes();
  const calls = [];
  const fakeFetch = async (url, options = {}) => {
    const method = options.method || 'GET';
    calls.push({ url, method, body: options.body ? JSON.parse(options.body) : null });
    if (url.endsWith('/git/ref/heads/context-stats')) return response(200, { object: { sha: 'head-sha' } });
    if (url.endsWith('/git/commits/head-sha')) return response(200, { tree: { sha: 'base-tree' } });
    if (url.includes('/contents/community/context-stats/ar/') && url.endsWith('?ref=context-stats')) return response(404, { message: 'Not Found' });
    if (url.endsWith('/git/blobs')) return response(201, { sha: 'blob-sha' });
    if (url.endsWith('/git/trees')) return response(201, { sha: 'tree-sha' });
    if (url.endsWith('/git/commits')) return response(201, { sha: 'new-commit-sha' });
    if (url.endsWith('/git/refs/heads/context-stats') && method === 'PATCH') return response(200, { ref: 'refs/heads/context-stats' });
    throw new Error(`Unexpected request ${method} ${url}`);
  };
  await handler(req, res, { env: { GITHUB_SUGGESTIONS_TOKEN: 'test-token' }, fetchImpl: fakeFetch });
  assert.equal(res.statusCode, 200);
  assert.deepEqual(JSON.parse(res.body), { accepted: 1 });
  const blobCall = calls.find((call) => call.method === 'POST' && call.url.endsWith('/git/blobs'));
  assert.match(blobCall.body.content, /"emojiSuggestions":\{"😂":2\}/);
  const stored = JSON.parse(blobCall.body.content);
  assert.equal(stored.nextEmojis && Object.keys(stored.nextEmojis).length, 0);
  assert.equal(stored.nextWords && Object.keys(stored.nextWords).length, 0);
  assert.ok(calls.some((call) => call.method === 'POST' && call.url.endsWith('/git/trees') && call.body.tree.length === 1));
});

test('emoji updates preserve previously stored word counts while upgrading schema version', async () => {
  const context = 'funny';
  const path = handler.contextPath('en', context);
  const req = request({ action: 'contribute_emoji', language: 'en', mode: 'next', items: [{ context, emoji: '😂', count: 1 }] });
  const res = makeRes();
  const calls = [];
  const existing = { schemaVersion: 1, language: 'en', context, nextWords: { joke: 9 } };
  const fakeFetch = async (url, options = {}) => {
    const method = options.method || 'GET';
    calls.push({ url, method, body: options.body ? JSON.parse(options.body) : null });
    if (url.endsWith('/git/ref/heads/context-stats')) return response(200, { object: { sha: 'head-sha' } });
    if (url.endsWith('/git/commits/head-sha')) return response(200, { tree: { sha: 'base-tree' } });
    if (url.includes(`/contents/${path}?ref=context-stats`)) {
      return response(200, { encoding: 'base64', content: Buffer.from(JSON.stringify(existing)).toString('base64') });
    }
    if (url.endsWith('/git/blobs')) return response(201, { sha: 'blob-sha' });
    if (url.endsWith('/git/trees')) return response(201, { sha: 'tree-sha' });
    if (url.endsWith('/git/commits')) return response(201, { sha: 'new-commit-sha' });
    if (url.endsWith('/git/refs/heads/context-stats') && method === 'PATCH') return response(200, { ref: 'refs/heads/context-stats' });
    throw new Error(`Unexpected request ${method} ${url}`);
  };
  await handler(req, res, { env: { GITHUB_SUGGESTIONS_TOKEN: 'test-token' }, fetchImpl: fakeFetch });
  assert.equal(res.statusCode, 200);
  const blobCall = calls.find((call) => call.method === 'POST' && call.url.endsWith('/git/blobs'));
  assert.deepEqual(JSON.parse(blobCall.body.content), {
    schemaVersion: 2, language: 'en', context, nextWords: { joke: 9 }, emojiSuggestions: {}, nextEmojis: { '😂': 1 },
  });
});
