(() => {
  const feed = document.querySelector('[data-chat-feed]');
  if (!feed) return;
  const endpoint = new URL(location.href);
  endpoint.searchParams.set('poll', '1');
  // A login redirect returns HTML. Keep the visible history until the session is refreshed.
  let busy = false;
  feed.scrollTop = feed.scrollHeight;

  async function refresh() {
    if (busy || document.hidden) return;
    busy = true;
    try {
      const response = await fetch(endpoint, {cache: 'no-store', credentials: 'same-origin', signal: AbortSignal.timeout(10000)});
      if (!response.ok || !response.headers.get('content-type')?.includes('application/json')) return;
      const data = await response.json();
      if (!data.success || !Array.isArray(data.messages)) return;
      const atBottom = feed.scrollHeight - feed.clientHeight - feed.scrollTop < 48;
      const existing = new Set([...feed.querySelectorAll('[data-chat-id]')].map(item => item.dataset.chatId));
      const lastId = Number(feed.querySelector('[data-chat-id]:last-child')?.dataset.chatId || 0);
      for (const message of data.messages) {
        const id = String(message.id);
        if (Number(id) <= lastId || existing.has(id)) continue;
        const bubble = document.createElement('div');
        bubble.dataset.chatId = id;
        bubble.className = 'student-chat-message' + (message.sender === 'mentor' ? ' is-mentor' : '');
        bubble.textContent = message.body;
        const time = document.createElement('time');
        time.textContent = message.created_at;
        const purchaseId = Number(message.purchase_id);
        if (Number.isSafeInteger(purchaseId) && purchaseId > 0) {
          const proof = document.createElement('a');
          proof.className = 'student-chat-proof';
          proof.href = 'pack_orders.php?id=' + purchaseId;
          proof.textContent = 'Review proof · ' + message.purchase_reference;
          bubble.append(proof);
        }
        bubble.append(time);
        feed.querySelector('[data-chat-empty]')?.remove();
        feed.append(bubble);
      }
      if (atBottom) feed.scrollTop = feed.scrollHeight;
    } catch {
      // Refresh will retry when the connection returns.
    } finally {
      busy = false;
    }
  }

  setInterval(refresh, 5000);
  document.addEventListener('visibilitychange', refresh);
})();
