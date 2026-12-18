package com.soloparty.game;

import com.soloparty.AppProperties;
import com.soloparty.domain.AdminSession;
import com.soloparty.domain.LotteryDraw;
import com.soloparty.domain.LotteryEntry;
import com.soloparty.domain.Mission;
import com.soloparty.domain.PartyRound;
import com.soloparty.domain.Participant;
import com.soloparty.domain.Repositories.AdminSessionRepository;
import com.soloparty.domain.Repositories.LotteryDrawRepository;
import com.soloparty.domain.Repositories.LotteryEntryRepository;
import com.soloparty.domain.Repositories.MissionRepository;
import com.soloparty.domain.Repositories.ParticipantRepository;
import com.soloparty.domain.Repositories.PartyRoundRepository;
import com.soloparty.domain.Repositories.SettingsRepository;
import com.soloparty.domain.Repositories.UserSessionRepository;
import com.soloparty.domain.Repositories.VerificationRepository;
import com.soloparty.domain.Settings;
import com.soloparty.domain.UserSession;
import com.soloparty.domain.Verification;
import com.soloparty.game.ChallengeStore.Challenge;
import com.soloparty.game.GameRules.Board;
import com.soloparty.game.StateViews.LotteryStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.ThreadLocalRandom;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static com.soloparty.game.GameRules.normName;

/**
 * 파티 진행의 모든 동작.
 * 동시에 여러 명이 같은 QR을 스캔하는 등의 경쟁 상황을 단순하게 막기 위해
 * 모든 작업을 하나의 락 안에서 트랜잭션으로 처리한다 (서버 1대, 참가자 30명 규모).
 */
@Service
public class GameService {

    /** 동성끼리 인증하려 할 때의 안내. 화면(app.js SANTA_*)에는 같은 내용을 팝업으로 보여 준다. */
    static final String SAME_GENDER_MESSAGE = "동성끼리의 우정은 선물 목록에 없어요. 빙고 미션은 이성에게만 인증받을 수 있어요!";

    private final SettingsRepository settingsRepo;
    private final ParticipantRepository participantRepo;
    private final MissionRepository missionRepo;
    private final PartyRoundRepository roundRepo;
    private final VerificationRepository verificationRepo;
    private final UserSessionRepository sessionRepo;
    private final AdminSessionRepository adminSessionRepo;
    private final LotteryEntryRepository lotteryEntryRepo;
    private final LotteryDrawRepository drawRepo;
    private final TransactionTemplate tx;
    private final ChallengeStore challenges;
    private final LoginLimiter limiter;
    private final QrCodes qr;
    private final AppProperties props;
    private final ReentrantLock lock = new ReentrantLock(true);

    public GameService(SettingsRepository settingsRepo, ParticipantRepository participantRepo,
                       MissionRepository missionRepo, PartyRoundRepository roundRepo,
                       VerificationRepository verificationRepo, UserSessionRepository sessionRepo,
                       AdminSessionRepository adminSessionRepo, LotteryEntryRepository lotteryEntryRepo,
                       LotteryDrawRepository drawRepo, TransactionTemplate tx, ChallengeStore challenges,
                       LoginLimiter limiter, QrCodes qr, AppProperties props) {
        this.settingsRepo = settingsRepo;
        this.participantRepo = participantRepo;
        this.missionRepo = missionRepo;
        this.roundRepo = roundRepo;
        this.verificationRepo = verificationRepo;
        this.sessionRepo = sessionRepo;
        this.adminSessionRepo = adminSessionRepo;
        this.lotteryEntryRepo = lotteryEntryRepo;
        this.drawRepo = drawRepo;
        this.tx = tx;
        this.challenges = challenges;
        this.limiter = limiter;
        this.qr = qr;
        this.props = props;
    }

    /* ───────────── 공통 ───────────── */

    private <T> T atomically(Supplier<T> work) {
        lock.lock();
        try {
            return tx.execute(status -> work.get());
        } finally {
            lock.unlock();
        }
    }

    private void atomicallyRun(Runnable work) {
        atomically(() -> {
            work.run();
            return null;
        });
    }

    private Settings settings() {
        return settingsRepo.findById(Settings.SINGLETON_ID)
                .orElseThrow(() -> new IllegalStateException("settings row is missing"));
    }

    private Snapshot load() {
        return Snapshot.of(settings(),
                participantRepo.findAllByOrderByPositionAsc(),
                missionRepo.findAllByOrderByPositionAsc(),
                roundRepo.findAllByOrderByPositionAsc(),
                verificationRepo.findAllByOrderByAtAsc(),
                lotteryEntryRepo.findAllByOrderByPositionAsc(),
                drawRepo.findAllByOrderBySeqAsc());
    }

    private static String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return "";
        return authorization.substring(7).trim();
    }

    private static long now() {
        return System.currentTimeMillis();
    }

    /* ───────────── 참가자 ───────────── */

    public Views.Party publicInfo() {
        return atomically(() -> new Views.Party(settings().getTitle(), settings().getDate()));
    }

    public Views.Token login(Inputs.Login in) {
        String name = normName(in == null ? null : in.name());
        String phone4 = in == null || in.phone4() == null ? "" : in.phone4().trim();
        if (name.isEmpty() || !phone4.matches("\\d{4}")) {
            throw ApiException.badRequest("이름과 휴대폰 뒷번호 4자리를 입력해 주세요.");
        }
        String key = LoginLimiter.userKey(name);
        limiter.check(key);
        return atomically(() -> {
            Participant me = participantRepo.findAll().stream()
                    .filter(p -> normName(p.getName()).equals(name) && p.getPhone4().equals(phone4))
                    .findFirst().orElse(null);
            if (me == null) {
                limiter.fail(key);
                throw ApiException.unauthorized("이름 또는 휴대폰 뒷번호가 맞지 않아요.");
            }
            limiter.clear(key);
            String token = Tokens.random(24);
            sessionRepo.save(new UserSession(token, me.getId(), now()));
            return new Views.Token(token);
        });
    }

    public void logout(String authorization) {
        atomicallyRun(() -> sessionRepo.deleteById(bearer(authorization)));
    }

    /** Authorization 헤더로 로그인한 참가자를 찾는다. 없으면 401 */
    public Participant requireUser(String authorization) {
        String token = bearer(authorization);
        if (token.isEmpty()) throw ApiException.unauthorized("로그인이 필요해요.");
        return atomically(() -> sessionRepo.findById(token)
                .flatMap(s -> participantRepo.findById(s.getParticipantId()))
                .orElseThrow(() -> ApiException.unauthorized("로그인이 필요해요.")));
    }

    public Views.ParticipantState state(Participant me) {
        return atomically(() -> StateViews.participantState(load(), me, now()));
    }

    /** 인증받기: QR을 만든다 */
    public Views.VerifyRequest requestVerification(Participant me, String missionId, String baseUrl) {
        String token = atomically(() -> {
            Snapshot s = load();
            requirePartyOpen(s);
            if (s.settings().isBingoLocked()) throw ApiException.conflict("빙고가 마감되었어요.");
            Mission mission = s.mission(missionId).orElseThrow(() -> ApiException.notFound("미션을 찾을 수 없어요."));
            Board board = s.boardOf(me.getId());
            if (board.verifications().stream().anyMatch(v -> v.getMissionId().equals(mission.getId()))) {
                throw ApiException.conflict("이미 인증받은 미션이에요.");
            }
            if (board.available().get(mission.getLevel()) <= 0) {
                throw ApiException.conflict("빙고판에 남은 '" + mission.getLevel() + "' 칸이 없어요.");
            }
            return challenges.create(me.getId(), mission.getId(), props.challengeTtlMs());
        });
        String url = baseUrl + "/v/" + token;
        return new Views.VerifyRequest(token, url, qr.svg(url), props.challengeTtlMs());
    }

    /**
     * 인증받기: 상대가 스캔했는지 확인 (요청자가 1.5초마다 호출).
     * 만료 직전에 시작된 인증이 처리되는 사이에 '만료'로 답하지 않도록 인증과 같은 락 안에서 읽는다.
     */
    public Views.VerifyStatus verificationStatus(Participant me, String token) {
        return atomically(() -> readStatus(me, token));
    }

    private Views.VerifyStatus readStatus(Participant me, String token) {
        Challenge c = challenges.get(token);
        if (c == null || !c.participantId().equals(me.getId())) return new Views.VerifyStatus("invalid", null, null, null, false);
        if (c.status() == ChallengeStore.Status.PENDING && c.isExpired(now())) {
            return new Views.VerifyStatus("expired", null, null, null, false);
        }
        if (c.status() == ChallengeStore.Status.PENDING) return new Views.VerifyStatus("pending", null, null, null, false);
        String verifierName = participantRepo.findById(c.verifierId()).map(Participant::getName).orElse(null);
        if (c.status() == ChallengeStore.Status.FAILED) {
            return new Views.VerifyStatus("failed", verifierName, c.failCode(), c.failMessage(), false);
        }
        return new Views.VerifyStatus("done", verifierName, null, null, c.partnerCell());
    }

    /**
     * 스캔은 됐지만 인증할 수 없을 때: QR을 실패 상태로 남겨 요청자 화면에도 사유를 알리고,
     * 스캔한 사람에게는 오류로 돌려준다.
     */
    private static void requirePartyOpen(Snapshot s) {
        if (!s.settings().isPartyOpen()) {
            throw new ApiException(409, "아직 파티가 시작되지 않았어요. 관리자가 입장을 열면 이용할 수 있어요.", "party_closed");
        }
    }

    private static ApiException failChallenge(Challenge c, Participant verifier, int status, String code,
                                              String messageForVerifier, String messageForRequester) {
        c.fail(verifier.getId(), code, messageForRequester);
        return new ApiException(status, messageForVerifier, code);
    }

    public void cancelVerification(Participant me, String token) {
        challenges.cancel(token, me.getId());
    }

    /** 인증해주기: 상대의 QR을 스캔한 사람이 호출 */
    public Views.VerifyConfirm confirmVerification(Participant me, String token) {
        return atomically(() -> {
            Challenge c = challenges.get(token);
            if (c == null) throw ApiException.notFound("유효하지 않은 QR이에요. 상대방에게 QR을 다시 띄워 달라고 해 주세요.");
            if (c.status() == ChallengeStore.Status.DONE) throw ApiException.conflict("이미 인증이 끝난 QR이에요.");
            if (c.status() == ChallengeStore.Status.FAILED) {
                throw ApiException.conflict("이미 사용할 수 없게 된 QR이에요. 상대방에게 QR을 다시 띄워 달라고 해 주세요.");
            }
            if (c.isExpired(now())) throw new ApiException(410, "시간이 지난 QR이에요. 상대방에게 QR을 다시 띄워 달라고 해 주세요.");
            // 내 QR을 내가 찍은 경우는 QR을 살려 둔다 (상대가 이어서 스캔하면 된다)
            if (c.participantId().equals(me.getId())) {
                throw ApiException.badRequest("내 미션은 내가 인증할 수 없어요. 미션을 함께한 상대방이 스캔해야 해요.");
            }
            Snapshot s = load();
            requirePartyOpen(s);
            if (s.settings().isBingoLocked()) {
                throw failChallenge(c, me, 409, "bingo_locked", "빙고가 마감되었어요.", "빙고가 마감되어 더 이상 인증받을 수 없어요.");
            }
            Participant requester = s.participant(c.participantId()).orElse(null);
            Mission mission = s.mission(c.missionId()).orElse(null);
            if (requester == null || mission == null) {
                throw failChallenge(c, me, 404, "not_found", "인증 정보를 찾을 수 없어요.",
                        "미션 정보를 찾을 수 없어요. 미션 목록이 바뀌었을 수 있으니 새로고침 후 다시 시도해 주세요.");
            }
            if (requester.isMale() == me.isMale()) {
                throw failChallenge(c, me, 409, "same_gender", SAME_GENDER_MESSAGE, SAME_GENDER_MESSAGE);
            }
            Board board = s.boardOf(requester.getId());
            if (board.verifications().stream().anyMatch(v -> v.getMissionId().equals(mission.getId()))) {
                throw failChallenge(c, me, 409, "already_verified", "이미 인증된 미션이에요.", "이미 인증받은 미션이에요.");
            }
            if (board.available().get(mission.getLevel()) <= 0) {
                throw failChallenge(c, me, 409, "no_cell",
                        requester.getName() + " 님의 빙고판에 남은 '" + mission.getLevel() + "' 칸이 없어요.",
                        "내 빙고판에 남은 '" + mission.getLevel() + "' 칸이 없어요.");
            }
            long at = now();
            verificationRepo.save(new Verification(Tokens.id("v"), requester.getId(), mission.getId(),
                    mission.getLevel(), me.getId(), at));
            // 함께 인증 미션: 인증해 준 사람도 같은 미션으로 칸을 하나 받는다.
            // 이미 그 미션을 인증받았거나 그 난이도의 남은 칸이 없으면 요청자만 받는다.
            boolean myCell = false;
            if (mission.isTogether()) {
                Board mine = s.boardOf(me.getId());
                boolean already = mine.verifications().stream().anyMatch(v -> v.getMissionId().equals(mission.getId()));
                if (!already && mine.available().get(mission.getLevel()) > 0) {
                    verificationRepo.save(new Verification(Tokens.id("v"), me.getId(), mission.getId(),
                            mission.getLevel(), requester.getId(), at));
                    myCell = true;
                }
            }
            c.complete(me.getId(), myCell);
            return new Views.VerifyConfirm(requester.getName(), mission.getText(), mission.getLevel(), mission.isTogether(), myCell);
        });
    }

    /** 빙고 칸에 X 표시 */
    public Views.MarkResult mark(Participant me, Integer cell) {
        if (!GameRules.isCell(cell)) throw ApiException.badRequest("잘못된 칸이에요.");
        return atomically(() -> {
            Snapshot s = load();
            requirePartyOpen(s);
            if (s.settings().isBingoLocked()) throw ApiException.conflict("빙고가 마감되었어요.");
            Board before = s.boardOf(me.getId());
            if (before.marked().contains(cell)) throw ApiException.conflict("이미 표시한 칸이에요.");
            String level = GameRules.BOARD.get(cell);
            Verification credit = before.verifications().stream()
                    .filter(v -> v.getLevel().equals(level) && !GameRules.isCell(v.getCell()))
                    .findFirst()
                    .orElseThrow(() -> ApiException.conflict("'" + level + "' 미션을 먼저 인증받아야 이 칸을 지울 수 있어요."));
            credit.setCell(cell);
            int after = GameRules.boardOf(s.verifications(), me.getId()).count();
            return new Views.MarkResult(after, after - before.count());
        });
    }

    /** 3라운드 이후 참여 조사 응답. 조사가 열려 있는 동안은 몇 번이든 바꿀 수 있다 */
    public void answerSurvey(Participant me, Inputs.SurveyAnswer in) {
        if (in == null || in.join() == null) throw ApiException.badRequest("참여 여부를 골라 주세요.");
        atomicallyRun(() -> {
            Snapshot s = load();
            requirePartyOpen(s);
            if (!s.settings().isSurveyOpen()) throw ApiException.conflict("참여 조사가 마감되었어요.");
            s.participant(me.getId()).orElseThrow(() -> ApiException.unauthorized("로그인이 필요해요."))
                    .setAfterJoin(in.join());
        });
    }

    /* ───────────── 관리자 ───────────── */

    public Views.Token adminLogin(Inputs.AdminLogin in, String ip) {
        String key = LoginLimiter.adminKey(ip);
        limiter.check(key);
        String given = in == null || in.password() == null ? "" : in.password();
        if (!MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8),
                Objects.requireNonNullElse(props.adminPassword(), "").getBytes(StandardCharsets.UTF_8))) {
            limiter.fail(key);
            throw ApiException.unauthorized("비밀번호가 맞지 않아요.");
        }
        limiter.clear(key);
        return atomically(() -> {
            String token = Tokens.random(24);
            adminSessionRepo.save(new AdminSession(token, now()));
            List<AdminSession> all = adminSessionRepo.findAllByOrderByCreatedAtAsc();
            if (all.size() > 20) adminSessionRepo.deleteAll(all.subList(0, all.size() - 20));
            return new Views.Token(token);
        });
    }

    public void adminLogout(String authorization) {
        atomicallyRun(() -> adminSessionRepo.deleteById(bearer(authorization)));
    }

    public void requireAdmin(String authorization) {
        String token = bearer(authorization);
        boolean ok = !token.isEmpty() && atomically(() -> adminSessionRepo.existsById(token));
        if (!ok) throw ApiException.unauthorized("관리자 로그인이 필요해요.");
    }

    public Views.AdminState adminState() {
        return atomically(() -> {
            Set<String> loggedIn = sessionRepo.findAll().stream().map(UserSession::getParticipantId).collect(Collectors.toSet());
            return StateViews.adminState(load(), loggedIn, props.normalizedPublicUrl());
        });
    }

    public Views.Svg qrSvg(String text) {
        if (text == null || text.isBlank()) throw ApiException.badRequest("text 가 필요해요.");
        return new Views.Svg(qr.svg(text.length() > 500 ? text.substring(0, 500) : text));
    }

    public void updateSettings(Inputs.SettingsPatch p) {
        if (p == null) return;
        atomicallyRun(() -> {
            Settings s = settings();
            if (p.title() != null) {
                String t = p.title().trim();
                if (t.isEmpty()) throw ApiException.badRequest("파티 이름을 입력해 주세요.");
                s.setTitle(t.length() > 40 ? t.substring(0, 40) : t);
            }
            if (p.date() != null) {
                String d = p.date().trim();
                s.setDate(d.length() > 30 ? d.substring(0, 30) : d);
            }
            if (p.currentRound() != null) {
                int r = p.currentRound();
                if (r < 1 || r > roundRepo.count()) throw ApiException.badRequest("잘못된 라운드예요.");
                s.setCurrentRound(r);
            }
            if (p.bingoLocked() != null) s.setBingoLocked(p.bingoLocked());
            if (p.partyOpen() != null) s.setPartyOpen(p.partyOpen());
            if (p.surveyOpen() != null) s.setSurveyOpen(p.surveyOpen());
        });
    }

    public void saveParticipants(Inputs.ParticipantList body) {
        if (body == null || body.participants() == null) throw ApiException.badRequest("참가자 목록이 필요해요.");
        atomicallyRun(() -> {
            List<Participant> existing = participantRepo.findAll();
            Map<String, Participant> byId = new HashMap<>();
            Map<String, Participant> byKey = new HashMap<>();
            existing.forEach(p -> {
                byId.put(p.getId(), p);
                byKey.put(normName(p.getName()) + "|" + p.getPhone4(), p);
            });
            Set<String> usedIds = new HashSet<>();
            Set<String> seen = new HashSet<>();
            List<Participant> out = new ArrayList<>();

            List<Inputs.ParticipantInput> list = body.participants();
            for (int i = 0; i < list.size(); i++) {
                Inputs.ParticipantInput raw = list.get(i);
                String row = (i + 1) + "번째 참가자";
                String name = raw == null || raw.name() == null ? "" : raw.name().trim();
                String gender = raw == null ? null : raw.gender();
                String phone4 = raw == null || raw.phone4() == null ? "" : raw.phone4().trim();
                if (name.isEmpty()) throw ApiException.badRequest(row + ": 이름이 비어 있어요.");
                if (name.length() > 20) throw ApiException.badRequest(row + ": 이름이 너무 길어요.");
                if (!"M".equals(gender) && !"F".equals(gender)) throw ApiException.badRequest(row + "(" + name + "): 성별을 선택해 주세요.");
                if (!phone4.matches("\\d{4}")) throw ApiException.badRequest(row + "(" + name + "): 휴대폰 뒷번호는 숫자 4자리여야 해요.");
                String key = normName(name) + "|" + phone4;
                if (!seen.add(key)) throw ApiException.badRequest(name + "(" + phone4 + ") 참가자가 중복되었어요. 이름이 같다면 뒷번호가 달라야 해요.");

                // 기존 참가자는 id 유지 (빙고 기록이 이어지도록). 일괄 입력처럼 id가 없으면 이름+뒷번호로 찾는다.
                Participant p = raw.id() != null && !usedIds.contains(raw.id()) ? byId.get(raw.id()) : null;
                if (p == null) {
                    Participant match = byKey.get(key);
                    if (match != null && !usedIds.contains(match.getId())) p = match;
                }
                if (p == null) p = new Participant(Tokens.id("p"), i, name, gender, phone4);
                else p.update(i, name, gender, phone4);
                usedIds.add(p.getId());
                out.add(p);
            }

            participantRepo.deleteAll(existing.stream().filter(p -> !usedIds.contains(p.getId())).toList());
            participantRepo.saveAll(out);
            sessionRepo.deleteAll(sessionRepo.findAll().stream().filter(s -> !usedIds.contains(s.getParticipantId())).toList());
        });
    }

    public void saveMissions(Inputs.MissionList body) {
        if (body == null || body.missions() == null) throw ApiException.badRequest("미션 목록이 필요해요.");
        atomicallyRun(() -> {
            List<Mission> existing = missionRepo.findAll();
            Map<String, Mission> byId = new HashMap<>();
            Map<String, Mission> byKey = new HashMap<>();
            existing.forEach(m -> {
                byId.put(m.getId(), m);
                byKey.put(m.getLevel() + "|" + m.getText(), m);
            });
            Set<String> usedIds = new HashSet<>();
            List<Mission> out = new ArrayList<>();
            List<Inputs.MissionInput> list = body.missions();
            for (int i = 0; i < list.size(); i++) {
                Inputs.MissionInput raw = list.get(i);
                String level = raw == null ? null : raw.level();
                String text = raw == null || raw.text() == null ? "" : raw.text().trim();
                if (!GameRules.LEVELS.contains(level)) throw ApiException.badRequest((i + 1) + "번째 미션: 난이도를 하/중/상 중에서 골라 주세요.");
                if (text.isEmpty()) throw ApiException.badRequest((i + 1) + "번째 미션: 내용이 비어 있어요.");
                if (text.length() > 200) throw ApiException.badRequest((i + 1) + "번째 미션: 내용이 너무 길어요.");

                Mission m = raw.id() != null && !usedIds.contains(raw.id()) ? byId.get(raw.id()) : null;
                if (m == null) {
                    Mission match = byKey.get(level + "|" + text);
                    if (match != null && !usedIds.contains(match.getId())) m = match;
                }
                boolean together = raw.together() == null || raw.together();
                if (m == null) m = new Mission(Tokens.id("m"), i, level, text, together);
                else m.update(i, level, text, together);
                usedIds.add(m.getId());
                out.add(m);
            }
            missionRepo.deleteAll(existing.stream().filter(m -> !usedIds.contains(m.getId())).toList());
            missionRepo.saveAll(out);
        });
    }

    public void saveRounds(Inputs.RoundList body) {
        if (body == null || body.rounds() == null || body.rounds().size() > 20) {
            throw ApiException.badRequest("라운드는 1~20개까지 만들 수 있어요.");
        }
        if (body.rounds().isEmpty()) throw ApiException.badRequest("라운드가 최소 1개 있어야 해요.");
        atomicallyRun(() -> {
            Integer defaultCount = body.tableCount();
            Set<String> ids = new HashSet<>();
            participantRepo.findAll().forEach(p -> ids.add(p.getId()));
            List<PartyRound> rounds = new ArrayList<>();
            for (int i = 0; i < body.rounds().size(); i++) {
                Inputs.RoundInput r = body.rounds().get(i);
                String label = clip(r == null ? null : r.label(), 20);
                if (label.isEmpty()) label = (i + 1) + "라운드";
                Integer tableCount = r != null && r.tableCount() != null ? r.tableCount() : defaultCount;
                if (tableCount == null || tableCount < 1 || tableCount > GameRules.MAX_TABLES) {
                    throw ApiException.badRequest(label + ": 조 개수는 1~" + GameRules.MAX_TABLES + " 사이여야 해요.");
                }
                // 그사이 삭제된 참가자와 미배정(null)은 빼고 저장 (불참 0 은 남긴다)
                Map<String, Integer> seats = new HashMap<>();
                if (r != null && r.seats() != null) {
                    r.seats().forEach((id, t) -> {
                        if (t != null && ids.contains(id)) seats.put(id, t);
                    });
                }
                String problem = GameRules.validateSeats(label, seats, tableCount);
                if (problem != null) throw ApiException.badRequest(problem);
                rounds.add(new PartyRound(i, label, clip(r == null ? null : r.time(), 30), tableCount, seats));
            }
            roundRepo.deleteAll();
            roundRepo.flush();
            roundRepo.saveAll(rounds);
            Settings s = settings();
            // 저장된 라운드는 모두 자기 조 개수를 갖는다. 설정 값은 예전 DB의 라운드용 기본값으로만 남긴다
            s.setTableCount(rounds.get(0).tableCount(s.getTableCount()));
            // 라운드가 있으면 항상 1라운드 이상 (자리 공개 전 단계는 입장 대기 화면이 대신한다)
            s.setCurrentRound(rounds.isEmpty() ? 0 : Math.max(1, Math.min(s.getCurrentRound(), rounds.size())));
        });
    }

    private static String clip(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    public void deleteVerification(String id) {
        atomicallyRun(() -> {
            if (!verificationRepo.existsById(id)) throw ApiException.notFound("인증 기록을 찾을 수 없어요.");
            verificationRepo.deleteById(id);
        });
    }

    /**
     * 가중치(추첨권 수) 비복원 추출로 다음 순서의 당첨자를 뽑는다.
     * 응답이 끊겨 다시 누르거나 두 기기에서 동시에 눌러도 한 번만 뽑히도록, 화면이 본 추첨 횟수가 다르면 거절한다.
     */
    public Views.DrawResult draw(Inputs.DrawRequest in) {
        return atomically(() -> {
            Snapshot s = load();
            if (in != null && in.drawn() != null && in.drawn() != s.draws().size()) {
                throw ApiException.conflict("추첨 결과가 화면과 달라 새로 불러왔어요. 결과를 확인한 뒤 다시 눌러 주세요.");
            }
            LotteryStatus ls = StateViews.lottery(s);
            if (ls.done()) throw ApiException.conflict("모든 추첨이 끝났어요.");
            int total = ls.remainingTotal();
            if (total == 0) throw ApiException.conflict("남은 추첨권이 없어요.");

            long now = now();
            if (!ls.started()) {
                // 첫 추첨: 추첨권 확정 + 빙고 마감
                for (int i = 0; i < ls.pool().size(); i++) {
                    var e = ls.pool().get(i);
                    lotteryEntryRepo.save(new LotteryEntry(e.participantId(), i, e.tickets()));
                }
                Settings st = s.settings();
                st.setLotteryStarted(true);
                st.setLotteryStartedAt(now);
                st.setBingoLocked(true);
            }

            String winner = GameRules.pickWeighted(ls.remaining(), Tokens.nextInt(total));
            drawRepo.save(new LotteryDraw(s.draws().size(), ls.nextRank(), winner, now, now + props.revealDelayMs()));
            List<String> candidates = ls.remaining().entrySet().stream()
                    .filter(e -> e.getValue() > 0)
                    .map(e -> s.nameOf(e.getKey(), "?"))
                    .toList();
            return new Views.DrawResult(new Views.Winner(ls.nextRank(), s.nameOf(winner, "(알 수 없음)")),
                    candidates, props.revealDelayMs());
        });
    }

    public void resetLottery() {
        atomicallyRun(this::clearLottery);
    }

    private void clearLottery() {
        drawRepo.deleteAllInBatch();
        lotteryEntryRepo.deleteAllInBatch();
        Settings s = settings();
        s.setLotteryStarted(false);
        s.setLotteryStartedAt(null);
    }

    /**
     * 리허설용: 인증·추첨 기록을 지우고, 참가자마다 빙고판을 무작위로 0~9칸 채운다.
     * 인증자는 무작위 이성 참가자로 기록한다. 반환값: 참가자별 빙고 수 합계
     */
    public Views.SimulateResult simulateBingo() {
        return atomically(() -> {
            verificationRepo.deleteAllInBatch();
            clearLottery();
            settings().setBingoLocked(false);
            challenges.clear();
            verificationRepo.flush();

            Snapshot s = load();
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            Map<String, List<Mission>> byLevel = s.missions().stream().collect(Collectors.groupingBy(Mission::getLevel));
            List<Participant> people = s.participants();
            long at = now() - 60_000L * 60;
            int withBingo = 0;
            int tickets = 0;
            List<Verification> out = new ArrayList<>();
            for (Participant p : people) {
                List<Participant> verifiers = people.stream().filter(o -> o.isMale() != p.isMale()).toList();
                if (verifiers.isEmpty()) continue;
                List<Integer> cells = new ArrayList<>(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8));
                Collections.shuffle(cells, rnd);
                int k = rnd.nextInt(10);
                Map<String, List<Mission>> left = new HashMap<>();
                byLevel.forEach((lv, ms) -> {
                    List<Mission> copy = new ArrayList<>(ms);
                    Collections.shuffle(copy, rnd);
                    left.put(lv, copy);
                });
                List<Verification> mine = new ArrayList<>();
                for (int cell : cells.subList(0, k)) {
                    String lv = GameRules.BOARD.get(cell);
                    List<Mission> pool = left.getOrDefault(lv, List.of());
                    if (pool.isEmpty()) continue;
                    Mission m = pool.remove(pool.size() - 1);
                    Participant v = verifiers.get(rnd.nextInt(verifiers.size()));
                    Verification ver = new Verification(Tokens.id("v"), p.getId(), m.getId(), lv, v.getId(), at++);
                    ver.setCell(cell);
                    mine.add(ver);
                }
                out.addAll(mine);
                int count = GameRules.boardOf(mine, p.getId()).count();
                if (count > 0) withBingo++;
                tickets += GameRules.ticketsFor(count);
            }
            verificationRepo.saveAll(out);
            return new Views.SimulateResult(people.size(), withBingo, tickets);
        });
    }

    /** 리허설 후 실제 파티 전에: 인증·빙고·추첨 기록과 참여 조사 응답만 지운다 (참가자/미션/자리 배치는 유지) */
    public void resetGame() {
        atomicallyRun(() -> {
            verificationRepo.deleteAllInBatch();
            clearLottery();
            settings().setBingoLocked(false);
            clearSurvey();
            challenges.clear();
        });
    }

    /** 참여 조사 응답을 모두 지우고 조사를 닫는다. 다시 열면 참가자에게 팝업이 다시 뜬다 */
    private void clearSurvey() {
        settings().setSurveyOpen(false);
        participantRepo.findAll().forEach(p -> p.setAfterJoin(null));
    }
}
