import test from 'node:test';
import assert from 'node:assert/strict';
import { createApp } from '../http.mjs';
test('HTTP transport preserves verification and push routes and limits public files', async t => {
  const app = createApp();
  await new Promise(resolve => app.listen(0, '127.0.0.1', resolve));
  t.after(() => app.close());
  const request = (path,init) => fetch('http://127.0.0.1:' + app.address().port + path,init);
  for (const path of ['/', '/verify.html','/verify.js','/privacy.html','/safety.html','/delete-account.html'])
    assert.equal((await request(path)).status,200);
  for (const path of ['/gate.js','/api/unknown','/package.json'])
    assert.equal((await request(path)).status,404);
  for (const route of ['sendPush','startVerification','verifyProof','rpSignature']) {
    const path = '/api/' + route;
    assert.equal((await request(path)).status,405);
    const post = body => request(path,{method:'POST',headers:{'content-type':'application/json'},body});
    assert.equal((await post('bad')).status,400);
    assert.equal((await post('x'.repeat(270000))).status,413);
  }
});
