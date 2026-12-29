/*!
 * Agent Server web chat. Embed in any site:
 *   <script src="https://YOUR-SERVER/public/web-chat.js" data-channel="chn_..." async></script>
 * Optional: data-mode="page" (full screen instead of the floating button), data-color="#10b981",
 * data-title="Ajuda" (overrides the channel name), data-open="true" (starts open).
 * No dependencies and no API key: the visitor gets its own token from /public/channels/{id}/visitors.
 */
(function () {
  'use strict';

  var script = document.currentScript || (function () {
    var all = document.querySelectorAll('script[data-channel]');
    return all[all.length - 1];
  })();
  if (!script) return;
  var channelId = script.getAttribute('data-channel');
  if (!channelId) {
    console.error('[web-chat] data-channel is required');
    return;
  }
  var pageMode = script.getAttribute('data-mode') === 'page';
  var color = script.getAttribute('data-color') || '#10b981';
  var titleOverride = script.getAttribute('data-title');
  var startOpen = pageMode || script.getAttribute('data-open') === 'true';
  var base = script.getAttribute('data-api') || new URL(script.src, location.href).origin;
  var api = base.replace(/\/$/, '') + '/public/channels/' + encodeURIComponent(channelId);
  var storageKey = 'agentServer.webChat.' + channelId;
  var POLL_MS = 1000;
  var MAX_POLL_MS = 10 * 60 * 1000;

  var T = {
    placeholder: 'Digite sua mensagem\u2026',
    send: 'Enviar',
    open: 'Abrir chat',
    close: 'Fechar chat',
    unavailable: 'Este chat n\u00e3o est\u00e1 dispon\u00edvel no momento.',
    failed: 'N\u00e3o foi poss\u00edvel enviar. Tente novamente.',
    notFound: 'Chat n\u00e3o encontrado.',
    forbidden: 'Este chat n\u00e3o est\u00e1 liberado para este site.',
    rateLimited: 'Muitas mensagens em pouco tempo. Tente novamente em ',
    powered: 'Agent Server',
  };

  // ---------- storage ----------
  function loadVisitor() {
    try {
      var v = JSON.parse(localStorage.getItem(storageKey) || 'null');
      return v && v.token ? v : null;
    } catch (e) {
      return null;
    }
  }
  function saveVisitor(v) {
    try {
      if (v) localStorage.setItem(storageKey, JSON.stringify(v));
      else localStorage.removeItem(storageKey);
    } catch (e) { /* storage blocked: the visitor lasts until the page reloads */ }
  }

  // ---------- http ----------
  function request(method, path, body, token) {
    var headers = {};
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (token) headers['X-Visitor-Token'] = token;
    return fetch(api + path, {
      method: method,
      headers: headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      credentials: 'omit',
    }).then(function (res) {
      return res.text().then(function (text) {
        var data = null;
        try { data = text ? JSON.parse(text) : null; } catch (e) { /* not JSON */ }
        if (!res.ok) {
          var err = new Error((data && data.error && data.error.message) || ('HTTP ' + res.status));
          err.status = res.status;
          err.retryAfter = parseInt(res.headers.get('Retry-After') || '', 10) || null;
          throw err;
        }
        // Each answer renews the token, so an open conversation does not expire
        var renewed = token && res.headers.get('X-Visitor-Token');
        if (renewed && visitor && visitor.token === token) {
          visitor.token = renewed;
          saveVisitor(visitor);
        }
        return data;
      });
    });
  }

  // ---------- markdown (escaped first: the answer never becomes HTML) ----------
  function escapeHtml(s) {
    return String(s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }
  function inline(s) {
    var codes = [];
    s = s.replace(/`([^`\n]+)`/g, function (_, c) {
      codes.push(c);
      return '\u0000' + (codes.length - 1) + '\u0000';
    });
    s = s.replace(/\[([^\]\n]+)\]\((https?:\/\/[^\s)]+)\)/g, function (_, text, url) {
      return '<a href="' + url + '" target="_blank" rel="noopener noreferrer">' + text + '</a>';
    });
    s = s.replace(/(^|[\s(])(https?:\/\/[^\s<)]+)/g, function (_, pre, url) {
      return pre + '<a href="' + url + '" target="_blank" rel="noopener noreferrer">' + url + '</a>';
    });
    s = s.replace(/\*\*([^*\n]+)\*\*/g, '<strong>$1</strong>');
    s = s.replace(/__([^_\n]+)__/g, '<strong>$1</strong>');
    s = s.replace(/(^|[^*])\*([^*\n]+)\*/g, '$1<em>$2</em>');
    s = s.replace(/\u0000(\d+)\u0000/g, function (_, i) { return '<code>' + codes[+i] + '</code>'; });
    return s;
  }
  function markdown(text) {
    var blocks = [];
    var src = escapeHtml(text || '').replace(/```[^\n]*\n([\s\S]*?)(```|$)/g, function (_, code) {
      blocks.push(code.replace(/\n$/, ''));
      return '\u0001' + (blocks.length - 1) + '\u0001';
    });
    var out = [];
    var list = null;
    var para = [];
    function flushPara() {
      if (para.length) out.push('<p>' + para.map(inline).join('<br>') + '</p>');
      para = [];
    }
    function flushList() {
      if (list) out.push('<' + list.tag + '>' + list.items.map(function (i) { return '<li>' + inline(i) + '</li>'; }).join('') + '</' + list.tag + '>');
      list = null;
    }
    src.split('\n').forEach(function (line) {
      var block = line.match(/^\u0001(\d+)\u0001$/);
      var bullet = line.match(/^\s*[-*\u2022]\s+(.*)$/);
      var numbered = line.match(/^\s*\d+[.)]\s+(.*)$/);
      var heading = line.match(/^\s*#{1,6}\s+(.*)$/);
      if (block) {
        flushPara(); flushList();
        out.push('<pre><code>' + blocks[+block[1]] + '</code></pre>');
      } else if (bullet || numbered) {
        flushPara();
        var tag = bullet ? 'ul' : 'ol';
        if (!list || list.tag !== tag) { flushList(); list = { tag: tag, items: [] }; }
        list.items.push((bullet || numbered)[1]);
      } else if (heading) {
        flushPara(); flushList();
        out.push('<p><strong>' + inline(heading[1]) + '</strong></p>');
      } else if (!line.trim()) {
        flushPara(); flushList();
      } else {
        flushList();
        para.push(line);
      }
    });
    flushPara(); flushList();
    return out.join('').replace(/\u0001(\d+)\u0001/g, function (_, i) { return '<pre><code>' + blocks[+i] + '</code></pre>'; });
  }

  // ---------- DOM ----------
  var host = document.createElement('div');
  host.setAttribute('data-agent-server-chat', channelId);
  var root = host.attachShadow ? host.attachShadow({ mode: 'open' }) : host;
  var css = [
    ':host{all:initial}',
    '*{box-sizing:border-box;font-family:system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}',
    '.btn{position:fixed;right:20px;bottom:20px;width:56px;height:56px;border-radius:50%;border:0;background:var(--c);color:#fff;cursor:pointer;box-shadow:0 6px 20px rgba(0,0,0,.25);display:flex;align-items:center;justify-content:center;z-index:2147483646}',
    '.btn svg{width:26px;height:26px}',
    '.panel{position:fixed;right:20px;bottom:88px;width:370px;max-width:calc(100vw - 24px);height:560px;max-height:calc(100vh - 110px);background:#fff;border-radius:16px;box-shadow:0 12px 40px rgba(0,0,0,.25);display:flex;flex-direction:column;overflow:hidden;z-index:2147483647;color:#18181b}',
    '.panel.page{position:fixed;inset:0;width:100%;max-width:none;height:100%;max-height:none;border-radius:0;box-shadow:none}',
    '.panel.page .inner{max-width:760px;margin:0 auto;width:100%}',
    '.hidden{display:none!important}',
    '.head{background:var(--c);color:#fff;padding:14px 16px;display:flex;align-items:center;gap:10px}',
    '.head .title{flex:1;font-weight:600;font-size:15px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}',
    '.head button{background:transparent;border:0;color:#fff;cursor:pointer;font-size:20px;line-height:1;padding:2px 6px;opacity:.85}',
    '.body{flex:1;overflow-y:auto;padding:16px;background:#fafafa}',
    '.body .inner{display:flex;flex-direction:column;gap:10px}',
    '.msg{max-width:85%;padding:10px 13px;border-radius:14px;font-size:14px;line-height:1.45;word-wrap:break-word;overflow-wrap:anywhere}',
    '.msg p{margin:0 0 6px}.msg p:last-child{margin-bottom:0}',
    '.msg ul,.msg ol{margin:4px 0 6px;padding-left:20px}',
    '.msg code{background:rgba(0,0,0,.06);padding:1px 4px;border-radius:4px;font-family:ui-monospace,Menlo,monospace;font-size:12.5px}',
    '.msg pre{background:#18181b;color:#f4f4f5;padding:10px;border-radius:8px;overflow-x:auto;margin:6px 0}',
    '.msg pre code{background:transparent;color:inherit;padding:0}',
    '.msg a{color:var(--c)}',
    '.bot{align-self:flex-start;background:#fff;border:1px solid #e4e4e7}',
    '.user{align-self:flex-end;background:var(--c);color:#fff;white-space:pre-wrap}',
    '.err{align-self:center;font-size:12px;color:#b91c1c;background:#fef2f2;border:1px solid #fecaca;padding:6px 10px;border-radius:8px}',
    '.chips{display:flex;flex-wrap:wrap;gap:6px;align-self:flex-start;max-width:100%}',
    '.chips.starter{flex-direction:column;align-items:flex-start}',
    '.chip{border:1px solid var(--c);color:var(--c);background:#fff;border-radius:999px;padding:7px 12px;font-size:13px;cursor:pointer;text-align:left;line-height:1.3}',
    '.chip:hover{background:var(--c);color:#fff}',
    '.chips.starter .chip{border-radius:10px}',
    '.typing{align-self:flex-start;display:flex;gap:4px;padding:12px 14px;background:#fff;border:1px solid #e4e4e7;border-radius:14px}',
    '.typing span{width:7px;height:7px;border-radius:50%;background:#a1a1aa;animation:b 1.2s infinite}',
    '.typing span:nth-child(2){animation-delay:.2s}.typing span:nth-child(3){animation-delay:.4s}',
    '@keyframes b{0%,60%,100%{opacity:.3;transform:translateY(0)}30%{opacity:1;transform:translateY(-3px)}}',
    '.foot{border-top:1px solid #e4e4e7;background:#fff;padding:10px}',
    '.foot .inner{display:flex;gap:8px;align-items:flex-end}',
    'textarea{flex:1;resize:none;border:1px solid #d4d4d8;border-radius:10px;padding:9px 11px;font-size:14px;max-height:120px;min-height:40px;outline:none;color:#18181b;background:#fff}',
    'textarea:focus{border-color:var(--c)}',
    '.send{border:0;background:var(--c);color:#fff;border-radius:10px;height:40px;padding:0 14px;cursor:pointer;font-size:14px;font-weight:600}',
    '.send:disabled,textarea:disabled{opacity:.5;cursor:default}',
    '.brand{text-align:center;font-size:10.5px;color:#a1a1aa;padding-top:6px}',
  ].join('\n');

  root.innerHTML =
    '<style>' + css + '</style>' +
    '<div class="wrap" style="--c:' + escapeHtml(color) + '">' +
    '<button class="btn" type="button" aria-label="' + T.open + '">' +
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/></svg>' +
    '</button>' +
    '<div class="panel hidden" role="dialog">' +
    '<div class="head"><div class="title"></div><button type="button" class="close" aria-label="' + T.close + '">\u00d7</button></div>' +
    '<div class="body"><div class="inner"></div></div>' +
    '<div class="foot"><div class="inner"><textarea rows="1" placeholder="' + T.placeholder + '" maxlength="4000"></textarea>' +
    '<button class="send" type="button">' + T.send + '</button></div><div class="brand">' + T.powered + '</div></div>' +
    '</div></div>';

  var $ = function (sel) { return root.querySelector(sel); };
  var btn = $('.btn');
  var panel = $('.panel');
  var title = $('.title');
  var list = $('.body .inner');
  var bodyEl = $('.body');
  var input = $('textarea');
  var sendBtn = $('.send');
  if (pageMode) {
    panel.classList.add('page');
    btn.classList.add('hidden');
    $('.close').classList.add('hidden');
  }

  // ---------- state ----------
  var config = null;
  var visitor = loadVisitor();
  var messages = []; // {role, text, options}
  var pending = false;
  var error = null;
  var loaded = false;

  function scrollDown() {
    bodyEl.scrollTop = bodyEl.scrollHeight;
  }

  function chips(items, starter) {
    var box = document.createElement('div');
    box.className = 'chips' + (starter ? ' starter' : '');
    items.forEach(function (text) {
      var b = document.createElement('button');
      b.type = 'button';
      b.className = 'chip';
      b.textContent = text;
      b.addEventListener('click', function () { send(text); });
      box.appendChild(b);
    });
    return box;
  }

  function render() {
    list.innerHTML = '';
    if (config && config.welcome_text) {
      var w = document.createElement('div');
      w.className = 'msg bot';
      w.innerHTML = markdown(config.welcome_text);
      list.appendChild(w);
    }
    if (config && !messages.length && !pending && config.starter_prompts && config.starter_prompts.length && config.active) {
      list.appendChild(chips(config.starter_prompts, true));
    }
    messages.forEach(function (m) {
      var el = document.createElement('div');
      el.className = 'msg ' + (m.role === 'user' ? 'user' : 'bot');
      if (m.role === 'user') el.textContent = m.text;
      else el.innerHTML = markdown(m.text);
      list.appendChild(el);
    });
    var last = messages[messages.length - 1];
    if (!pending && last && last.role === 'assistant' && last.options && last.options.length && config && config.active) {
      list.appendChild(chips(last.options, false));
    }
    if (pending) {
      var t = document.createElement('div');
      t.className = 'typing';
      t.innerHTML = '<span></span><span></span><span></span>';
      list.appendChild(t);
    }
    if (error) {
      var e = document.createElement('div');
      e.className = 'err';
      e.textContent = error;
      list.appendChild(e);
    }
    var disabled = pending || !config || !config.active;
    input.disabled = !config || !config.active;
    sendBtn.disabled = disabled;
    scrollDown();
  }

  function ensureVisitor() {
    if (visitor) return Promise.resolve(visitor);
    return request('POST', '/visitors').then(function (v) {
      visitor = { visitor_id: v.visitor_id, token: v.token };
      saveVisitor(visitor);
      return visitor;
    });
  }

  function poll(messageId) {
    var started = Date.now();
    pending = true;
    render();
    function tick() {
      request('GET', '/messages/' + encodeURIComponent(messageId), undefined, visitor && visitor.token).then(function (s) {
        if (s.status === 'pending') {
          if (Date.now() - started > MAX_POLL_MS) {
            pending = false;
            error = T.failed;
            render();
            return;
          }
          setTimeout(tick, POLL_MS);
          return;
        }
        pending = false;
        if (s.reply) messages.push({ role: 'assistant', text: s.reply.text, options: s.reply.options || [] });
        render();
      }).catch(function (e) {
        if (e.status === 401 || e.status === 404) {
          pending = false;
          error = T.failed;
          render();
          return;
        }
        setTimeout(tick, POLL_MS * 3); // network hiccup: keep waiting
      });
    }
    setTimeout(tick, POLL_MS);
  }

  function send(text, retried) {
    text = (text || '').trim();
    if (!text || pending || !config || !config.active) return;
    error = null;
    if (!retried) {
      messages.push({ role: 'user', text: text });
      input.value = '';
      autosize();
    }
    pending = true;
    render();
    ensureVisitor().then(function (v) {
      return request('POST', '/messages', { text: text }, v.token);
    }).then(function (m) {
      poll(m.id);
    }).catch(function (e) {
      if (e.status === 401 && !retried) {
        // Token of an old key or another server: start as a new visitor
        visitor = null;
        saveVisitor(null);
        pending = false;
        send(text, true);
        return;
      }
      pending = false;
      // Not sent: the text goes back to the box to try again
      var last = messages[messages.length - 1];
      if (last && last.role === 'user' && last.text === text) {
        messages.pop();
        input.value = text;
        autosize();
      }
      error = describe(e);
      render();
    });
  }

  function describe(e) {
    if (e.status === 429) return T.rateLimited + waitText(e.retryAfter) + '.';
    if (e.status === 403) return T.forbidden;
    if (e.status === 409) return e.message;
    return T.failed;
  }

  function waitText(seconds) {
    if (!seconds) return 'alguns minutos';
    if (seconds < 90) return seconds + ' s';
    if (seconds < 5400) return Math.ceil(seconds / 60) + ' min';
    return Math.ceil(seconds / 3600) + ' h';
  }

  function load() {
    if (loaded) return;
    loaded = true;
    request('GET', '').then(function (c) {
      config = c;
      title.textContent = titleOverride || c.name || 'Chat';
      if (!c.active) error = T.unavailable;
      if (!visitor) return null;
      return request('GET', '/messages', undefined, visitor.token).then(function (h) {
        messages = (h.data || []).map(function (m) { return { role: m.role, text: m.text, options: m.options || [] }; });
        if (h.pending_message_id) poll(h.pending_message_id);
      }).catch(function (e) {
        if (e.status === 401) { visitor = null; saveVisitor(null); }
      });
    }).catch(function (e) {
      error = e.status === 404 ? T.notFound : e.status === 403 ? T.forbidden : T.failed;
      title.textContent = titleOverride || 'Chat';
    }).then(render);
  }

  function setOpen(open) {
    panel.classList.toggle('hidden', !open);
    if (open) {
      load();
      setTimeout(function () { input.focus(); }, 50);
    }
  }

  function autosize() {
    input.style.height = 'auto';
    input.style.height = Math.min(input.scrollHeight, 120) + 'px';
  }

  btn.addEventListener('click', function () { setOpen(panel.classList.contains('hidden')); });
  $('.close').addEventListener('click', function () { setOpen(false); });
  sendBtn.addEventListener('click', function () { send(input.value); });
  input.addEventListener('input', autosize);
  input.addEventListener('keydown', function (e) {
    if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
      e.preventDefault();
      send(input.value);
    }
  });

  function mount() {
    document.body.appendChild(host);
    if (startOpen) setOpen(true);
  }
  if (document.body) mount();
  else document.addEventListener('DOMContentLoaded', mount);

  // For sites that want their own button: window.AgentServerChat.open()
  window.AgentServerChat = window.AgentServerChat || {};
  window.AgentServerChat[channelId] = { open: function () { setOpen(true); }, close: function () { setOpen(false); } };
  window.AgentServerChat.open = function () { setOpen(true); };
  window.AgentServerChat.close = function () { setOpen(false); };
})();
