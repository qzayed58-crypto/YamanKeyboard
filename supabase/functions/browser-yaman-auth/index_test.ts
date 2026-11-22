import { assertEquals, assert } from "https://deno.land/std@0.224.0/assert/mod.ts";

const enc = new TextEncoder();
const b64 = (b: Uint8Array) => btoa(String.fromCharCode(...b)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
const un64 = (s: string) => Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((s.length + 3) % 4)), c => c.charCodeAt(0));

Deno.test("browser handoff hybrid envelope round-trips and callback carries only state+ciphertext", async () => {
  const pair = await crypto.subtle.generateKey({ name: "RSA-OAEP", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-1" }, true, ["encrypt", "decrypt"]);
  const state = b64(crypto.getRandomValues(new Uint8Array(32)));
  const raw = crypto.getRandomValues(new Uint8Array(32));
  const aes = await crypto.subtle.importKey("raw", raw, "AES-GCM", false, ["encrypt"]);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const plaintext = enc.encode(JSON.stringify({ state, user_id: "test-user-id", access_token: "test-access-token", refresh_token: "test-refresh-token" }));
  const ct = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, aes, plaintext));
  const ek = new Uint8Array(await crypto.subtle.encrypt({ name: "RSA-OAEP" }, pair.publicKey, raw));
  const payload = b64(enc.encode(JSON.stringify({ ek: b64(ek), iv: b64(iv), ct: b64(ct) })));
  const envelope = JSON.parse(new TextDecoder().decode(un64(payload)));
  const decryptedKey = await crypto.subtle.decrypt({ name: "RSA-OAEP" }, pair.privateKey, un64(envelope.ek));
  const decryptAes = await crypto.subtle.importKey("raw", decryptedKey, "AES-GCM", false, ["decrypt"]);
  const recovered = JSON.parse(new TextDecoder().decode(await crypto.subtle.decrypt({ name: "AES-GCM", iv: un64(envelope.iv) }, decryptAes, un64(envelope.ct))));
  assertEquals(recovered.state, state);
  assertEquals(recovered.user_id, "test-user-id");
  assertEquals(recovered.access_token, "test-access-token");
  assertEquals(recovered.refresh_token, "test-refresh-token");
  const callback = new URL(`yaman://auth/callback?state=${encodeURIComponent(state)}&payload=${encodeURIComponent(payload)}`);
  assertEquals(callback.protocol, "yaman:");
  assertEquals(callback.hostname, "auth");
  assertEquals(callback.pathname, "/callback");
  assertEquals([...callback.searchParams.keys()].sort(), ["payload", "state"]);
  assert(!callback.href.includes("test-access-token"));
  assert(callback.href.length <= 25000);
});

Deno.test("hybrid envelope detects payload tampering", async () => {
  const pair = await crypto.subtle.generateKey({ name: "RSA-OAEP", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-1" }, true, ["encrypt", "decrypt"]);
  const key = crypto.getRandomValues(new Uint8Array(32)), iv = crypto.getRandomValues(new Uint8Array(12));
  const aes = await crypto.subtle.importKey("raw", key, "AES-GCM", false, ["encrypt"]);
  const ct = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, aes, enc.encode("session")));
  ct[0] ^= 0x01;
  const decryptAes = await crypto.subtle.importKey("raw", key, "AES-GCM", false, ["decrypt"]);
  let rejected = false;
  try { await crypto.subtle.decrypt({ name: "AES-GCM", iv }, decryptAes, ct); } catch { rejected = true; }
  assert(rejected);
});
