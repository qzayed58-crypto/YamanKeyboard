'use strict';

const crypto = require('node:crypto');
const COMMON_ENGLISH_WORDS = new Set(require('../app/src/main/assets/community_english_words.json'));

const OWNER = 'qzayed58-crypto';
const REPO = 'YamanKeyboard';
const DATA_BRANCH = 'context-stats';
const MAX_BODY_BYTES = 16 * 1024;
const MAX_ITEMS = 64;
const MAX_CONTEXTS_PER_BATCH = 12;
const MAX_INCREMENT = 100;
const MAX_FOLLOWERS_PER_CONTEXT = 64;
const MIN_PUBLIC_COUNT = 3;
const WRITE_COOLDOWN_MS = 30_000;
const LOOKUP_CACHE_TTL_MS = 5 * 60_000;
const LOOKUP_CACHE_MAX = 1000;
const lookupCache = new Map();
const API_ROOT = `https://api.github.com/repos/${OWNER}/${REPO}`;

class GitHubError extends Error {
  constructor(status) {
    super('GitHub API request failed');
    this.status = status;
  }
}

function normalizedWord(word, language) {
  const value = word.normalize('NFKC');
  if (language === 'en') return value.toLowerCase();
  return value.replace(/[\u064B-\u065F\u0670\u06D6-\u06ED]/g, '');
}

function validWord(word, language) {
  if (typeof word !== 'string' || word.length > 64 || word.length === 0) return false;
  if (language === 'en') {
    return /^[a-z]{1,24}$/.test(word) && COMMON_ENGLISH_WORDS.has(word);
  }
  if (language !== 'ar') return false;
  // Arabic letters and combining marks only: no digits, email characters, punctuation, or symbols.
  return /^[\u0621-\u063A\u0641-\u064A\u066E-\u06D3\u06FA-\u06FC\u0750-\u077F\u08A0-\u08FF][\u0621-\u063A\u0641-\u064A\u066E-\u06D3\u06FA-\u06FC\u0750-\u077F\u08A0-\u08FF\u064B-\u065F\u0670\u06D6-\u06ED]*$/u.test(word) &&
      Array.from(word).length <= 32;
}

function validContext(context, language) {
  if (typeof context !== 'string' || context.length > 130 || context !== context.trim()) return false;
  const words = context.split(' ');
  return words.length >= 1 && words.length <= 2 && words.every((word) => validWord(word, language));
}

function normalizeContext(context, language) {
  return context.split(' ').map((word) => normalizedWord(word, language)).join(' ');
}

function validCount(count) {
  return Number.isSafeInteger(count) && count >= 1 && count <= MAX_INCREMENT;
}

function contextPath(language, context) {
  const digest = crypto.createHash('sha256').update(context, 'utf8').digest('hex');
  return `community/context-stats/${language}/${digest.slice(0, 2)}/${digest}.json`;
}

function jsonResponse(res, status, payload) {
  res.statusCode = status;
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Cache-Control', 'no-store, max-age=0');
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('Referrer-Policy', 'no-referrer');
  res.end(JSON.stringify(payload));
}

async function readRequestBody(req) {
  if (req.body !== undefined && req.body !== null) {
    const body = typeof req.body === 'string' || Buffer.isBuffer(req.body)
      ? JSON.parse(req.body.toString())
      : req.body;
    if (!body || typeof body !== 'object' || Array.isArray(body)) throw new Error('invalid');
    if (Buffer.byteLength(JSON.stringify(body), 'utf8') > MAX_BODY_BYTES) throw new Error('large');
    return body;
  }

  const chunks = [];
  let bytes = 0;
  for await (const chunk of req) {
    bytes += chunk.length;
    if (bytes > MAX_BODY_BYTES) throw new Error('large');
    chunks.push(chunk);
  }
  const body = JSON.parse(Buffer.concat(chunks).toString('utf8'));
  if (!body || typeof body !== 'object' || Array.isArray(body)) throw new Error('invalid');
  return body;
}

async function githubRequest(token, route, options = {}, fetchImpl = globalThis.fetch) {
  const response = await fetchImpl(`${API_ROOT}/${route}`, {
    ...options,
    headers: {
      Accept: 'application/vnd.github+json',
      Authorization: `Bearer ${token}`,
      'X-GitHub-Api-Version': '2022-11-28',
      'User-Agent': 'YamanKeyboard-ContextStats',
      ...(options.headers || {}),
    },
  });
  const text = await response.text();
  let data = null;
  if (text) {
    try { data = JSON.parse(text); } catch { data = null; }
  }
  if (!response.ok) throw new GitHubError(response.status);
  return data;
}

async function getDataBranchHead(token, fetchImpl) {
  try {
    const ref = await githubRequest(token, `git/ref/heads/${DATA_BRANCH}`, {}, fetchImpl);
    return ref.object.sha;
  } catch (error) {
    if (!(error instanceof GitHubError) || error.status !== 404) throw error;
  }

  const mainRef = await githubRequest(token, 'git/ref/heads/main', {}, fetchImpl);
  try {
    await githubRequest(token, 'git/refs', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ ref: `refs/heads/${DATA_BRANCH}`, sha: mainRef.object.sha }),
    }, fetchImpl);
    return mainRef.object.sha;
  } catch (error) {
    // Another invocation may have initialized the data branch in parallel.
    if (!(error instanceof GitHubError) || ![409, 422].includes(error.status)) throw error;
    const ref = await githubRequest(token, `git/ref/heads/${DATA_BRANCH}`, {}, fetchImpl);
    return ref.object.sha;
  }
}

async function readContextDocument(token, path, fetchImpl) {
  try {
    const file = await githubRequest(token, `contents/${path}?ref=${encodeURIComponent(DATA_BRANCH)}`, {}, fetchImpl);
    if (file.encoding !== 'base64' || typeof file.content !== 'string') throw new Error('invalid stored file');
    const document = JSON.parse(Buffer.from(file.content.replace(/\n/g, ''), 'base64').toString('utf8'));
    if (!document || document.schemaVersion !== 1 || !['ar', 'en'].includes(document.language) || !document.nextWords || typeof document.nextWords !== 'object') {
      throw new Error('invalid stored file');
    }
    return document;
  } catch (error) {
    if (error instanceof GitHubError && error.status === 404) return null;
    throw error;
  }
}

function normalizeItems(language, items) {
  if (!Array.isArray(items) || items.length < 1 || items.length > MAX_ITEMS) return null;
  const grouped = new Map();
  for (const item of items) {
    if (!item || typeof item !== 'object' || !validContext(item.context, language) || !validWord(item.next, language) || !validCount(item.count)) return null;
    const context = normalizeContext(item.context, language);
    const next = normalizedWord(item.next, language);
    const followers = grouped.get(context) || new Map();
    followers.set(next, Math.min(MAX_INCREMENT * MAX_ITEMS, (followers.get(next) || 0) + item.count));
    grouped.set(context, followers);
    if (grouped.size > MAX_CONTEXTS_PER_BATCH) return null;
  }
  return grouped;
}

async function createAggregateCommit(token, language, grouped, fetchImpl) {
  // One Git commit contains every updated context file in this batch (atomic, no raw-event files).
  for (let attempt = 0; attempt < 4; attempt += 1) {
    const headSha = await getDataBranchHead(token, fetchImpl);
    const headCommit = await githubRequest(token, `git/commits/${headSha}`, {}, fetchImpl);
    const latestMessage = headCommit.message || headCommit.commit?.message || '';
    const latestDate = Date.parse(headCommit.commit?.committer?.date || '');
    if (latestMessage.startsWith('Aggregate contextual suggestion counts') && Number.isFinite(latestDate) &&
        Date.now() - latestDate < WRITE_COOLDOWN_MS) throw new GitHubError(429);
    const treeEntries = [];

    for (const [context, increments] of grouped) {
      const path = contextPath(language, context);
      const oldDoc = await readContextDocument(token, path, fetchImpl);
      const nextWords = oldDoc && oldDoc.language === language && oldDoc.context === context
        ? { ...oldDoc.nextWords }
        : {};
      for (const [word, amount] of increments) {
        const oldCount = Number.isSafeInteger(nextWords[word]) ? nextWords[word] : 0;
        nextWords[word] = Math.min(1_000_000, oldCount + amount);
      }
      const ranked = Object.entries(nextWords)
        .filter(([word, count]) => validWord(word, language) && Number.isSafeInteger(count) && count > 0)
        .sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]))
        .slice(0, MAX_FOLLOWERS_PER_CONTEXT);
      const document = JSON.stringify({
        schemaVersion: 1,
        language,
        context,
        nextWords: Object.fromEntries(ranked),
      });
      const blob = await githubRequest(token, 'git/blobs', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ content: document, encoding: 'utf-8' }),
      }, fetchImpl);
      treeEntries.push({ path, mode: '100644', type: 'blob', sha: blob.sha });
    }

    const tree = await githubRequest(token, 'git/trees', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ base_tree: headCommit.tree.sha, tree: treeEntries }),
    }, fetchImpl);
    const commit = await githubRequest(token, 'git/commits', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        message: 'Aggregate contextual suggestion counts',
        tree: tree.sha,
        parents: [headSha],
      }),
    }, fetchImpl);

    try {
      await githubRequest(token, `git/refs/heads/${DATA_BRANCH}`, {
        method: 'PATCH',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ sha: commit.sha, force: false }),
      }, fetchImpl);
      return;
    } catch (error) {
      if (!(error instanceof GitHubError) || ![409, 422].includes(error.status) || attempt === 3) throw error;
      await new Promise((resolve) => setTimeout(resolve, 100 * (attempt + 1)));
    }
  }
}

async function lookup(token, language, context, fetchImpl) {
  const normalized = normalizeContext(context, language);
  const path = contextPath(language, normalized);
  const cached = lookupCache.get(path);
  if (cached && Date.now() - cached.at < LOOKUP_CACHE_TTL_MS) return cached.suggestions;
  let head;
  try {
    head = await githubRequest(token, `git/ref/heads/${DATA_BRANCH}`, {}, fetchImpl);
  } catch (error) {
    if (error instanceof GitHubError && error.status === 404) {
      lookupCache.set(path, { at: Date.now(), suggestions: [] });
      while (lookupCache.size > LOOKUP_CACHE_MAX) lookupCache.delete(lookupCache.keys().next().value);
      return [];
    }
    throw error;
  }
  const document = await readContextDocument(token, path, fetchImpl);
  if (!document || document.language !== language || document.context !== normalized) {
    lookupCache.set(path, { at: Date.now(), suggestions: [] });
    while (lookupCache.size > LOOKUP_CACHE_MAX) lookupCache.delete(lookupCache.keys().next().value);
    return [];
  }
  const suggestions = Object.entries(document.nextWords)
    .filter(([word, count]) => validWord(word, language) && Number.isSafeInteger(count) && count >= MIN_PUBLIC_COUNT)
    .sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]))
    .slice(0, 8)
    .map(([word, count]) => ({ word, count }));
  lookupCache.set(path, { at: Date.now(), suggestions });
  while (lookupCache.size > LOOKUP_CACHE_MAX) lookupCache.delete(lookupCache.keys().next().value);
  return suggestions;
}

async function handler(req, res, dependencies = {}) {
  const token = (dependencies.env || process.env).GITHUB_SUGGESTIONS_TOKEN;
  const fetchImpl = dependencies.fetchImpl || globalThis.fetch;

  if (req.method !== 'POST') {
    res.setHeader('Allow', 'POST');
    return jsonResponse(res, 405, { error: 'method_not_allowed' });
  }
  if (token === undefined || token === '') return jsonResponse(res, 503, { error: 'service_unavailable' });
  const contentType = String((req.headers || {})['content-type'] || '').toLowerCase();
  if (!contentType.includes('application/json')) return jsonResponse(res, 415, { error: 'unsupported_media_type' });

  let body;
  try { body = await readRequestBody(req); }
  catch (error) {
    return jsonResponse(res, error.message === 'large' ? 413 : 400, { error: error.message === 'large' ? 'payload_too_large' : 'invalid_json' });
  }

  const language = body.language;
  if (!['ar', 'en'].includes(language)) return jsonResponse(res, 400, { error: 'invalid_request' });
  if (body.action === 'lookup') {
    if (!validContext(body.context, language)) return jsonResponse(res, 400, { error: 'invalid_request' });
    try {
      const suggestions = await lookup(token, language, body.context, fetchImpl);
      return jsonResponse(res, 200, { suggestions });
    } catch {
      return jsonResponse(res, 503, { error: 'service_unavailable' });
    }
  }
  if (body.action === 'contribute') {
    const grouped = normalizeItems(language, body.items);
    if (!grouped) return jsonResponse(res, 400, { error: 'invalid_request' });
    try {
      await createAggregateCommit(token, language, grouped, fetchImpl);
      return jsonResponse(res, 200, { accepted: Array.from(grouped.values()).reduce((sum, words) => sum + words.size, 0) });
    } catch (error) {
      if (error instanceof GitHubError && error.status === 429) {
        res.setHeader('Retry-After', '30');
        return jsonResponse(res, 429, { error: 'rate_limited' });
      }
      return jsonResponse(res, 503, { error: 'service_unavailable' });
    }
  }
  return jsonResponse(res, 400, { error: 'invalid_request' });
}

module.exports = handler;
module.exports.validWord = validWord;
module.exports.validContext = validContext;
module.exports.normalizeContext = normalizeContext;
module.exports.normalizeItems = normalizeItems;
module.exports.contextPath = contextPath;
module.exports.MIN_PUBLIC_COUNT = MIN_PUBLIC_COUNT;
