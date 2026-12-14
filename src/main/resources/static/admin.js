import { createApi, esc, toast, openModal, confirmDialog, sleep, fmtTime, treeArt, LEVELS, LV_CLASS } from './common.js';

const TOKEN_KEY = 'sp_admin_token';
const TAB_KEY = 'sp_admin_tab';
const POLL_MS = 5000;
const TABS = [
  ['run', '진행'],
  ['people', '참가자'],
  ['seats', '자리 배치'],
  ['missions', '미션'],
  ['bingo', '빙고 현황'],
  ['draw', '추첨'],
];
const LIVE_TABS = new Set(['run', 'bingo', 'draw']);
const BOARD_NEED = { 상: 1, 중: 4, 하: 4 };
const MAX_TABLES = 10; // 서버 GameRules.MAX_TABLES 와 같은 값

const root = document.getElementById('app');
const api = createApi(TOKEN_KEY, () => {
  stopPolling();
  S = null;
  renderLogin('세션이 만료되었어요. 다시 로그인해 주세요.');
});

let S = null; // 서버 상태
let sKey = '';
let tab = TABS.some(([k]) => k === sessionStorage.getItem(TAB_KEY)) ? sessionStorage.getItem(TAB_KEY) : 'run';
let pollTimer = null;
let animating = false;
let entryQr = null;
const openDetails = new Set();
/** 저장 전 편집 내용. null 이면 서버 값을 그대로 보여 준다. */
const drafts = { people: null, missions: null, seats: null };

root.addEventListener('click', onClick);
root.addEventListener('input', onInput);
root.addEventListener(
  'toggle',
  (e) => {
    const id = e.target.dataset?.detail;
    if (!id) return;
    if (e.target.open) openDetails.add(id);
    else openDetails.delete(id);
  },
  true,
);
window.addEventListener('beforeunload', (e) => {
  if (Object.values(drafts).some(Boolean)) {
    e.preventDefault();
    e.returnValue = '';
  }
});
boot();

/* ───────────────────────── 흐름 ───────────────────────── */

async function boot() {
  if (!localStorage.getItem(TOKEN_KEY)) return renderLogin();
  try {
    await refresh(true);
    startPolling();
  } catch (e) {
    if (e.status !== 401) root.innerHTML = `<div class="center-screen"><p>${esc(e.message)}</p><button class="btn primary" onclick="location.reload()">다시 시도</button></div>`;
  }
  return undefined;
}

async function refresh(force = false) {
  const next = await api('GET', '/api/admin/state');
  const key = JSON.stringify(next);
  if (!force && key === sKey) return;
  S = next;
  sKey = key;
  if (!document.getElementById('view')) renderShell();
  renderView();
}

function startPolling() {
  stopPolling();
  pollTimer = setInterval(() => {
    if (document.hidden || animating || !LIVE_TABS.has(tab) || document.querySelector('.modal-backdrop')) return;
    if (document.activeElement?.matches('input, textarea, select')) return;
    refresh().catch(() => {});
  }, POLL_MS);
}

function stopPolling() {
  clearInterval(pollTimer);
  pollTimer = null;
}

function renderLogin(message = '') {
  root.innerHTML = `
    <div class="login">
      <div class="login-art">${treeArt}</div>
      <p class="eyebrow center">관리자</p>
      <h1 class="login-title">SOLO PARTY</h1>
      <form class="login-form">
        <label class="field"><span>관리자 비밀번호</span><input name="password" type="password" autocomplete="current-password" required></label>
        <p class="form-error">${esc(message)}</p>
        <button class="btn primary block lg">로그인</button>
      </form>
    </div>`;
  const form = root.querySelector('form');
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      const { token } = await api('POST', '/api/admin/login', { password: form.password.value });
      localStorage.setItem(TOKEN_KEY, token);
      root.innerHTML = '';
      await refresh(true);
      startPolling();
    } catch (err) {
      form.querySelector('.form-error').textContent = err.message;
    }
  });
}

function renderShell() {
  root.innerHTML = `
    <header class="appbar admin">
      <div class="appbar-title"><span class="appbar-star" aria-hidden="true"></span><span data-brand></span><span class="appbar-sub">관리자</span></div>
      <div class="appbar-actions">
        <a class="btn secondary sm" href="/" target="_blank" rel="noopener">참가자 화면</a>
        <button class="btn secondary sm" data-action="logout">로그아웃</button>
      </div>
    </header>
    <nav class="admin-tabs" data-tabs></nav>
    <main id="view" class="view admin-view"></main>`;
}

function renderNav() {
  const nav = root.querySelector('[data-tabs]');
  if (!nav) return;
  nav.innerHTML = TABS.map(
    ([k, label]) => `<button data-action="tab" data-tab="${k}" class="${k === tab ? 'active' : ''}">${label}${drafts[k] ? '<span class="dirty-dot" title="저장 안 됨"></span>' : ''}</button>`,
  ).join('');
}

function renderView() {
  if (!S) return;
  root.querySelector('[data-brand]').textContent = S.settings.title;
  renderNav();
  const view = document.getElementById('view');
  const render = { run: viewRun, people: viewPeople, seats: viewSeats, missions: viewMissions, bingo: viewBingo, draw: viewDraw }[tab];
  const html = render();
  const fs = document.fullscreenElement || document.webkitFullscreenElement;
  if (fs && fs.id === 'stage' && view.contains(fs)) patchFullscreenStage(view, fs, html);
  else view.innerHTML = html;
  if (tab === 'run') fillEntryQr();
}

/**
 * 추첨 무대가 전체 화면일 때: #stage 요소를 갈아 끼우면 전체 화면이 풀리므로
 * 요소는 그대로 두고 내용만 바꾼다. 무대 안에 떠 있는 안내창·토스트는 남긴다.
 */
function patchFullscreenStage(view, stage, html) {
  const tmp = document.createElement('div');
  tmp.innerHTML = html;
  const fresh = tmp.querySelector('#stage');
  const keep = (n) => n.nodeType === 1 && n.matches('.sheet-backdrop, .toasts');
  [...stage.childNodes].filter((n) => !keep(n)).forEach((n) => n.remove());
  stage.prepend(...fresh.childNodes);
  const before = [];
  const after = [];
  let seen = false;
  [...tmp.childNodes].forEach((n) => {
    if (n === fresh) seen = true;
    else (seen ? after : before).push(n);
  });
  [...view.childNodes].filter((n) => n !== stage).forEach((n) => n.remove());
  stage.before(...before);
  stage.after(...after);
}

/* ───────────────────────── 진행 ───────────────────────── */

function entryUrl() {
  return S.publicUrl || location.origin;
}

function viewRun() {
  const s = S.settings;
  const st = S.stats;
  const roundBtns = S.rounds
    .map((r, i) => {
      const n = i + 1;
      const label = esc(r.label);
      return `<button class="btn ${n === s.currentRound ? 'primary' : 'secondary'}" data-action="set-round" data-round="${n}">${label}</button>`;
    })
    .join('');
  const cur = s.currentRound ? S.rounds[s.currentRound - 1] : null;

  return `
    <section class="card">
      <div class="card-title">입장 <span class="sub">${s.partyOpen ? '파티 진행 중' : '대기 중'}</span></div>
      <p class="hint">${s.partyOpen
        ? '참가자들이 자리·빙고·추첨 화면을 쓰고 있어요. 닫으면 모두 대기 화면으로 돌아가요.'
        : `로그인한 참가자(${st.loggedIn}명)는 대기 화면에서 기다리고 있어요. 열면 모두의 화면이 바로 바뀌어요.`}</p>
      <button class="btn ${s.partyOpen ? 'secondary' : 'primary'} block lg" data-action="toggle-open">${s.partyOpen ? '입장 닫기 (대기 화면으로)' : '입장 허용 · 파티 시작'}</button>
    </section>

    <section class="card">
      <div class="card-title">현재 라운드 <span class="sub">참가자 화면에 바로 반영돼요</span></div>
      <div class="now-round">${cur ? `${esc(cur.label)}${cur.time ? ` <small>${esc(cur.time)}</small>` : ''}` : '등록된 라운드가 없어요'}</div>
      <div class="btn-wrap">${roundBtns}</div>
      <button class="btn primary block lg" data-action="next-round" ${s.currentRound >= S.rounds.length ? 'disabled' : ''}>다음 라운드로</button>
    </section>

    <section class="card">
      <div class="card-title">빙고 <span class="sub">${s.bingoLocked ? '마감됨' : '진행 중'}</span></div>
      <p class="hint">마감하면 참가자들이 더 이상 인증받거나 칸을 지울 수 없어요. 첫 추첨 때 자동으로 마감돼요.</p>
      <button class="btn ${s.bingoLocked ? 'secondary' : 'danger'} block" data-action="toggle-lock">${s.bingoLocked ? '빙고 다시 열기' : '빙고 마감하기'}</button>
    </section>

    <section class="card">
      <div class="card-title">현황</div>
      <div class="stats">
        <div><b>${st.participants}</b><span>참가자 (남 ${st.men} · 여 ${st.women})</span></div>
        <div><b>${st.loggedIn}</b><span>로그인한 참가자</span></div>
        <div><b>${st.verifications}</b><span>미션 인증</span></div>
        <div><b>${st.totalBingo}</b><span>전체 빙고</span></div>
      </div>
    </section>

    <section class="card">
      <div class="card-title">입장 QR <span class="sub">테이블·입구에 붙여 두세요</span></div>
      <div class="entry-qr" data-entry-qr><div class="spinner"></div></div>
      <p class="center mono">${esc(entryUrl())}</p>
      <button class="btn secondary block" data-action="print-qr">입장 QR 인쇄</button>
    </section>

    <section class="card">
      <div class="card-title">파티 정보</div>
      <div class="form-grid">
        <label>파티 이름<input id="set-title" value="${esc(s.title)}" maxlength="40"></label>
        <label>날짜 표시<input id="set-date" value="${esc(s.date)}" maxlength="30"></label>
      </div>
      <button class="btn primary" data-action="save-info">저장</button>
    </section>

    <section class="card danger-zone">
      <div class="card-title">리허설 기록 지우기</div>
      <p class="hint">미리 테스트해 본 뒤 실제 파티 전에 누르세요. <b>미션 인증 · 빙고 · 추첨 기록</b>만 지우고, 참가자 · 미션 · 자리 배치는 그대로 둬요.</p>
      <button class="btn danger" data-action="reset-game">게임 기록 초기화</button>
    </section>

    <section class="card">
      <div class="card-title">추첨 테스트</div>
      <p class="hint">모든 참가자의 빙고판을 <b>무작위로</b> 채워요. 지금까지의 인증 · 빙고 · 추첨 기록은 지워져요. 리허설 때만 쓰고, 끝나면 위의 <b>게임 기록 초기화</b>를 눌러 주세요.</p>
      <button class="btn secondary" data-action="simulate-bingo">테스트용 빙고 무작위 채우기</button>
    </section>`;
}

async function fillEntryQr() {
  const box = root.querySelector('[data-entry-qr]');
  if (!box) return;
  try {
    if (!entryQr || entryQr.url !== entryUrl()) {
      const { svg } = await api('GET', `/api/admin/qr?text=${encodeURIComponent(entryUrl())}`);
      entryQr = { url: entryUrl(), svg };
    }
    const target = root.querySelector('[data-entry-qr]');
    if (target) target.innerHTML = entryQr.svg;
  } catch (e) {
    box.textContent = e.message;
  }
}

function printEntryQr() {
  if (!entryQr) return;
  const w = window.open('', '_blank');
  if (!w) {
    toast('팝업이 차단되었어요. 팝업을 허용해 주세요.', 'error');
    return;
  }
  w.document.write(`<!doctype html><html lang="ko"><head><meta charset="utf-8"><title>입장 QR</title>
    <style>body{font-family:'Pretendard',system-ui,sans-serif;text-align:center;padding:48px 24px;color:#222}
    h1{font-size:44px;margin:0 0 8px;letter-spacing:2px}p{font-size:20px;margin:8px 0}
    .qr svg{width:min(70vw,120mm);height:auto;margin:28px 0}.url{color:#666;font-size:15px}</style></head>
    <body><h1>${esc(S.settings.title)}</h1><p>${esc(S.settings.date)}</p>
    <div class="qr">${entryQr.svg}</div>
    <p><b>QR을 찍고, 이름과 휴대폰 뒷번호 4자리로 입장하세요</b></p><p class="url">${esc(entryQr.url)}</p>
    <script>window.onload=function(){window.print()}<\/script></body></html>`);
  w.document.close();
}

/* ───────────────────────── 참가자 ───────────────────────── */

function viewPeople() {
  const list = drafts.people ?? S.participants;
  const men = list.filter((p) => p.gender === 'M');
  const women = list.filter((p) => p.gender === 'F');

  const rows = list
    .map(
      (p, i) => `<tr>
        <td class="num">${i + 1}</td>
        <td><input data-list="people" data-i="${i}" data-f="name" value="${esc(p.name)}" maxlength="20" placeholder="이름"></td>
        <td><select data-list="people" data-i="${i}" data-f="gender">
          <option value="M" ${p.gender === 'M' ? 'selected' : ''}>남</option>
          <option value="F" ${p.gender === 'F' ? 'selected' : ''}>여</option></select></td>
        <td><input data-list="people" data-i="${i}" data-f="phone4" value="${esc(p.phone4)}" maxlength="4" inputmode="numeric" class="w-phone" placeholder="0000"></td>
        <td><button class="btn sm secondary" data-action="row-del" data-list="people" data-i="${i}">삭제</button></td>
      </tr>`,
    )
    .join('');

  return `
    ${editorBar('people')}
    <section class="card">
      <div class="card-title">참가자 <span class="sub">남 ${men.length}명 · 여 ${women.length}명</span></div>
      <p class="hint">로그인은 <b>이름 + 휴대폰 뒷번호 4자리</b>로 해요. 라운드마다 앉을 조는 <b>자리 배치</b> 탭에서 사람마다 정해요.</p>
      <div class="table-wrap"><table class="grid">
        <thead><tr><th>#</th><th>이름</th><th>성별</th><th>뒷번호</th><th></th></tr></thead>
        <tbody>${rows || '<tr><td colspan="5" class="muted center">참가자가 없어요</td></tr>'}</tbody>
      </table></div>
      <button class="btn secondary" data-action="row-add" data-list="people">+ 참가자 추가</button>
    </section>
    <section class="card">
      <details>
        <summary>엑셀/구글시트에서 한 번에 붙여넣기</summary>
        <p class="hint">한 줄에 한 명씩 <code>이름, 성별, 휴대폰번호</code> 순서로 넣어 주세요. 쉼표나 탭으로 구분하고, 휴대폰번호는 전체를 넣어도 뒷 4자리만 써요.</p>
        <textarea id="bulk-people" rows="8" placeholder="김민준, 남, 010-1234-5678&#10;김서연, 여, 2201"></textarea>
        <div class="row left">
          <button class="btn secondary" data-action="bulk" data-list="people" data-mode="replace">표 전체를 이 내용으로 바꾸기</button>
          <button class="btn secondary" data-action="bulk" data-list="people" data-mode="append">표 아래에 추가</button>
        </div>
      </details>
    </section>`;
}

function editorBar(list) {
  const dirty = Boolean(drafts[list]);
  return `<div class="editor-bar ${dirty ? 'dirty' : ''}">
    <span>${dirty ? '저장하지 않은 변경 사항이 있어요' : '변경 사항 없음'}</span>
    <div class="row">
      <button class="btn secondary sm" data-action="revert" data-list="${list}" ${dirty ? '' : 'disabled'}>되돌리기</button>
      <button class="btn primary sm" data-action="save" data-list="${list}" ${dirty ? '' : 'disabled'}>저장</button>
    </div>
  </div>`;
}

function parsePeople(text) {
  const rows = [];
  const errors = [];
  text.split(/\r?\n/).forEach((line, idx) => {
    if (!line.trim()) return;
    const cols = line.split(/\t|,/).map((c) => c.trim());
    if (idx === 0 && /이름/.test(cols[0])) return; // 머리글
    const [name, g, phone] = cols; // 뒤에 다른 칸(예전 팀 등)이 있어도 무시
    const gender = /^(남|남자|m|male)$/i.test(g || '') ? 'M' : /^(여|여자|f|female)$/i.test(g || '') ? 'F' : null;
    const phone4 = String(phone || '').replace(/\D/g, '').slice(-4);
    if (!name || !gender || phone4.length !== 4) {
      errors.push(`${idx + 1}번째 줄: ${line}`);
      return;
    }
    rows.push({ id: null, name, gender, phone4 });
  });
  return { rows, errors };
}

/* ───────────────────────── 미션 ───────────────────────── */

function viewMissions() {
  const list = drafts.missions ?? S.missions;
  const counts = Object.fromEntries(LEVELS.map((lv) => [lv, list.filter((m) => m.level === lv).length]));
  const rows = list
    .map(
      (m, i) => `<tr>
        <td class="num">${i + 1}</td>
        <td><select data-list="missions" data-i="${i}" data-f="level">
          ${LEVELS.map((lv) => `<option value="${lv}" ${m.level === lv ? 'selected' : ''}>${lv}</option>`).join('')}</select></td>
        <td class="wide"><input data-list="missions" data-i="${i}" data-f="text" value="${esc(m.text)}" maxlength="200" placeholder="미션 내용"></td>
        <td class="center"><input type="checkbox" data-list="missions" data-i="${i}" data-f="together" ${m.together !== false ? 'checked' : ''} aria-label="함께 인증"></td>
        <td><button class="btn sm secondary" data-action="row-del" data-list="missions" data-i="${i}">삭제</button></td>
      </tr>`,
    )
    .join('');

  return `
    ${editorBar('missions')}
    <section class="card">
      <div class="card-title">미션 목록</div>
      <p class="hint">빙고판은 <b>하 4칸 · 중 4칸 · 상 1칸</b>이에요. 같은 미션은 한 사람이 한 번만 인증받을 수 있어서, 난이도별 미션 수가 칸 수보다 많아야 빙고판을 다 채울 수 있어요.</p>
      <div class="team-summary">${LEVELS.map(
        (lv) => `<span class="lv-badge lv-${LV_CLASS[lv]}">${lv}</span> ${counts[lv]}개${counts[lv] < BOARD_NEED[lv] ? ` <span class="tag warn">최소 ${BOARD_NEED[lv]}개 필요</span>` : ''}`,
      ).join(' &nbsp; ')}</div>
      <p class="hint"><b>함께 인증</b>에 체크한 미션은 인증해 준 상대도 칸을 받아요. 한쪽만 하는 미션(예: 상대방의 이상형에 부합하기)은 체크를 풀어 두세요.</p>
      <div class="table-wrap"><table class="grid">
        <thead><tr><th>#</th><th>난이도</th><th>미션</th><th>함께 인증</th><th></th></tr></thead>
        <tbody>${rows || '<tr><td colspan="5" class="muted center">미션이 없어요</td></tr>'}</tbody>
      </table></div>
      <button class="btn secondary" data-action="row-add" data-list="missions">+ 미션 추가</button>
    </section>
    <section class="card">
      <details>
        <summary>한 번에 붙여넣기</summary>
        <p class="hint">한 줄에 하나씩 <code>난이도, 미션 내용</code> (예: <code>중, 상대방과 셀카 찍기</code>). 혼자 인증 미션은 끝에 <code>, 혼자</code>를 붙여 주세요.</p>
        <textarea id="bulk-missions" rows="8" placeholder="하, 상대방과 하이파이브 하기&#10;중, 상대방과 셀카 찍기&#10;상, 상대방에게 노래 한 소절 불러주기"></textarea>
        <div class="row left">
          <button class="btn secondary" data-action="bulk" data-list="missions" data-mode="replace">표 전체를 이 내용으로 바꾸기</button>
          <button class="btn secondary" data-action="bulk" data-list="missions" data-mode="append">표 아래에 추가</button>
        </div>
      </details>
    </section>`;
}

function parseMissions(text) {
  const rows = [];
  const errors = [];
  text.split(/\r?\n/).forEach((line, idx) => {
    if (!line.trim()) return;
    const m = line.match(/^\s*([상중하])\s*[,\t]\s*(.+?)(?:\s*[,\t]\s*(혼자|함께))?\s*$/);
    if (!m) {
      if (idx === 0 && /난이도/.test(line)) return;
      errors.push(`${idx + 1}번째 줄: ${line}`);
      return;
    }
    rows.push({ id: null, level: m[1], text: m[2], together: m[3] !== '혼자' });
  });
  return { rows, errors };
}

/* ───────────────────────── 자리 배치 ───────────────────────── */
/* 라운드마다 사람마다 조를 정한다: round.seats = { 참가자 id: 조 번호 }. 같은 성별끼리 묶여 다니지 않는다. */

function pairKey(a, b) {
  return a < b ? `${a}|${b}` : `${b}|${a}`;
}

/** 주어진 라운드들에서 두 사람이 같은 조에 앉은 횟수: Map(pairKey → 횟수) */
function metCounts(rounds, people) {
  const met = new Map();
  rounds.forEach((r) => {
    const byTable = {};
    people.forEach((p) => {
      const t = r.seats[p.id];
      if (t) (byTable[t] ||= []).push(p.id);
    });
    Object.values(byTable).forEach((ids) => {
      for (let i = 0; i < ids.length; i++) {
        for (let j = i + 1; j < ids.length; j++) {
          const k = pairKey(ids[i], ids[j]);
          met.set(k, (met.get(k) || 0) + 1);
        }
      }
    });
  });
  return met;
}

function shuffled(arr) {
  const a = [...arr];
  for (let i = a.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [a[i], a[j]] = [a[j], a[i]];
  }
  return a;
}

/** count 명을 n개 조에 고르게 나눈 정원. 남는 인원은 start 번째 조부터 한 명씩 */
function capacities(count, n, start) {
  const cap = Array(n).fill(Math.floor(count / n));
  for (let k = 0; k < count % n; k++) cap[(start + k) % n] += 1;
  return cap;
}

/**
 * 한 라운드의 자리: 조마다 남녀 수를 고르게 맞추고, 앞 라운드에서 같은 조였던 사람과
 * 다시 만나는 횟수가 가장 적은 배치를 무작위 시도 여러 번 중에서 고른다.
 * 조당 인원이 조 개수보다 많으면 이성끼리 다시 만나는 건 피할 수 없어서, 동성끼리 다시 묶이는 걸 2배로 무겁게 쳐서 먼저 피한다.
 */
function makeRound(people, n, met) {
  const gender = Object.fromEntries(people.map((p) => [p.id, p.gender]));
  const penalty = (a, b) => (met.get(pairKey(a, b)) || 0) * (gender[a] === gender[b] ? 2 : 1);
  const men = people.filter((p) => p.gender === 'M').length;
  const women = people.length - men;
  let best = {};
  let bestCost = Infinity;
  for (let attempt = 0; attempt < 200 && bestCost > 0; attempt++) {
    // 남자의 남는 인원이 끝나는 조부터 여자의 남는 인원을 채워 조별 총인원도 고르게
    const cap = { M: capacities(men, n, 0), F: capacities(women, n, men % n) };
    const tables = Array.from({ length: n }, () => []);
    const seats = {};
    let cost = 0;
    for (const p of shuffled(people)) {
      const g = p.gender === 'M' ? 'M' : 'F';
      let pick = -1;
      let pickCost = Infinity;
      for (const t of shuffled([...Array(n).keys()])) {
        if (!cap[g][t]) continue;
        const c = tables[t].reduce((sum, q) => sum + penalty(p.id, q), 0);
        if (c < pickCost) {
          pickCost = c;
          pick = t;
        }
      }
      cap[g][pick] -= 1;
      tables[pick].push(p.id);
      seats[p.id] = pick + 1;
      cost += pickCost;
    }
    cost += improveBySwaps(people, tables, seats, penalty);
    if (cost < bestCost) {
      bestCost = cost;
      best = seats;
    }
  }
  return best;
}

/** 같은 성별 두 사람의 조를 맞바꿔 겹침이 줄어들면 바꾸기를 더 나아지지 않을 때까지 반복. 줄어든 만큼(음수)을 돌려준다 */
function improveBySwaps(people, tables, seats, penalty) {
  const costWith = (id, t, skip) => tables[t].reduce((sum, q) => (q === id || q === skip ? sum : sum + penalty(id, q)), 0);
  let total = 0;
  let improved = true;
  while (improved) {
    improved = false;
    for (let i = 0; i < people.length; i++) {
      for (let j = i + 1; j < people.length; j++) {
        const p = people[i].id;
        const q = people[j].id;
        const a = seats[p] - 1;
        const b = seats[q] - 1;
        if (a === b || people[i].gender !== people[j].gender) continue;
        const delta = costWith(p, b, q) + costWith(q, a, p) - costWith(p, a, q) - costWith(q, b, p);
        if (delta >= 0) continue;
        tables[a][tables[a].indexOf(p)] = q;
        tables[b][tables[b].indexOf(q)] = p;
        seats[p] = b + 1;
        seats[q] = a + 1;
        total += delta;
        improved = true;
      }
    }
  }
  return total;
}

/** 라운드 수만큼 차례로 자리를 만든다 (앞 라운드들을 보고 겹침을 피함) */
function generateSeating(people, n, count) {
  const rounds = [];
  for (let r = 0; r < count; r++) rounds.push({ seats: makeRound(people, n, metCounts(rounds, people)) });
  return rounds.map((r) => r.seats);
}

function tableOptions(selected, n) {
  return (
    `<option value="" ${selected ? '' : 'selected'}>미배정</option>` +
    Array.from({ length: n }, (_, i) => `<option value="${i + 1}" ${selected === i + 1 ? 'selected' : ''}>${i + 1}조</option>`).join('')
  );
}

function seatsData() {
  return drafts.seats ?? { tableCount: S.settings.tableCount, rounds: S.rounds };
}

function viewSeats() {
  const d = seatsData();
  const n = d.tableCount;
  const people = S.participants;
  const byId = Object.fromEntries(people.map((p) => [p.id, p]));
  const placed = (r, p) => Number.isInteger(r.seats[p.id]) && r.seats[p.id] >= 1 && r.seats[p.id] <= n;
  const nameList = (list, g) => (list.length ? list.map((p) => `<span><i class="dot ${g}"></i>${esc(p.name)}</span>`).join('') : '<span class="muted">-</span>');

  // 두 번 이상 같은 조가 되는 짝
  const repeats = { mixed: 0, same: 0 };
  metCounts(d.rounds, people).forEach((c, k) => {
    if (c < 2) return;
    const [a, b] = k.split('|');
    repeats[byId[a].gender === byId[b].gender ? 'same' : 'mixed'] += 1;
  });

  const rounds = d.rounds
    .map((r, ri) => {
      const unassigned = people.filter((p) => !placed(r, p));
      const tiles = Array.from({ length: n }, (_, t) => {
        const at = people.filter((p) => r.seats[p.id] === t + 1);
        const m = at.filter((p) => p.gender === 'M');
        const w = at.filter((p) => p.gender !== 'M');
        return `<div class="table-tile">
          <div class="table-tile-head"><b>${t + 1}조</b><span class="sub">남 ${m.length} · 여 ${w.length}</span></div>
          <div class="names">${nameList(m, 'men')}</div>
          <div class="names">${nameList(w, 'women')}</div>
        </div>`;
      }).join('');
      const isCurrent = !drafts.seats && S.settings.currentRound === ri + 1;
      return `<section class="card round-card">
        <div class="round-head">
          <input data-list="seats" data-r="${ri}" data-f="label" value="${esc(r.label)}" maxlength="20" class="w-label">
          <input data-list="seats" data-r="${ri}" data-f="time" value="${esc(r.time)}" maxlength="30" placeholder="시간 (선택, 예: 19:00 ~ 19:40)">
          ${isCurrent ? '<span class="tag now">진행 중</span>' : ''}
          <button class="btn sm secondary" data-action="round-del" data-r="${ri}" ${d.rounds.length <= 1 ? 'disabled' : ''}>삭제</button>
        </div>
        ${unassigned.length ? `<p class="form-error">조가 없는 참가자: ${unassigned.map((p) => esc(p.name)).join(', ')}</p>` : ''}
        <div class="tables">${tiles}</div>
      </section>`;
    })
    .join('');

  const matrix = people
    .map(
      (p, i) => `<tr>
        <td class="num">${i + 1}</td>
        <td class="nowrap"><i class="dot ${p.gender === 'M' ? 'men' : 'women'}"></i>${esc(p.name)}</td>
        ${d.rounds
          .map((r, ri) => `<td><select class="${placed(r, p) ? '' : 'bad'}" data-list="seats" data-r="${ri}" data-p="${esc(p.id)}" data-f="seat">${tableOptions(r.seats[p.id], n)}</select></td>`)
          .join('')}
      </tr>`,
    )
    .join('');

  return `
    ${editorBar('seats')}
    <section class="card">
      <div class="card-title">자동 배치</div>
      <p class="hint">라운드마다 조별 남녀 수를 고르게 맞추고, 앞 라운드에서 같은 조였던 사람(이성·동성 모두)과는 되도록 다시 만나지 않게 섞어요. 만든 뒤 아래 표에서 사람마다 직접 바꿀 수 있어요.</p>
      <div class="form-grid">
        <label>조 개수<input id="gen-tables" type="number" min="1" max="${MAX_TABLES}" value="${n}"></label>
        <label>라운드 수<input id="gen-rounds" type="number" min="1" max="20" value="${d.rounds.length || 3}"></label>
      </div>
      <button class="btn secondary" data-action="generate">자동 배치 만들기</button>
    </section>
    ${rounds}
    <button class="btn secondary block" data-action="round-add">+ 라운드 추가</button>
    <section class="card">
      <div class="card-title">사람별 배치 <span class="sub">조 ${n}개</span></div>
      <p class="hint">두 번 이상 같은 조가 되는 짝: <b>이성 ${repeats.mixed}쌍 · 동성 ${repeats.same}쌍</b></p>
      <div class="table-wrap"><table class="grid">
        <thead><tr><th>#</th><th>이름</th>${d.rounds.map((r) => `<th>${esc(r.label)}</th>`).join('')}</tr></thead>
        <tbody>${matrix || `<tr><td colspan="${d.rounds.length + 2}" class="muted center">참가자가 없어요</td></tr>`}</tbody>
      </table></div>
    </section>`;
}

/* ───────────────────────── 빙고 현황 ───────────────────────── */

function miniBoard(marked) {
  const set = new Set(marked);
  return `<span class="mini-board">${S.board
    .map((lv, i) => `<i class="lv-${LV_CLASS[lv]} ${set.has(i) ? 'on' : ''}"></i>`)
    .join('')}</span>`;
}

function viewBingo() {
  const rows = S.bingo
    .map((b, i) => {
      const pending = LEVELS.reduce((sum, lv) => sum + b.pending[lv], 0);
      const vers = b.verifications.length
        ? b.verifications
            .map(
              (v) => `<div class="ver">
                <span class="lv-badge lv-${LV_CLASS[v.level]}">${v.level}</span>
                <div class="ver-body"><div>${esc(v.missionText)}</div>
                  <div class="sub">인증: ${esc(v.verifierName)} · ${fmtTime(v.at)} · ${v.cell === null ? '칸 고르기 전' : `${v.cell + 1}번 칸`}</div></div>
                <button class="btn sm secondary" data-action="ver-del" data-id="${esc(v.id)}">삭제</button>
              </div>`,
            )
            .join('')
        : '<p class="muted">인증 기록이 없어요.</p>';
      return `<details class="card bingo-row" data-detail="${esc(b.id)}" ${openDetails.has(b.id) ? 'open' : ''}>
        <summary>
          <span class="rank">${i + 1}</span>
          <span class="name">${esc(b.name)} <span class="dot ${b.gender === 'M' ? 'men' : 'women'}"></span></span>
          ${miniBoard(b.marked)}
          <span class="stat"><b>${b.count}</b>빙고</span>
          <span class="stat muted">✕${b.marked.length}${pending ? ` · 대기${pending}` : ''}</span>
        </summary>
        <div class="ver-list">${vers}</div>
      </details>`;
    })
    .join('');
  return `
    <p class="hint">참가자를 누르면 인증 기록을 볼 수 있어요. 잘못된 인증은 삭제하면 해당 칸도 함께 지워져요.</p>
    ${rows || '<section class="card"><p class="muted">참가자가 없어요.</p></section>'}`;
}

/* ───────────────────────── 추첨 ───────────────────────── */

function viewDraw() {
  const L = S.lottery;
  const order = S.prizes;
  const next = L.nextRank;
  const nthOfRank = next ? order.slice(0, L.draws.length).filter((r) => r === next).length + 1 : 0;
  const totalOfRank = next ? order.filter((r) => r === next).length : 0;
  const last = L.draws[L.draws.length - 1];
  const totalTickets = L.pool.reduce((sum, e) => sum + e.tickets, 0);
  const remainTickets = L.pool.reduce((sum, e) => sum + e.remaining, 0);
  const noTickets = !L.done && remainTickets === 0;
  const drawLabel = L.done ? '추첨 완료' : noTickets ? '남은 추첨권 없음' : `${next}등 추첨하기`;

  const results = [1, 2, 3]
    .map((rank) => {
      const count = order.filter((r) => r === rank).length;
      const winners = L.draws.filter((d) => d.rank === rank);
      const slots = Array.from({ length: count }, (_, i) => (winners[i] ? `<li>${esc(winners[i].name)}</li>` : '<li class="empty">?</li>')).join('');
      return `<div class="prize prize-${rank}"><div class="prize-rank">${rank}등</div><ul>${slots}</ul></div>`;
    })
    .join('');

  const pool = L.pool
    .filter((e) => e.tickets > 0)
    .map(
      (e) => `<tr class="${e.remaining === 0 && L.started ? 'out' : ''}">
        <td>${esc(e.name)} <span class="dot ${e.gender === 'M' ? 'men' : 'women'}"></span></td>
        <td class="num">${e.tickets}장</td>
        <td class="num">${L.started ? `${e.remaining}장` : '-'}</td>
        <td class="num">${remainTickets && e.remaining ? `${Math.round((e.remaining / remainTickets) * 1000) / 10}%` : '-'}</td>
      </tr>`,
    )
    .join('');

  return `
    <section class="stage" id="stage">
      <div class="stage-title">${esc(S.settings.title)} · 행운의 추첨</div>
      <div class="stage-next">${L.done ? '모든 추첨이 끝났어요' : `${next}등 추첨 <small>(${nthOfRank}/${totalOfRank})</small>`}</div>
      <div class="roller ${last ? 'reveal' : ''}" id="roller">${last ? `<span class="roller-rank">${last.rank}등</span><span class="roller-name">${esc(last.name)}</span>` : '?'}</div>
      <button class="btn primary lg" data-action="draw" ${L.done || noTickets || animating ? 'disabled' : ''}>${drawLabel}</button>
      ${noTickets ? `<p class="hint">${L.started ? '추첨권이 남은 사람이 없어 더 뽑을 수 없어요.' : '참가자가 없어 아직 추첨할 수 없어요.'}</p>` : ''}
      <div class="prizes stage-prizes">${results}</div>
      <button class="btn secondary sm" data-action="fullscreen">전체 화면</button>
    </section>

    <section class="card">
      <div class="card-title">추첨권 현황 <span class="sub">${L.started ? `확정 ${totalTickets}장 · 남은 ${remainTickets}장` : `현재 ${totalTickets}장 (미확정)`}</span></div>
      <div class="table-wrap"><table class="grid">
        <thead><tr><th>이름</th><th>추첨권</th><th>남은</th><th>다음 확률</th></tr></thead>
        <tbody>${pool || '<tr><td colspan="4" class="muted center">추첨권을 가진 참가자가 없어요</td></tr>'}</tbody>
      </table></div>
      ${L.started ? '<button class="btn danger" data-action="reset-lottery">추첨 다시 하기 (결과 초기화)</button>' : ''}
    </section>`;
}

async function doDraw() {
  if (animating) return;
  if (!S.lottery.started) {
    const ok = await confirmDialog('첫 추첨을 시작하면 빙고가 마감되고, 지금의 빙고 개수로 추첨권이 확정돼요.\n시작할까요?', { okText: '추첨 시작' });
    if (!ok) return;
  }
  animating = true;
  root.querySelector('[data-action="draw"]')?.setAttribute('disabled', '');
  let res;
  try {
    res = await api('POST', '/api/admin/lottery/draw');
  } catch (err) {
    animating = false;
    renderView();
    toast(err.message, 'error');
    return;
  }
  const roller = document.getElementById('roller');
  if (roller) {
    await spin(roller, res.candidates, Math.max(1500, res.revealInMs - 300));
    roller.innerHTML = `<span class="roller-rank">${res.draw.rank}등</span><span class="roller-name">${esc(res.draw.name)}</span>`;
    roller.classList.add('reveal');
    await sleep(1500);
  }
  animating = false;
  await refresh(true).catch(() => {});
}

async function spin(el, names, ms) {
  const end = performance.now() + ms;
  let delay = 50;
  el.classList.remove('reveal');
  el.classList.add('spinning');
  while (performance.now() < end && el.isConnected) {
    el.textContent = names[Math.floor(Math.random() * names.length)] || '?';
    await sleep(delay);
    delay = end - performance.now() < 1400 ? Math.min(delay * 1.25, 320) : 50;
  }
  el.classList.remove('spinning');
}

/* ───────────────────────── 이벤트 ───────────────────────── */

function ensureDraft(list) {
  if (!drafts[list]) {
    const src = list === 'people' ? S.participants : list === 'missions' ? S.missions : { tableCount: S.settings.tableCount, rounds: S.rounds };
    drafts[list] = structuredClone(src);
  }
  return drafts[list];
}

function onInput(e) {
  const el = e.target;
  const list = el.dataset.list;
  if (!list) return;
  const f = el.dataset.f;
  const d = ensureDraft(list);
  if (list === 'seats') {
    const round = d.rounds[Number(el.dataset.r)];
    if (f === 'label' || f === 'time') round[f] = el.value;
    else if (el.value) round.seats[el.dataset.p] = Number(el.value);
    else delete round.seats[el.dataset.p];
  } else {
    const row = d[Number(el.dataset.i)];
    row[f] = el.type === 'checkbox' ? el.checked : el.value;
  }
  if (el.tagName === 'SELECT') renderView();
  else {
    renderNav();
    const bar = root.querySelector('.editor-bar');
    if (bar && !bar.classList.contains('dirty')) bar.outerHTML = editorBar(list);
  }
}

async function onClick(e) {
  const el = e.target.closest('[data-action]');
  if (!el || el.disabled) return;
  const a = el.dataset.action;
  const list = el.dataset.list;
  try {
    switch (a) {
      case 'tab':
        tab = el.dataset.tab;
        sessionStorage.setItem(TAB_KEY, tab);
        renderView();
        window.scrollTo(0, 0);
        refresh().catch(() => {});
        break;
      case 'logout':
        if (!(await confirmDialog('로그아웃할까요?'))) return;
        await api('POST', '/api/admin/logout').catch(() => {});
        localStorage.removeItem(TOKEN_KEY);
        stopPolling();
        renderLogin();
        break;
      case 'set-round':
        await setSettings({ currentRound: Number(el.dataset.round) });
        break;
      case 'next-round': {
        const nextRound = S.settings.currentRound + 1;
        const label = S.rounds[nextRound - 1]?.label;
        if (await confirmDialog(`${label}(으)로 넘어갈까요?\n참가자 화면에 새 자리가 바로 표시돼요.`, { okText: '넘어가기' })) {
          await setSettings({ currentRound: nextRound });
        }
        break;
      }
      case 'toggle-open': {
        const open = !S.settings.partyOpen;
        if (await confirmDialog(open ? '입장을 허용할까요?\n대기 중인 참가자 화면이 파티 화면으로 바뀌어요.' : '입장을 닫을까요?\n참가자 화면이 모두 대기 화면으로 돌아가요.', { danger: !open, okText: open ? '파티 시작' : '입장 닫기' })) {
          await setSettings({ partyOpen: open });
        }
        break;
      }
      case 'toggle-lock': {
        const lock = !S.settings.bingoLocked;
        if (await confirmDialog(lock ? '빙고를 마감할까요?\n더 이상 인증하거나 칸을 지울 수 없어요.' : '빙고를 다시 열까요?', { danger: lock })) {
          await setSettings({ bingoLocked: lock });
        }
        break;
      }
      case 'save-info':
        await setSettings({ title: root.querySelector('#set-title').value, date: root.querySelector('#set-date').value });
        toast('저장했어요');
        break;
      case 'print-qr':
        printEntryQr();
        break;
      case 'simulate-bingo':
        if (await confirmDialog('모든 참가자의 빙고판을 무작위로 채울까요?\n지금까지의 인증 · 빙고 · 추첨 기록은 지워져요.', { title: '추첨 테스트', okText: '채우기' })) {
          const r = await api('POST', '/api/admin/simulate-bingo');
          toast(`${r.withBingo}명이 빙고를 만들었어요 · 추첨권 ${r.totalTickets}장`);
          await refresh(true);
        }
        break;
      case 'reset-game':
        if (await confirmDialog('모든 미션 인증 · 빙고 · 추첨 기록을 지울까요?\n되돌릴 수 없어요.', { okText: '초기화', danger: true })) {
          await api('POST', '/api/admin/reset-game');
          toast('게임 기록을 초기화했어요');
          await refresh(true);
        }
        break;
      case 'row-add':
        ensureDraft(list).push(list === 'people' ? { id: null, name: '', gender: 'M', phone4: '' } : { id: null, level: '하', text: '', together: true });
        renderView();
        root.querySelector(`tbody tr:last-child input`)?.focus();
        break;
      case 'row-del':
        ensureDraft(list).splice(Number(el.dataset.i), 1);
        renderView();
        break;
      case 'bulk':
        applyBulk(list, el.dataset.mode);
        break;
      case 'revert':
        drafts[list] = null;
        renderView();
        break;
      case 'save':
        await saveDraft(list);
        break;
      case 'generate':
        await generateSeats();
        break;
      case 'round-add': {
        const d = ensureDraft('seats');
        d.rounds.push({ label: `${d.rounds.length + 1}라운드`, time: '', seats: makeRound(S.participants, d.tableCount, metCounts(d.rounds, S.participants)) });
        renderView();
        break;
      }
      case 'round-del': {
        const d = ensureDraft('seats');
        const r = d.rounds[Number(el.dataset.r)];
        if (await confirmDialog(`${r.label}을(를) 삭제할까요?`, { danger: true, okText: '삭제' })) {
          d.rounds.splice(Number(el.dataset.r), 1);
          renderView();
        }
        break;
      }
      case 'ver-del':
        if (await confirmDialog('이 인증 기록을 삭제할까요?\n이 인증으로 지운 칸도 다시 비워져요.', { danger: true, okText: '삭제' })) {
          await api('DELETE', `/api/admin/verifications/${encodeURIComponent(el.dataset.id)}`);
          toast('삭제했어요');
          await refresh(true);
        }
        break;
      case 'draw':
        await doDraw();
        break;
      case 'reset-lottery':
        if (await confirmDialog('추첨 결과를 모두 지우고 처음부터 다시 할까요?\n(빙고 마감 상태는 그대로예요)', { danger: true, okText: '다시 하기' })) {
          await api('POST', '/api/admin/lottery/reset');
          await refresh(true);
        }
        break;
      case 'fullscreen': {
        const stage = document.getElementById('stage');
        if (document.fullscreenElement) document.exitFullscreen();
        else (stage.requestFullscreen || stage.webkitRequestFullscreen)?.call(stage);
        break;
      }
      default:
        break;
    }
  } catch (err) {
    toast(err.message, 'error');
  }
}

async function setSettings(patch) {
  await api('PUT', '/api/admin/settings', patch);
  await refresh(true);
}

function applyBulk(list, mode) {
  const textarea = root.querySelector(`#bulk-${list}`);
  const { rows, errors } = list === 'people' ? parsePeople(textarea.value) : parseMissions(textarea.value);
  if (errors.length) {
    openModal(`<h3 class="sheet-title">형식을 확인해 주세요</h3><ul class="error-list">${errors.map((x) => `<li>${esc(x)}</li>`).join('')}</ul><button class="btn primary block" data-close>확인</button>`);
    return;
  }
  if (!rows.length) {
    toast('붙여넣은 내용이 없어요', 'error');
    return;
  }
  const d = ensureDraft(list);
  if (mode === 'replace') d.splice(0, d.length, ...rows);
  else d.push(...rows);
  renderView();
  toast(`${rows.length}줄을 표에 반영했어요. ‘저장’을 눌러야 적용돼요.`);
}

async function saveDraft(list) {
  const d = drafts[list];
  if (!d) return;
  if (list === 'people') await api('PUT', '/api/admin/participants', { participants: d });
  else if (list === 'missions') await api('PUT', '/api/admin/missions', { missions: d });
  else await api('PUT', '/api/admin/rounds', d);
  drafts[list] = null;
  toast('저장했어요');
  await refresh(true);
}

async function generateSeats() {
  const n = Number(root.querySelector('#gen-tables').value);
  const count = Number(root.querySelector('#gen-rounds').value);
  if (!Number.isInteger(n) || n < 1 || n > MAX_TABLES) throw new Error(`조 개수는 1~${MAX_TABLES} 사이로 입력해 주세요.`);
  if (!Number.isInteger(count) || count < 1 || count > 20) throw new Error('라운드 수는 1~20 사이로 입력해 주세요.');
  if (!(await confirmDialog('지금 자리 배치를 새 자동 배치로 덮어쓸까요?\n(‘저장’을 눌러야 적용돼요)', { okText: '만들기' }))) return;
  const prev = seatsData().rounds;
  const seating = generateSeating(S.participants, n, count);
  drafts.seats = {
    tableCount: n,
    rounds: seating.map((seats, r) => ({
      label: prev[r]?.label || `${r + 1}라운드`,
      time: prev[r]?.time || '',
      seats,
    })),
  };
  renderView();
}
