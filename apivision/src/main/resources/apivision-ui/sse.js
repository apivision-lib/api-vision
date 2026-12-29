// Reads a stream of server-sent events, which is how GraphQL subscriptions arrive over HTTP.

/** Calls onevent(name, data) for each event until the stream ends. */
export async function readEvents(response, onevent) {
  const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
  let buffer = '';
  for (;;) {
    const { value, done } = await reader.read();
    buffer += value ?? '';
    const blocks = buffer.split(/\r?\n\r?\n/);
    buffer = done ? '' : blocks.pop();
    for (const block of blocks) {
      let name = 'message';
      const data = [];
      for (const line of block.split(/\r?\n/)) {
        const [, field, text] = line.match(/^([^:]*):? ?(.*)$/);
        if (field === 'event') name = text;
        else if (field === 'data') data.push(text);
      }
      if (data.length || name !== 'message') onevent(name, data.join('\n'));
    }
    if (done) return;
  }
}
