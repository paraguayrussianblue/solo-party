export const LEVELS = ['하', '중', '상'];
export const LV_CLASS = { 상: 'hi', 중: 'mid', 하: 'lo' };
export const TEAM_LETTERS = 'ABCDEFGHIJ';

const ESC = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' };
export function esc(value) {
  return String(value ?? '').replace(/[&<>"']/g, (c) => ESC[c]);
}

export const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/* ── 아이콘 (24px 선 아이콘) ── */
const svg = (body, extra = '') =>
  `<svg class="ic" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" ${extra}>${body}</svg>`;

export const icon = {
  seat: svg('<path d="M7 4h10v7H7z"/><path d="M5 11h14v3H5z"/><path d="M7 14v6M17 14v6"/>'),
  grid: svg('<rect x="4" y="4" width="16" height="16" rx="3"/><path d="M9.3 4v16M14.7 4v16M4 9.3h16M4 14.7h16"/>'),
  gift: svg('<rect x="3.5" y="8" width="17" height="4" rx="1"/><path d="M5.5 12v8h13v-8M12 8v12"/><path d="M12 8C10.5 5 7 4.5 7 6.5S10 8 12 8zM12 8c1.5-3 5-3.5 5-1.5S14 8 12 8z"/>'),
  scan: svg('<path d="M4 8V5.5A1.5 1.5 0 0 1 5.5 4H8M16 4h2.5A1.5 1.5 0 0 1 20 5.5V8M20 16v2.5a1.5 1.5 0 0 1-1.5 1.5H16M8 20H5.5A1.5 1.5 0 0 1 4 18.5V16"/><path d="M7.5 12h9"/>'),
  check: svg('<path d="M5 12.5l4.5 4.5L19 7.5"/>'),
  x: svg('<path d="M6 6l12 12M18 6L6 18"/>'),
  clock: svg('<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>'),
  alert: svg('<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5v5.5M12 16.3v.2"/>'),
  chevron: svg('<path d="M9 6l6 6-6 6"/>'),
};

/** 로그인 화면용 크리스마스 트리 일러스트 */
export const treeArt = `
<svg class="tree-art" viewBox="0 0 120 132" aria-hidden="true">
  <path d="M60 20 L88 58 H74 L96 90 H80 L104 120 H16 L40 90 H24 L46 58 H32 Z" fill="var(--pine)"/>
  <rect x="54" y="120" width="12" height="10" rx="2" fill="#9A6B47"/>
  <path d="M60 3l3.6 7.3 8 1.2-5.8 5.6 1.4 8-7.2-3.8-7.2 3.8 1.4-8-5.8-5.6 8-1.2z" fill="var(--gold)"/>
  <circle cx="51" cy="54" r="3.6" fill="var(--red)"/>
  <circle cx="70" cy="72" r="3.6" fill="var(--gold)"/>
  <circle cx="45" cy="98" r="3.6" fill="var(--gold)"/>
  <circle cx="66" cy="104" r="3.6" fill="var(--red)"/>
  <circle cx="84" cy="112" r="3.6" fill="#fff"/>
  <circle cx="35" cy="115" r="3.6" fill="var(--red)"/>
</svg>`;

/** JSON API 호출기. 토큰은 localStorage[tokenKey] 에 보관한다. */
export function createApi(tokenKey, onUnauthorized) {
  return async function api(method, url, body) {
    const token = localStorage.getItem(tokenKey);
    let res;
    try {
      res = await fetch(url, {
        method,
        headers: {
          ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
          ...(token ? { Authorization: `Bearer ${token}` } : {}),
        },
        body: body === undefined ? undefined : JSON.stringify(body),
      });
    } catch {
      throw Object.assign(new Error('네트워크 연결을 확인해 주세요.'), { status: 0 });
    }
    let data = null;
    try {
      data = await res.json();
    } catch {
      /* 본문 없음 */
    }
    if (res.status === 401 && token) {
      localStorage.removeItem(tokenKey);
      onUnauthorized?.();
    }
    if (!res.ok) {
      throw Object.assign(new Error(data?.error || `요청에 실패했어요. (${res.status})`), { status: res.status, code: data?.code });
    }
    return data;
  };
}

/** 전체 화면 중에는 그 요소 안에 붙여야 보인다 (전체 화면 바깥은 화면에 그려지지 않음) */
export function overlayHost() {
  return document.fullscreenElement || document.webkitFullscreenElement || document.body;
}

export function toast(message, type = '') {
  const host = overlayHost();
  let box = document.querySelector('.toasts');
  if (!box) {
    box = document.createElement('div');
    box.className = 'toasts';
  }
  if (box.parentNode !== host) host.appendChild(box);
  const t = document.createElement('div');
  t.className = `toast ${type}`;
  t.textContent = message;
  box.appendChild(t);
  setTimeout(() => t.classList.add('hide'), 2400);
  setTimeout(() => t.remove(), 2800);
}

/**
 * 바텀시트(넓은 화면에서는 가운데 대화상자)를 연다. 내부의 [data-close] 요소를 누르면 닫힌다.
 * 반환값: { el, closed, close(), setContent(html) }
 */
export function openModal(html, { onClose, dismissible = true } = {}) {
  const backdrop = document.createElement('div');
  backdrop.className = 'sheet-backdrop';
  backdrop.innerHTML = `<div class="sheet" role="dialog" aria-modal="true"><div class="sheet-grip"></div><div class="sheet-body">${html}</div></div>`;
  overlayHost().appendChild(backdrop);
  document.body.classList.add('modal-open');
  const el = backdrop.querySelector('.sheet-body');

  const handle = {
    el,
    closed: false,
    close() {
      if (handle.closed) return;
      handle.closed = true;
      backdrop.classList.add('leaving');
      setTimeout(() => {
        backdrop.remove();
        if (!document.querySelector('.sheet-backdrop')) document.body.classList.remove('modal-open');
      }, 160);
      onClose?.();
    },
    setContent(next) {
      el.innerHTML = next;
    },
  };
  backdrop.addEventListener('click', (e) => {
    if (e.target.closest('[data-close]')) handle.close();
    else if (dismissible && e.target === backdrop) handle.close();
  });
  return handle;
}

export function confirmDialog(message, { okText = '확인', cancelText = '취소', danger = false, title = '' } = {}) {
  return new Promise((resolve) => {
    let ok = false;
    const m = openModal(
      `${title ? `<h3 class="sheet-title">${esc(title)}</h3>` : ''}
       <p class="sheet-text">${esc(message)}</p>
       <div class="btn-row">
         <button class="btn secondary" data-close>${esc(cancelText)}</button>
         <button class="btn ${danger ? 'danger' : 'primary'}" data-ok>${esc(okText)}</button>
       </div>`,
      { onClose: () => resolve(ok) },
    );
    m.el.querySelector('[data-ok]').addEventListener('click', () => {
      ok = true;
      m.close();
    });
  });
}

export function fmtTime(ms) {
  const d = new Date(ms);
  return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
}
