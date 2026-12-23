import test from "node:test";
import assert from "node:assert/strict";
import worker from "./worker.mjs";

const payload = { feature: "coach", reason: "Unsafe advice" };
const post = data => {
  const body = JSON.stringify(data);
  return new Request("https://example.org/reports", {method:"POST", body,
    headers:{"Content-Type":"application/json", "Content-Length":String(Buffer.byteLength(body))}});
};
const writes = [];
const env = {
  LIMITER: {limit: async () => ({success:true})},
  REPORTS: {put: async (...args) => { writes.push(args); }}
};

test("accept categories only and expire them", async () => {
  const response = await worker.fetch(post(payload), env);
  assert.equal(response.status, 201);
  assert.equal((await response.json()).accepted, true);
  assert.deepEqual(JSON.parse(writes[0][1]), payload);
  assert.equal(writes[0][2].expirationTtl, 2592000);
});
test("reject free text, oversized requests and extra fields", async () => {
  const n = writes.length;
  for (const data of [{ ...payload, prompt:"private" }, {...payload, reason:"custom"}, null]) {
    assert.equal((await worker.fetch(post(data), env)).status, 400);
  }
  assert.equal((await worker.fetch(post("x".repeat(257)), env)).status, 413);
  assert.equal(writes.length, n);
});
test("storage and rate limits never acknowledge success", async () => {
  assert.equal((await worker.fetch(post(payload), {...env,REPORTS:null})).status, 503);
  assert.equal((await worker.fetch(post(payload), {...env,LIMITER:{limit:async()=>({success:false})}})).status, 429);
});
