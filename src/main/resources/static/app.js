import { createApi, esc, toast, openModal, confirmDialog, icon, treeArt, LEVELS, LV_CLASS, overlayHost } from './common.js';
import { startScanner, extractToken, cameraErrorMessage } from './scanner.js';

const TOKEN_KEY = 'sp_token';
const TAB_KEY = 'sp_tab';
const PENDING_KEY = 'sp_pending_verify';
const FOLD_KEY = 'sp_mission_fold';
const SURVEY_POPUP_KEY = 'sp_survey_popup';
const POLL_MS = 4000;
const TABS = [
  ['seat', icon.seat, '자리'],
  ['bingo', icon.grid, '빙고'],
  ['draw', icon.gift, '추첨'],
];

const root = document.getElementById('app');
const api = createApi(TOKEN_KEY, () => {
  stopPolling();
  state = null;
  renderLogin('다시 로그인해 주세요.');
});

let state = null;
let stateKey = '';
let tab = TABS.some(([k]) => k === localStorage.getItem(TAB_KEY)) ? localStorage.getItem(TAB_KEY) : 'seat';
let pollTimer = null;
let surveyPopup = null;
// 미션 목록 접기/펴기 상태. 키: 난이도(예: '하') 또는 'done:하'(완료한 미션). 값이 없으면 기본값을 쓴다.
const fold = (() => {
  try {
    return JSON.parse(sessionStorage.getItem(FOLD_KEY)) || {};
  } catch {
    return {};
  }
})();

// 휴대폰 기본 카메라로 인증 QR을 찍으면 /v/<token> 으로 들어온다 → 로그인 후 자동 인증
const deepLink = location.pathname.match(/^\/v\/([A-Za-z0-9_-]{6,64})\/?$/);
if (deepLink) {
  sessionStorage.setItem(PENDING_KEY, deepLink[1]);
  history.replaceState(null, '', '/');
}

root.addEventListener('click', onClick);
document.addEventListener('visibilitychange', () => {
  if (!document.hidden && state) refresh().catch(() => {});
});
boot();

/* ───────────────────────── 흐름 ───────────────────────── */

async function boot() {
  if (!localStorage.getItem(TOKEN_KEY)) return renderLogin();
  try {
    await refresh(true);
  } catch (e) {
    if (e.status === 401) return undefined;
    root.innerHTML = `<div class="center-screen"><p>${esc(e.message)}</p><button class="btn primary" onclick="location.reload()">다시 시도</button></div>`;
    return undefined;
  }
  startPolling();
  return handlePendingVerify();
}

async function refresh(force = false) {
  const next = await api('GET', '/api/state');
  const key = JSON.stringify(next);
  const screen = document.getElementById(next.open ? 'view' : 'waiting');
  if (!force && key === stateKey && screen) {
    showSurveyPopup(); // 다른 창 때문에 미뤄 둔 팝업을 다시 시도
    return;
  }
  state = next;
  stateKey = key;
  showSurveyPopup();
  // 관리자가 입장을 허용하기 전까지는 대기 화면만 보여 준다
  if (!next.open) {
    renderWaiting();
    return;
  }
  const wasWaiting = !!document.getElementById('waiting');
  if (!document.getElementById('view')) renderShell();
  renderView();
  if (wasWaiting) toast('파티가 시작됐어요! 즐거운 시간 보내세요', 'party');
}

function startPolling() {
  stopPolling();
  pollTimer = setInterval(() => {
    if (!document.hidden) refresh().catch(() => {});
  }, POLL_MS);
}

function stopPolling() {
  clearInterval(pollTimer);
  pollTimer = null;
}

async function logout() {
  await api('POST', '/api/logout').catch(() => {});
  localStorage.removeItem(TOKEN_KEY);
  // 다음 사람은 기본(모두 접힘) 상태로 시작
  Object.keys(fold).forEach((k) => delete fold[k]);
  sessionStorage.removeItem(FOLD_KEY);
  stopPolling();
  state = null;
  stateKey = '';
  renderLogin();
}

async function handlePendingVerify() {
  const token = sessionStorage.getItem(PENDING_KEY);
  if (!token) return;
  sessionStorage.removeItem(PENDING_KEY);
  await confirmToken(token);
}

/* ───────────────────────── 화면 ───────────────────────── */

async function renderLogin(message = '') {
  const pending = sessionStorage.getItem(PENDING_KEY);
  root.innerHTML = `
    <div class="login">
      <div class="login-art">${treeArt}</div>
      <p class="eyebrow center" data-date>2026.12.19</p>
      <h1 class="login-title" data-title>SOLO PARTY</h1>
      <p class="lead center">${pending ? '로그인하면 QR 인증이 바로 이어서 진행돼요' : '이름과 휴대폰 뒷번호로 입장해 주세요'}</p>
      <form class="login-form" novalidate>
        <label class="field"><span>이름</span>
          <input name="name" autocomplete="off" placeholder="김솔로" required>
        </label>
        <label class="field"><span>휴대폰 뒷번호 4자리</span>
          <input name="phone4" type="password" inputmode="numeric" pattern="[0-9]*" maxlength="4" placeholder="••••" autocomplete="off" required>
        </label>
        <p class="form-error">${esc(message)}</p>
        <button class="btn primary block lg" type="submit">입장하기</button>
      </form>
      <p class="credit">© 2026 임기현 · <a href="https://github.com/paraguayrussianblue" target="_blank" rel="noopener">GitHub</a></p>
    </div>`;

  const form = root.querySelector('form');
  const errorEl = form.querySelector('.form-error');
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const name = form.name.value.trim();
    const phone4 = form.phone4.value.trim();
    if (!name || !/^\d{4}$/.test(phone4)) {
      errorEl.textContent = '이름과 휴대폰 뒷번호 4자리를 입력해 주세요.';
      return;
    }
    const btn = form.querySelector('button');
    btn.disabled = true;
    try {
      const { token } = await api('POST', '/api/login', { name, phone4 });
      localStorage.setItem(TOKEN_KEY, token);
      // 화면은 refresh() 가 성공했을 때 바꾼다. 먼저 비우면 통신이 끊겼을 때 빈 화면에 갇힌다
      await refresh(true);
      startPolling();
      await handlePendingVerify();
    } catch (err) {
      errorEl.textContent = err.message;
      btn.disabled = false;
    }
  });

  try {
    const info = await api('GET', '/api/public');
    const t = root.querySelector('[data-title]');
    if (t) t.textContent = info.title;
    const d = root.querySelector('[data-date]');
    if (d) d.textContent = info.date;
  } catch {
    /* 무시 */
  }
}

/** 입장 허용 전 대기 화면. 폴링으로 열림을 감지하면 refresh() 가 본 화면으로 바꾼다. */
function renderWaiting() {
  if (!document.getElementById('waiting')) {
    root.innerHTML = `
      <div class="login waiting" id="waiting">
        <div class="login-art">${treeArt}</div>
        <p class="eyebrow center" data-date></p>
        <h1 class="login-title" data-title></h1>
        <p class="lead center"><b data-myname></b>님, 입장 확인됐어요!</p>
        <section class="card waiting-card">
          <span class="waiting-dots" aria-hidden="true"><i></i><i></i><i></i></span>
          <h2>곧 파티가 시작돼요</h2>
          <p class="card-text">파티가 시작되면 이 화면이 자동으로 바뀌어요.<br>화면을 켜 둔 채로 잠시만 기다려 주세요.</p>
        </section>
        <button class="btn secondary block" data-action="logout">내 이름이 아니에요 · 다시 로그인</button>
        <p class="credit">© 2026 임기현 · <a href="https://github.com/paraguayrussianblue" target="_blank" rel="noopener">GitHub</a></p>
      </div>`;
  }
  root.querySelector('[data-title]').textContent = state.party.title;
  root.querySelector('[data-date]').textContent = state.party.date;
  root.querySelector('[data-myname]').textContent = state.me.name;
}

function renderShell() {
  root.innerHTML = `
    <header class="appbar">
      <div class="appbar-title"><span class="appbar-star" aria-hidden="true"></span><span data-brand></span></div>
      <div class="appbar-actions">
        <button class="icon-btn" data-action="scan" aria-label="인증해주기 (QR 스캔)">${icon.scan}</button>
        <button class="name-btn" data-action="logout"><span data-myname></span>님</button>
      </div>
    </header>
    <main id="view" class="view"></main>
    <nav class="tabbar">
      ${TABS.map(([k, ic, label]) => `<button data-action="tab" data-tab="${k}">${ic}<span>${label}</span></button>`).join('')}
    </nav>`;
}

function renderView() {
  if (!state) return;
  root.querySelector('[data-brand]').textContent = state.party.title;
  root.querySelector('[data-myname]').textContent = state.me.name;
  root.querySelectorAll('.tabbar button').forEach((b) => b.classList.toggle('active', b.dataset.tab === tab));
  // 참여 조사에 아직 답하지 않았으면 자리 탭에 점을 찍어 알린다
  const surveyDue = state.survey.open && state.survey.join == null;
  root.querySelector('.tabbar [data-tab="seat"]')?.classList.toggle('has-dot', surveyDue);
  const view = document.getElementById('view');
  view.innerHTML = tab === 'seat' ? viewSeat(state) : tab === 'bingo' ? viewBingo(state) : viewDraw(state);
}

/* ── 자리 ── */

function personRow(p) {
  return `<li class="person">
    <span class="person-name">${esc(p.name)}</span>
    ${p.isMe ? '<span class="me-pill">나</span>' : ''}
    <span class="person-sex">${p.gender === 'M' ? '남' : '여'}</span>
  </li>`;
}

function namesLine(list, g) {
  if (!list.length) return '<span class="muted">-</span>';
  return list.map((p) => `<span class="${p.isMe ? 'me' : ''}"><i class="dot ${g}"></i>${esc(p.name)}</span>`).join('');
}

/** 3라운드 이후(자율 참여) 참여 조사. 관리자가 조사를 연 동안만 보이고, 마감 전까지 답을 바꿀 수 있다 */
function surveyCard(s) {
  const { open, join } = s.survey;
  if (!open) return '';
  const answered = join != null;
  return `<section class="card survey">
    <div class="card-head"><h2>3라운드 이후 참여 조사</h2>${answered ? '<span class="card-meta">응답 완료</span>' : ''}</div>
    <p class="survey-q">3라운드 이후는 <b>자율 참여</b>예요.<br>함께하실 건가요?</p>
    <div class="survey-btns">
      <button class="btn lg ${join === true ? 'primary' : 'secondary'}" data-action="survey" data-join="true" aria-pressed="${join === true}">참여할게요</button>
      <button class="btn lg ${join === false ? 'primary' : 'secondary'}" data-action="survey" data-join="false" aria-pressed="${join === false}">참여 안 할게요</button>
    </div>
    ${answered ? '<p class="hint">마감 전까지 언제든 바꿀 수 있어요.</p>' : ''}
  </section>`;
}

function viewSeat(s) {
  const st = s.seating;

  if (!st.round) {
    return `
      <section class="hero">
        <p class="eyebrow">자리 배치</p>
        <h1>자리는 곧<br>공개돼요</h1>
        <p class="lead">진행자의 안내를 기다려 주세요.</p>
      </section>
      ${surveyCard(s)}`;
  }

  const steps = Array.from({ length: st.roundCount }, (_, i) => {
    const n = i + 1;
    const cls = n === st.currentRound ? 'current' : n < st.currentRound ? 'done' : '';
    return `<li class="${cls}">${n}라운드</li>`;
  }).join('');

  const roundTitle = `${esc(st.round.label)}${st.round.time ? ` · ${esc(st.round.time)}` : ''}`;
  const mine = st.round.tables.find((t) => t.no === st.myTable);

  const hero = mine
    ? `<section class="hero">
        <p class="eyebrow">${roundTitle}</p>
        <h1>${esc(s.me.name)}님의 자리는<br><em>${mine.no}조</em>예요</h1>
      </section>`
    : st.myTable === 0
    ? `<section class="hero">
        <p class="eyebrow">${roundTitle}</p>
        <h1>이번 라운드에는<br>자리가 없어요</h1>
        <p class="lead">함께하는 라운드가 되면 자리가 표시돼요.</p>
      </section>`
    : `<section class="hero">
        <p class="eyebrow">${roundTitle}</p>
        <h1>아직 조가<br>배정되지 않았어요</h1>
        <p class="lead">진행자에게 문의해 주세요.</p>
      </section>`;

  const myCard = mine
    ? `<section class="card">
        <div class="card-head"><h2>${mine.no}조 멤버</h2><span class="card-meta">${mine.men.length + mine.women.length}명</span></div>
        <ul class="people">${[...mine.men, ...mine.women].map(personRow).join('')}</ul>
      </section>`
    : '';

  const tables = st.round.tables
    .map(
      (t) => `<div class="table-tile ${t.no === st.myTable ? 'mine' : ''}">
        <div class="table-tile-head"><b>${t.no}조</b>${t.no === st.myTable ? '<span class="me-pill">내 자리</span>' : ''}</div>
        <div class="names">${namesLine(t.men, 'men')}</div>
        <div class="names">${namesLine(t.women, 'women')}</div>
      </div>`,
    )
    .join('');

  const history = st.history.length
    ? `<section class="card">
        <div class="card-head"><h2>지난 라운드</h2></div>
        <ul class="kv">${st.history
          .map((h) => `<li><span>${esc(h.label)}${h.time ? ` <small>${esc(h.time)}</small>` : ''}</span><b>${h.table ? `${h.table}조` : '-'}</b></li>`)
          .join('')}</ul>
      </section>`
    : '';

  return `
    ${hero}
    ${surveyCard(s)}
    <ol class="stepper">${steps}</ol>
    ${myCard}
    <section class="card">
      <div class="card-head"><h2>전체 자리</h2><span class="card-meta"><i class="dot men"></i>남 <i class="dot women"></i>여</span></div>
      <div class="tables">${tables}</div>
    </section>
    ${history}`;
}

/* ── 빙고 ── */

/** 빙고 개수 → 추첨권 수. 서버 GameRules.ticketsFor 와 같은 표 */
const TICKET_TIERS = [
  { min: 0, max: 0, label: '0빙고', tickets: 1 },
  { min: 1, max: 2, label: '1~2빙고', tickets: 2 },
  { min: 3, max: 7, label: '3~7빙고', tickets: 3 },
  { min: 8, max: 8, label: '8빙고 (올빙고)', tickets: 5 },
];
const tierOf = (bingo) => TICKET_TIERS.find((t) => bingo >= t.min && bingo <= t.max) ?? TICKET_TIERS[0];

/** 다음 단계까지 남은 빙고 안내. 마지막 단계면 빈 문자열 */
function nextTierHint(bingo) {
  const i = TICKET_TIERS.indexOf(tierOf(bingo));
  const next = TICKET_TIERS[i + 1];
  return next ? `${next.min - bingo}빙고 더 하면 추첨권 ${next.tickets}장` : '';
}

function ticketTable(bingo) {
  const cur = tierOf(bingo);
  const rows = TICKET_TIERS.map((t) => `<li class="tier-row ${t === cur ? 'me' : ''}">
      <span>${t.label}</span><b>${t.tickets}장</b>${t === cur ? '<em>지금</em>' : ''}
    </li>`).join('');
  return `<ul class="tiers">${rows}</ul>`;
}

function viewBingo(s) {
  const b = s.bingo;
  const tickets = tierOf(b.count).tickets;
  const hint = b.locked ? '' : nextTierHint(b.count);
  const marked = new Set(b.marked);
  const lineCells = new Set(b.lines.flat());

  const cells = b.layout
    .map((lv, i) => {
      const isMarked = marked.has(i);
      const pickable = !b.locked && !isMarked && b.pending[lv] > 0;
      const cls = ['cell', `lv-${LV_CLASS[lv]}`, isMarked && 'marked', lineCells.has(i) && 'in-line', pickable && 'pickable']
        .filter(Boolean)
        .join(' ');
      return `<button class="${cls}" data-action="cell" data-cell="${i}" ${pickable ? '' : 'disabled'} aria-label="${lv} 칸${isMarked ? ' (지움)' : ''}">
        <span class="cell-lv">${lv}</span>${isMarked ? `<span class="cell-mark">${icon.x}</span>` : ''}
      </button>`;
    })
    .join('');

  const notices = b.locked
    ? `<div class="notice muted-notice">${icon.alert}<span>빙고가 마감되었어요. 더 이상 인증하거나 칸을 지울 수 없어요.</span></div>`
    : LEVELS.filter((lv) => b.pending[lv] > 0)
        .map(
          (lv) => `<div class="notice lv-${LV_CLASS[lv]}">${icon.check}<span><b>${lv}</b> 미션 인증 완료! 반짝이는 <b>‘${lv}’</b> 칸${b.pending[lv] > 1 ? ` ${b.pending[lv]}개를` : ' 하나를'} 골라 주세요.</span></div>`,
        )
        .join('');

  const sections = LEVELS.map((lv) => {
    const ms = s.missions.filter((m) => m.level === lv);
    if (!ms.length) return '';
    const full = b.available[lv] <= 0;
    // 기본은 접힘. 사용자가 펴면 그 상태를 유지한다.
    const open = fold[lv] ?? false;
    const todo = ms.filter((m) => !m.done);
    const done = ms.filter((m) => m.done);
    const doneOpen = fold[`done:${lv}`] ?? false;
    const body = open
      ? `<ul class="rows">${todo.map((m) => missionRow(m, b.locked || full)).join('')}</ul>
        ${done.length ? `<button class="fold-done" data-action="fold" data-fold="done:${lv}" aria-expanded="${doneOpen}">
          완료한 미션 ${done.length}개 <span class="fold-chev ${doneOpen ? 'open' : ''}">${icon.chevron}</span></button>
          ${doneOpen ? `<ul class="rows done-rows">${done.map((m) => missionRow(m, true)).join('')}</ul>` : ''}` : ''}`
      : '';
    return `<section class="card fold-card ${open ? 'open' : ''}">
      <button class="card-head fold-head" data-action="fold" data-fold="${lv}" aria-expanded="${open}">
        <h2><span class="lv-tag lv-${LV_CLASS[lv]}">${lv}</span>난이도 미션 <small class="fold-count">${done.length}/${ms.length}</small></h2>
        <span class="card-meta">${open ? '접기' : '펼쳐보기'}<span class="fold-chev ${open ? 'open' : ''}">${icon.chevron}</span></span>
      </button>
      ${body}
    </section>`;
  }).join('');

  return `
    <section class="hero">
      <p class="eyebrow">미션 빙고</p>
      <h1>${b.count ? `<em>${b.count}빙고</em> 완성!` : '첫 빙고에<br>도전해 보세요'}</h1>
      <p class="lead">${b.count ? `지금 추첨권 ${tickets}장이에요` : `기본 추첨권 ${tickets}장 · 미션을 하고 상대에게 인증받으면 해당 난이도 칸을 지울 수 있어요`}${hint ? `<br><strong>${hint}</strong>` : ''}</p>
    </section>
    ${notices}
    <section class="card board-card">
      <div class="board">${cells}</div>
      <div class="board-legend">
        <span><i class="sw lv-lo"></i>하 4칸</span><span><i class="sw lv-mid"></i>중 4칸</span><span><i class="sw lv-hi"></i>상 1칸</span>
      </div>
    </section>
    <div class="cta">
      <button class="btn primary block lg" data-action="scan" ${b.locked ? 'disabled' : ''}>${icon.scan}인증해주기</button>
      <p class="caption">상대가 미션을 했다면, 상대가 띄운 QR을 스캔해 주세요</p>
    </div>
    ${s.missions.length ? togetherGuide() : ''}
    ${sections || '<section class="card"><p class="card-text">아직 등록된 미션이 없어요.</p></section>'}`;
}

/** 함께 인증 안내: 예외(혼자 인증)만 따로 표시하므로 규칙을 한 번 짚어 준다 */
function togetherGuide() {
  return `<div class="notice together-notice"><span>
    ${modePill(true)} 상대도 칸을 받아요 <span class="guide-sep">·</span> ${modePill(false)} 나만 받아요</span></div>`;
}

/** 미션마다 붙는 작은 표시: 함께 인증 / 혼자 인증 */
function modePill(together) {
  return together ? '<span class="mode-pill together">함께</span>' : '<span class="mode-pill solo">혼자</span>';
}

function missionRow(m, disabled) {
  if (m.done) {
    return `<li class="row done">
      <div class="row-main"><p class="row-title">${modePill(m.together)}${esc(m.text)}</p><p class="row-sub">${esc(m.verifierName)}님이 인증</p></div>
      <span class="done-mark" aria-label="인증 완료">${icon.check}</span>
    </li>`;
  }
  return `<li class="row">
    <div class="row-main"><p class="row-title">${modePill(m.together)}${esc(m.text)}</p></div>
    <button class="btn tinted sm" data-action="request" data-mission="${esc(m.id)}" ${disabled ? 'disabled' : ''}>인증받기</button>
  </li>`;
}

/* ── 추첨 ── */

function viewDraw(s) {
  const l = s.lottery;
  const pct = l.totalTickets ? Math.round((l.myTickets / l.totalTickets) * 1000) / 10 : 0;
  const myWins = l.results.filter((r) => r.isMe);
  const allRevealed = l.done && l.results.length === l.prizes.length;
  const status = !l.started ? '추첨 전' : allRevealed ? '추첨 완료' : '추첨 중';

  const prizes = [1, 2, 3]
    .map((rank) => {
      const count = l.prizes.filter((p) => p === rank).length;
      if (!count) return '';
      const winners = l.results.filter((r) => r.rank === rank);
      const chips = Array.from({ length: count }, (_, i) => {
        const w = winners[i];
        return w ? `<span class="chip ${w.isMe ? 'me' : ''}">${esc(w.name)}</span>` : '<span class="chip empty">?</span>';
      }).join('');
      return `<li class="prize-row"><span class="rank-badge r${rank}">${rank}등</span><div class="chips">${chips}</div></li>`;
    })
    .join('');

  const rule = '뽑힌 추첨권은 다시 넣지 않아요. 남은 추첨권으로 또 당첨될 수 있어요.';
  const nextHint = nextTierHint(s.bingo.count);

  return `
    <section class="hero">
      <p class="eyebrow">행운의 추첨</p>
      <h1>내 추첨권<br><em>${l.myTickets}장</em></h1>
      <p class="lead">${l.started ? '추첨 시작 시점의 빙고 개수로 확정됐어요' : `지금 ${s.bingo.count}빙고 기준이에요. ${nextHint || '최대 추첨권이에요'}`}${l.totalTickets ? ` · 전체 ${l.totalTickets}장 중 ${pct}%` : ''}</p>
    </section>
    ${myWins.length ? `<section class="card win-card">
      <p class="win-rank">${myWins.map((w) => `${w.rank}등`).join(' · ')} 당첨</p>
      <h2>축하해요!</h2>
      <p class="card-text">진행자에게 상품을 받아 가세요.</p>
    </section>` : ''}
    <section class="card">
      <div class="card-head"><h2>당첨자</h2><span class="card-meta">${status}</span></div>
      <ul class="prizes">${prizes}</ul>
    </section>
    <section class="card">
      <div class="card-head"><h2>빙고별 추첨권</h2></div>
      ${ticketTable(s.bingo.count)}
    </section>
    <section class="card">
      <div class="card-head"><h2>추첨 방법</h2></div>
      <ul class="bullets">
        <li>추첨권이 많을수록 당첨 확률이 높아요</li>
        <li>3등 3명 → 2등 2명 → 1등 1명 순서로 뽑아요</li>
        <li>${rule}</li>
      </ul>
    </section>`;
}

/* ───────────────────────── 동작 ───────────────────────── */

async function onClick(e) {
  const el = e.target.closest('[data-action]');
  if (!el || el.disabled) return;
  const action = el.dataset.action;
  if (action === 'tab') {
    tab = el.dataset.tab;
    localStorage.setItem(TAB_KEY, tab);
    renderView();
    window.scrollTo(0, 0);
  } else if (action === 'logout') {
    if (await confirmDialog('다음에 다시 들어올 때는 이름과 뒷번호를 다시 입력해야 해요.', { title: '로그아웃할까요?', okText: '로그아웃' })) logout();
  } else if (action === 'scan') {
    openScanner();
  } else if (action === 'request') {
    requestVerify(el.dataset.mission);
  } else if (action === 'fold') {
    const key = el.dataset.fold;
    fold[key] = el.getAttribute('aria-expanded') !== 'true';
    sessionStorage.setItem(FOLD_KEY, JSON.stringify(fold));
    renderView();
  } else if (action === 'cell') {
    pickCell(Number(el.dataset.cell));
  } else if (action === 'survey') {
    answerSurvey(el.dataset.join === 'true');
  }
}

/**
 * 참여 조사가 열렸는데 아직 답하지 않았으면, 어느 탭에 있든 팝업을 한 번 띄운다.
 * 닫으면 이번 조사 동안은 다시 띄우지 않는다 (자리 탭 카드와 빨간 점은 남는다).
 * 다른 창(인증 QR 등)이 떠 있으면 겹치지 않게 다음 갱신 때 다시 시도한다.
 */
function showSurveyPopup() {
  if (!state.survey.open) sessionStorage.removeItem(SURVEY_POPUP_KEY); // 다시 열리면 또 띄운다
  const due = state.open && state.survey.open && state.survey.join == null;
  if (!due) {
    surveyPopup?.close();
    return;
  }
  if (surveyPopup || sessionStorage.getItem(SURVEY_POPUP_KEY) === state.me.id) return;
  if (document.querySelector('.sheet-backdrop, .celebrate')) return;
  sessionStorage.setItem(SURVEY_POPUP_KEY, state.me.id);
  surveyPopup = openModal(
    `<h3 class="sheet-title">3라운드 이후 참여 조사</h3>
     <p class="sheet-text">3라운드 이후는 <b>자율 참여</b>예요.<br>함께하실 건가요?</p>
     <div class="survey-btns">
       <button class="btn lg primary" data-join="true">참여할게요</button>
       <button class="btn lg secondary" data-join="false">참여 안 할게요</button>
     </div>
     <button class="btn secondary block" data-close>나중에 답할게요</button>`,
    { onClose: () => (surveyPopup = null) },
  );
  surveyPopup.el.addEventListener('click', (e) => {
    const b = e.target.closest('[data-join]');
    if (!b) return;
    surveyPopup.close();
    answerSurvey(b.dataset.join === 'true');
  });
}

async function answerSurvey(join) {
  try {
    await api('POST', '/api/survey', { join });
    toast(join ? '참여로 응답했어요. 함께해요!' : '불참으로 응답했어요.');
  } catch (err) {
    toast(err.message, 'error');
  }
  await refresh(true).catch(() => {});
}

async function pickCell(cell) {
  const lv = state.bingo.layout[cell];
  const ok = await confirmDialog('표시한 칸은 되돌릴 수 없어요.', { title: `이 ‘${lv}’ 칸을 지울까요?`, okText: '지우기' });
  if (!ok) return;
  try {
    const r = await api('POST', '/api/bingo/mark', { cell });
    await refresh(true);
    if (r.newLines > 0) {
      toast(`빙고! 지금 ${r.bingo}빙고 · 추첨권 ${tierOf(r.bingo).tickets}장`, 'party');
      document.querySelector('.board')?.classList.add('line-pop');
    } else {
      toast('칸을 지웠어요');
    }
  } catch (err) {
    toast(err.message, 'error');
  }
}

function resultHtml(kind, title, body, actions, emoji = '🎁') {
  const mark = kind === 'ok' ? icon.check : kind === 'time' ? icon.clock : kind === 'santa' ? '🎅' : kind === 'gift' ? emoji : icon.alert;
  return `<div class="result">
    <div class="result-icon ${kind}">${mark}</div>
    <h3 class="sheet-title">${title}</h3>
    <p class="sheet-text">${body}</p>
    ${actions}
  </div>`;
}

/* ── '상' 미션(애프터 잡기) 성공 축하 ── */
const TOP_LEVEL = '상';
const CONFETTI_COLORS = ['#d63c3c', '#1d7a54', '#dd9d2e', '#f29bb5', '#ffffff'];

const HEARTS = ['💕', '💖', '❤️', '💗', '💘'];

/**
 * '상' 미션(애프터) 성공 전용 전체 화면 축하.
 * 크리스마스 배경 + 하트가 떠오르고 색종이가 쏟아진 뒤, 문구와 버튼이 차례로 나타난다.
 */
function celebrate({ emoji, title, body, goBoard }) {
  const reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  const hearts = reduce ? '' : Array.from({ length: 36 }, () => {
    const style = [
      `left:${Math.random() * 100}%`,
      `font-size:${Math.round(18 + Math.random() * 26)}px`,
      `animation-delay:${(Math.random() * 2.2).toFixed(2)}s`,
      `animation-duration:${(3 + Math.random() * 2.5).toFixed(2)}s`,
      `--sway:${Math.round(Math.random() * 80 - 40)}px`,
    ].join(';');
    return `<i style="${style}">${HEARTS[Math.floor(Math.random() * HEARTS.length)]}</i>`;
  }).join('');
  const el = document.createElement('div');
  el.className = `celebrate ${reduce ? 'no-motion' : ''}`;
  el.setAttribute('role', 'dialog');
  el.setAttribute('aria-modal', 'true');
  el.innerHTML = `
    <div class="celebrate-hearts" aria-hidden="true">${hearts}</div>
    <div class="celebrate-body">
      <div class="celebrate-emoji">${emoji}</div>
      <p class="celebrate-kicker">애프터 성공</p>
      <h2 class="celebrate-title">${title}</h2>
      <p class="celebrate-text">${body}</p>
      <div class="celebrate-actions">
        ${goBoard
          ? '<button class="btn block lg celebrate-btn" data-go-board>칸 고르러 가기</button>'
          : '<button class="btn block lg celebrate-btn" data-close>확인</button>'}
      </div>
    </div>`;
  overlayHost().appendChild(el);
  document.body.classList.add('modal-open');
  const close = () => {
    el.classList.add('leaving');
    setTimeout(() => {
      el.remove();
      if (!document.querySelector('.sheet-backdrop, .celebrate')) document.body.classList.remove('modal-open');
    }, 250);
  };
  el.querySelector('[data-close]')?.addEventListener('click', close);
  el.querySelector('[data-go-board]')?.addEventListener('click', () => {
    close();
    tab = 'bingo';
    localStorage.setItem(TAB_KEY, tab);
    renderView();
    document.querySelector('.board')?.scrollIntoView({ behavior: 'smooth', block: 'center' });
  });
  confetti();
  setTimeout(confetti, 1200);
}

/** 화면 위에서 색종이를 2~3초 뿌린다. 움직임 줄이기 설정이면 생략 */
function confetti() {
  if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  const layer = document.createElement('div');
  layer.className = 'confetti';
  layer.setAttribute('aria-hidden', 'true');
  layer.innerHTML = Array.from({ length: 70 }, () => {
    const color = CONFETTI_COLORS[Math.floor(Math.random() * CONFETTI_COLORS.length)];
    const style = [
      `left:${Math.random() * 100}%`,
      `background:${color}`,
      `animation-delay:${(Math.random() * 0.6).toFixed(2)}s`,
      `animation-duration:${(1.8 + Math.random() * 1.2).toFixed(2)}s`,
      `--drift:${Math.round(Math.random() * 160 - 80)}px`,
      `--spin:${Math.round(Math.random() * 720 - 360)}deg`,
    ].join(';');
    return `<i style="${style}"></i>`;
  }).join('');
  overlayHost().appendChild(layer);
  setTimeout(() => layer.remove(), 3600);
}

/* ── 인증 실패 안내 ──
 * 서버가 주는 code 별로 제목·아이콘을 정한다. 문구(message)는 서버가 보는 사람에 맞춰 보내 준다.
 * same_gender 문구는 서버 GameService.SAME_GENDER_MESSAGE 와 같은 내용을 꾸며서 보여 준다. */
const FAIL_TITLES = {
  same_gender: '산타가 고개를 저어요',
  bingo_locked: '빙고가 마감되었어요',
  already_verified: '이미 인증받은 미션이에요',
  no_cell: '남은 칸이 없어요',
  party_closed: '아직 파티 시작 전이에요',
};

function failHtml(code, message, otherName, actions) {
  if (code === 'same_gender') {
    const who = otherName ? `<b>${esc(otherName)}</b>님과는 인증할 수 없어요.<br>` : '';
    return resultHtml('santa', FAIL_TITLES.same_gender,
      `${who}동성끼리의 우정은 선물 목록에 없어요.<br>빙고 미션은 <b class="accent">이성에게만</b> 인증받을 수 있어요!`,
      actions);
  }
  return resultHtml('fail', FAIL_TITLES[code] || '인증하지 못했어요', esc(message || '다시 시도해 주세요.'), actions);
}

/** 안내창의 [칸 고르러 가기] → 빙고 탭으로 이동 */
function bindGoBoard(m) {
  m.el.querySelector('[data-go-board]')?.addEventListener('click', () => {
    m.close();
    tab = 'bingo';
    localStorage.setItem(TAB_KEY, tab);
    renderView();
    document.querySelector('.board')?.scrollIntoView({ behavior: 'smooth', block: 'center' });
  });
}

/** 새 안내창을 띄운다. retry 가 있으면 [data-retry] 버튼에 연결한다. */
function openNotice(html, retry) {
  const n = openModal(html);
  n.el.querySelector('[data-retry]')?.addEventListener('click', () => {
    n.close();
    retry();
  });
  return n;
}

/** 인증받기: QR을 띄우고 상대가 스캔할 때까지 기다린다. */
let requestingQr = false;
async function requestVerify(missionId) {
  const mission = state?.missions.find((m) => m.id === missionId);
  // QR은 한 사람당 하나만 유효하다. 응답이 오기 전에 또 누르면 먼저 만든 QR이 무효가 되므로 무시한다
  if (!mission || requestingQr) return;
  requestingQr = true;
  let data;
  try {
    data = await api('POST', '/api/verify/request', { missionId });
  } catch (err) {
    toast(err.message, 'error');
    return;
  } finally {
    requestingQr = false;
  }

  const deadline = Date.now() + data.ttlMs;
  let finished = false;
  let polling = false;
  let pollT = null;
  let tickT = null;
  const stopTimers = () => {
    clearTimeout(pollT);
    clearInterval(tickT);
  };

  const m = openModal(
    `<h3 class="sheet-title">인증 QR</h3>
     <div class="mission-chip"><span class="lv-tag lv-${LV_CLASS[mission.level]}">${mission.level}</span>${esc(mission.text)}</div>
     <div class="qr-box">${data.qrSvg}</div>
     <p class="sheet-text">미션을 함께한 상대에게 <b>인증해주기</b>로<br>이 QR을 스캔해 달라고 하세요</p>
     ${mission.together
       ? '<p class="together-badge">함께 인증 · 스캔해 준 상대도 칸을 받아요</p>'
       : '<p class="together-badge solo">혼자 인증 · 이 미션은 나만 칸을 받아요</p>'}
     <p class="timer" data-timer></p>
     <button class="btn secondary block" data-close>닫기</button>`,
    {
      dismissible: false,
      onClose: () => {
        stopTimers();
        if (!finished) api('POST', '/api/verify/cancel', { token: data.token }).catch(() => {});
      },
    },
  );

  const timerEl = m.el.querySelector('[data-timer]');
  const tick = () => {
    const left = deadline - Date.now();
    if (left <= 0) {
      // 마지막 순간에 스캔됐을 수 있으니, 만료인지 인증 완료인지는 서버에 물어보고 정한다
      clearInterval(tickT);
      timerEl.textContent = '시간이 다 됐어요. 확인하는 중…';
      poll();
      return;
    }
    const sec = Math.ceil(left / 1000);
    timerEl.textContent = `${Math.floor(sec / 60)}:${String(sec % 60).padStart(2, '0')} 남음`;
  };

  const poll = async () => {
    clearTimeout(pollT);
    if (polling || m.closed || finished) return undefined;
    polling = true;
    try {
      const r = await api('GET', `/api/verify/status/${encodeURIComponent(data.token)}`);
      if (m.closed || finished) return undefined;
      if (r.status === 'done') return done(r);
      if (r.status === 'failed') return failed(r);
      if (r.status === 'expired' || r.status === 'invalid') return expired();
    } catch (err) {
      // 로그인이 풀렸으면 로그인 화면이 보이게 닫는다. 일시적인 네트워크 오류는 다음 폴링에서 재시도
      if (err.status === 401) m.close();
    } finally {
      polling = false;
    }
    if (!m.closed && !finished) pollT = setTimeout(poll, Date.now() < deadline ? 1500 : 500);
    return undefined;
  };

  function done(r) {
    finished = true;
    stopTimers();
    const who = esc(r.verifierName || '상대방');
    const goBoard = '<button class="btn primary block" data-go-board>칸 고르러 가기</button>';
    const partner = r.partnerCell ? `<span class="together-line">🤝 ${who}님도 칸을 함께 받았어요</span>` : '';
    if (mission.level === TOP_LEVEL) {
      m.close();
      celebrate({
        emoji: '🎁',
        title: '올해 최고의 선물을<br>받았어요!',
        body: `산타도 못 한 걸 해내셨네요.<br><b>${who}</b>님과 <b class="accent">애프터 성공!</b>${partner}`,
        goBoard: true,
      });
    } else {
      m.setContent(
        resultHtml('ok', '인증 완료',
          `<b>${who}</b>님이 인증해 주셨어요.<br>빙고판에서 ‘${mission.level}’ 칸 하나를 골라 주세요.${partner}`,
          goBoard),
      );
    }
    bindGoBoard(m);
    refresh(true).catch(() => {});
  }

  /** QR 창을 닫고 사유별 안내창을 새로 띄운다 */
  function finishWithNotice(html, canRetry) {
    finished = true;
    stopTimers();
    m.close();
    openNotice(html, canRetry ? () => requestVerify(missionId) : null);
  }

  function failed(r) {
    // 동성 거절은 다른 상대에게 다시 받으면 되니 QR 다시 만들기를, 나머지는 확인만 둔다
    const retry = r.code === 'same_gender';
    finishWithNotice(
      failHtml(r.code, r.message, r.verifierName, retry
        ? '<div class="btn-row"><button class="btn secondary" data-close>닫기</button><button class="btn primary" data-retry>QR 다시 만들기</button></div>'
        : '<button class="btn primary block" data-close>확인</button>'),
      retry,
    );
    refresh(true).catch(() => {});
  }

  function expired() {
    if (finished) return;
    finishWithNotice(
      resultHtml('time', 'QR 시간이 지났어요', 'QR을 다시 만들어 상대에게 보여 주세요.',
        '<div class="btn-row"><button class="btn secondary" data-close>닫기</button><button class="btn primary" data-retry>다시 만들기</button></div>'),
      true,
    );
  }

  tick();
  tickT = setInterval(tick, 500);
  pollT = setTimeout(poll, 1500);
}

/** 인증해주기: 카메라로 상대방의 QR을 스캔한다. */
async function openScanner() {
  if (state?.bingo.locked) {
    toast('빙고가 마감되었어요.', 'error');
    return;
  }
  let stop = null;
  let handled = false;
  const m = openModal(
    `<h3 class="sheet-title">인증해주기</h3>
     <p class="sheet-text">상대가 띄운 인증 QR을 비춰 주세요</p>
     <div class="scan-box"><video playsinline muted></video><div class="scan-frame"></div></div>
     <p class="scan-msg" data-msg>카메라를 켜는 중…</p>
     <button class="btn secondary block" data-close>취소</button>`,
    { onClose: () => stop?.() },
  );
  const msg = m.el.querySelector('[data-msg]');
  try {
    stop = await startScanner(m.el.querySelector('video'), (text) => {
      if (handled) return true;
      const token = extractToken(text);
      if (!token) {
        msg.textContent = '인증용 QR이 아니에요. 상대가 띄운 인증 QR을 비춰 주세요.';
        return false;
      }
      handled = true;
      confirmToken(token, m);
      return true;
    });
    if (m.closed) stop();
    else if (!handled) msg.textContent = 'QR을 네모 칸 안에 맞춰 주세요';
  } catch (err) {
    if (!m.closed) msg.innerHTML = cameraErrorMessage(err);
  }
}

async function confirmToken(token, modal) {
  const m = modal || openModal('');
  m.setContent('<div class="result"><div class="spinner"></div><p class="sheet-text">인증하는 중…</p></div>');
  try {
    const r = await api('POST', '/api/verify/confirm', { token });
    const who = esc(r.requesterName);
    const chip = `<div class="mission-chip"><span class="lv-tag lv-${LV_CLASS[r.level]}">${esc(r.level)}</span>${esc(r.missionText)}</div>`;
    // 함께 인증이면 나도 칸을 받는다. 못 받은 경우에도 이유를 알려 줘서 헷갈리지 않게 한다.
    const mine = r.myCell
      ? `<span class="together-line strong">🤝 나도 ‘${esc(r.level)}’ 칸을 함께 받았어요!</span>`
      : r.together
        ? `<span class="together-line">이미 이 미션을 인증받았거나 남은 ‘${esc(r.level)}’ 칸이 없어서, 이번엔 ${who}님만 칸을 받아요</span>`
        : `<span class="together-line">혼자 인증 미션이라 ${who}님만 칸을 받아요</span>`;
    const actions = `${chip}${r.myCell
      ? '<button class="btn primary block" data-go-board>칸 고르러 가기</button>'
      : '<button class="btn primary block" data-close>확인</button>'}`;
    if (r.level === TOP_LEVEL) {
      m.close();
      celebrate({
        emoji: '💝',
        title: '선물 같은 대답,<br>고마워요!',
        body: `<b>${who}</b>님의 크리스마스가<br>방금 특별해졌어요.${mine}`,
        goBoard: r.myCell,
      });
    } else {
      m.setContent(resultHtml('ok', r.myCell ? '함께 인증 완료!' : '인증했어요',
        `<b>${who}</b>님의 미션을 인증했어요.${mine}`, actions));
    }
    bindGoBoard(m);
    if (r.myCell) refresh(true).catch(() => {});
  } catch (err) {
    if (err.code) {
      m.setContent(failHtml(err.code, err.message, null, '<button class="btn primary block" data-close>확인</button>'));
      return;
    }
    m.setContent(
      resultHtml('fail', '인증하지 못했어요', esc(err.message),
        `<div class="btn-row"><button class="btn secondary" data-close>닫기</button><button class="btn primary" data-retry>다시 스캔</button></div>`),
    );
    m.el.querySelector('[data-retry]').addEventListener('click', () => {
      m.close();
      openScanner();
    });
  }
}
