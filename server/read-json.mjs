// Check bytes while reading, including requests without a declared length.
export async function readJson(req, maxBytes) {
  const tooLarge = { status: 413, code: 'too_large' };
  const invalid = { status: 400, code: 'bad_json' };
  if (Number(req.headers.get('content-length')) > maxBytes) return tooLarge;
  if (!req.body) return invalid;
  const reader = req.body.getReader();
  try {
    const decoder = new TextDecoder('utf-8', { fatal: true });
    let size = 0;
    let text = '';
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      size += value.byteLength;
      if (size > maxBytes) {
        void reader.cancel().catch(() => {});
        return tooLarge;
      }
      text += decoder.decode(value, { stream: true });
    }
    const body = JSON.parse(text + decoder.decode());
    return body && typeof body === 'object' && !Array.isArray(body) ? { body } : invalid;
  } catch {
    return invalid;
  } finally {
    reader.releaseLock();
  }
}
