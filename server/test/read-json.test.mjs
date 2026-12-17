import test from 'node:test';
import assert from 'node:assert/strict';
import { readJson } from '../read-json.mjs';

const request = (body, headers) => new Request('https://example.test', {method:'POST', body, headers, duplex:'half'});
test('byte limits include split UTF-8 characters', async () => {
  const data = Buffer.from('{"title":"☀"}');
  const stream = new ReadableStream({ start(c) {
    for (const byte of data) c.enqueue(Uint8Array.of(byte));
    c.close();
  }});
  assert.deepEqual(await readJson(request(stream), data.length), {body:{title:'☀'}});
  assert.equal((await readJson(request(data), data.length - 1)).status, 413);
});
test('oversize streams stop before EOF, even with an understated length', async () => {
  let cancelled = false;
  const stream = new ReadableStream({
    pull(c) { c.enqueue(new Uint8Array(1024)); },
    cancel() { cancelled = true; }
  });
  assert.equal((await readJson(request(stream, {'content-length':'2'}), 4096)).status, 413);
  assert.ok(cancelled);
  assert.equal((await readJson(request('{}', {'content-length':'4097'}), 4096)).status, 413);
});
test('empty, malformed, non-object and invalid UTF-8 requests fail closed', async () => {
  for (const body of [null, '{', 'null', '[]', '42', Buffer.from([123,34,255,34,58,49,125])]) {
    assert.equal((await readJson(request(body), 4096)).status, 400);
  }
});
