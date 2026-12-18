package com.soloparty;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 실제 서버를 띄워 참가자·관리자 흐름 전체를 HTTP로 검증한다 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:flowtest;DB_CLOSE_DELAY=-1",
        "app.admin-password=test-admin",
        "app.reveal-delay-ms=0"
})
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ApiFlowTest {

    @Value("${local.server.port}")
    int port;

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    record Res(int status, JsonNode body) {
    }

    private Res call(String method, String path, String token, Object body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        if (token != null) b.header("Authorization", "Bearer " + token);
        HttpResponse<String> res = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        String text = res.body();
        return new Res(res.statusCode(), text == null || text.isBlank() || !text.trim().startsWith("{")
                ? null : json.readTree(text));
    }

    private Res get(String path, String token) throws Exception {
        return call("GET", path, token, null);
    }

    private Res post(String path, String token, Object body) throws Exception {
        return call("POST", path, token, body);
    }

    private String login(String name, String phone4) throws Exception {
        Res r = post("/api/login", null, Map.of("name", name, "phone4", phone4));
        assertThat(r.status()).as(String.valueOf(r.body())).isEqualTo(200);
        return r.body().get("token").asString();
    }

    private String admin() throws Exception {
        return post("/api/admin/login", null, Map.of("password", "test-admin")).body().get("token").asString();
    }

    /** requester 가 QR을 띄우고 verifier 가 스캔해 준다 */
    private void verify(String requester, String verifier, String missionId) throws Exception {
        Res req = post("/api/verify/request", requester, Map.of("missionId", missionId));
        assertThat(req.status()).as(String.valueOf(req.body())).isEqualTo(200);
        Res ok = post("/api/verify/confirm", verifier, Map.of("token", req.body().get("token").asString()));
        assertThat(ok.status()).as(String.valueOf(ok.body())).isEqualTo(200);
    }

    private String missionId(JsonNode state, String level, boolean together) {
        for (JsonNode m : state.get("missions")) {
            if (m.get("level").asString().equals(level) && m.get("together").asBoolean() == together) return m.get("id").asString();
        }
        throw new AssertionError(level + " / together=" + together + " 미션이 없어요");
    }

    private List<String> missionIds(JsonNode state, String level) {
        List<String> ids = new ArrayList<>();
        for (JsonNode m : state.get("missions")) if (m.get("level").asString().equals(level)) ids.add(m.get("id").asString());
        return ids;
    }

    @Test
    @Order(1)
    void 로그인_자리_미션인증_빙고_추첨_전체_흐름() throws Exception {
        // 화면
        HttpResponse<String> page = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v/abcdefgh")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.body()).contains("app.js");
        assertThat(http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/admin")).build(),
                HttpResponse.BodyHandlers.ofString()).body()).contains("admin.js");
        assertThat(get("/vendor/jsQR.js", null).status()).isEqualTo(200);

        // 로그인
        assertThat(post("/api/login", null, Map.of("name", "김민준", "phone4", "0000")).status()).isEqualTo(401);
        String a = login(" 김 민준 ", "1101"); // 공백은 무시
        String b = login("김서연", "2201");

        // 자리
        Res st = get("/api/state", a);
        assertThat(st.status()).isEqualTo(200);
        assertThat(st.body().at("/seating/myTable").asInt()).isEqualTo(1);
        assertThat(st.body().at("/seating/roundCount").asInt()).isEqualTo(3);
        assertThat(st.body().at("/seating/round/tables").size()).isEqualTo(5);
        assertThat(st.body().at("/seating/round/tables/0/men/0/isMe").asBoolean()).isTrue();
        assertThat(st.body().toString()).doesNotContain("1101"); // 뒷번호는 참가자 화면에 노출되지 않음
        assertThat(st.body().at("/bingo/count").asInt()).isZero();

        List<String> lo = missionIds(st.body(), "하");
        List<String> hi = missionIds(st.body(), "상");

        // 입장 허용 전: 대기 화면 (open=false), 인증·칸 지우기 불가
        assertThat(st.body().get("open").asBoolean()).isFalse();
        Res closed = post("/api/verify/request", a, Map.of("missionId", lo.get(0)));
        assertThat(closed.status()).isEqualTo(409);
        assertThat(closed.body().get("code").asString()).isEqualTo("party_closed");
        assertThat(post("/api/bingo/mark", a, Map.of("cell", 0)).status()).isEqualTo(409);
        String opener = admin();
        assertThat(get("/api/admin/state", opener).body().at("/settings/partyOpen").asBoolean()).isFalse();
        assertThat(call("PUT", "/api/admin/settings", opener, Map.of("partyOpen", true)).status()).isEqualTo(200);
        assertThat(get("/api/state", a).body().get("open").asBoolean()).isTrue();

        // 인증 QR 요청 → 대기 중
        Res r1 = post("/api/verify/request", a, Map.of("missionId", lo.get(0)));
        assertThat(r1.status()).isEqualTo(200);
        String token1 = r1.body().get("token").asString();
        assertThat(r1.body().get("qrSvg").asString()).startsWith("<svg");
        assertThat(r1.body().get("url").asString()).endsWith("/v/" + token1);
        assertThat(get("/api/verify/status/" + token1, a).body().get("status").asString()).isEqualTo("pending");

        // 본인 QR은 본인이 인증할 수 없음
        assertThat(post("/api/verify/confirm", a, Map.of("token", token1)).status()).isEqualTo(400);

        // 동성(남-남)이 스캔 → 거절, 요청자 화면에도 거절 상태가 보이고 그 QR은 더 못 씀
        String sameSex = login("이서준", "1102");
        Res rs = post("/api/verify/request", a, Map.of("missionId", lo.get(0)));
        String tokenSame = rs.body().get("token").asString();
        Res same = post("/api/verify/confirm", sameSex, Map.of("token", tokenSame));
        assertThat(same.status()).isEqualTo(409);
        assertThat(same.body().get("code").asString()).isEqualTo("same_gender");
        Res sameStatus = get("/api/verify/status/" + tokenSame, a);
        assertThat(sameStatus.body().get("status").asString()).isEqualTo("failed");
        assertThat(sameStatus.body().get("code").asString()).isEqualTo("same_gender");
        assertThat(sameStatus.body().get("message").asString()).contains("이성에게만");
        assertThat(sameStatus.body().get("verifierName").asString()).isEqualTo("이서준");
        assertThat(post("/api/verify/confirm", b, Map.of("token", tokenSame)).status()).isEqualTo(409);

        // 새 QR을 이성이 스캔 → 인증 완료
        token1 = post("/api/verify/request", a, Map.of("missionId", lo.get(0))).body().get("token").asString();
        Res c1 = post("/api/verify/confirm", b, Map.of("token", token1));
        assertThat(c1.status()).isEqualTo(200);
        assertThat(c1.body().get("requesterName").asString()).isEqualTo("김민준");
        Res s1 = get("/api/verify/status/" + token1, a);
        assertThat(s1.body().get("status").asString()).isEqualTo("done");
        assertThat(s1.body().get("verifierName").asString()).isEqualTo("김서연");

        // 같은 QR 재사용 불가, 같은 미션 재인증 불가
        assertThat(post("/api/verify/confirm", b, Map.of("token", token1)).status()).isEqualTo(409);
        assertThat(post("/api/verify/request", a, Map.of("missionId", lo.get(0))).status()).isEqualTo(409);

        // 칸 고르기: '중' 칸(0)은 불가, '하' 칸(1)은 가능, 인증 1건으로 칸 1개만
        assertThat(post("/api/bingo/mark", a, Map.of("cell", 0)).status()).isEqualTo(409);
        assertThat(post("/api/bingo/mark", a, Map.of("cell", 1)).status()).isEqualTo(200);
        assertThat(post("/api/bingo/mark", a, Map.of("cell", 3)).status()).isEqualTo(409);

        // 가운데 세로줄(1-4-7: 하 상 하) 완성 → 1빙고
        // 혼자 인증 미션('~해주기'): 인증해 준 사람은 칸을 받지 않음
        String loSolo = missionId(st.body(), "하", false);
        Res sr = post("/api/verify/request", a, Map.of("missionId", loSolo));
        Res sc = post("/api/verify/confirm", b, Map.of("token", sr.body().get("token").asString()));
        assertThat(sc.body().get("together").asBoolean()).isFalse();
        assertThat(sc.body().get("myCell").asBoolean()).isFalse();
        assertThat(get("/api/verify/status/" + sr.body().get("token").asString(), a).body().get("partnerCell").asBoolean()).isFalse();
        post("/api/bingo/mark", a, Map.of("cell", 7));

        // 함께 인증 미션: 인증해 준 사람도 같은 칸을 받음, 요청자 화면에도 알려 줌
        String hiTogether = missionId(st.body(), "상", true);
        Res hr = post("/api/verify/request", a, Map.of("missionId", hiTogether));
        String hrToken = hr.body().get("token").asString();
        Res hc = post("/api/verify/confirm", b, Map.of("token", hrToken));
        assertThat(hc.status()).isEqualTo(200);
        assertThat(hc.body().get("together").asBoolean()).isTrue();
        assertThat(hc.body().get("myCell").asBoolean()).isTrue();
        assertThat(get("/api/verify/status/" + hrToken, a).body().get("partnerCell").asBoolean()).isTrue();
        assertThat(get("/api/state", b).body().at("/bingo/pending/상").asInt()).isEqualTo(1);
        // 인증해 준 쪽은 이미 그 미션이 있으니 칸을 또 받지 않음 (요청자만 인증)
        Res hr2 = post("/api/verify/request", sameSex, Map.of("missionId", hiTogether));
        Res hc2 = post("/api/verify/confirm", b, Map.of("token", hr2.body().get("token").asString()));
        assertThat(hc2.status()).isEqualTo(200);
        assertThat(hc2.body().get("myCell").asBoolean()).isFalse();
        assertThat(get("/api/state", b).body().at("/bingo/pending/상").asInt()).isEqualTo(1);
        assertThat(post("/api/bingo/mark", b, Map.of("cell", 4)).status()).isEqualTo(200);
        Res m = post("/api/bingo/mark", a, Map.of("cell", 4));
        assertThat(m.body().get("bingo").asInt()).isEqualTo(1);
        assertThat(m.body().get("newLines").asInt()).isEqualTo(1);

        // '상' 칸은 1개뿐 → 두 번째 '상' 미션은 요청 불가
        assertThat(post("/api/verify/request", a, Map.of("missionId", hi.get(1))).status()).isEqualTo(409);

        Res after = get("/api/state", a);
        assertThat(after.body().at("/bingo/count").asInt()).isEqualTo(1);
        assertThat(after.body().at("/lottery/myTickets").asInt()).isEqualTo(2); // 1빙고 = 2장
        assertThat(get("/api/state", b).body().at("/lottery/myTickets").asInt()).isEqualTo(1); // 0빙고 = 기본 1장

        // 관리자
        assertThat(post("/api/admin/login", null, Map.of("password", "nope")).status()).isEqualTo(401);
        assertThat(get("/api/admin/state", null).status()).isEqualTo(401);
        String admin = admin();
        Res as = get("/api/admin/state", admin);
        assertThat(as.body().at("/bingo/0/name").asString()).isEqualTo("김민준");
        assertThat(as.body().at("/stats/loggedIn").asInt()).isEqualTo(3);

        // 라운드 변경 → 참가자 화면 반영
        assertThat(call("PUT", "/api/admin/settings", admin, Map.of("currentRound", 3)).status()).isEqualTo(200);
        assertThat(get("/api/state", a).body().at("/seating/myTable").asInt()).isEqualTo(3);
        assertThat(call("PUT", "/api/admin/settings", admin, Map.of("currentRound", 4)).status()).isEqualTo(400);
        assertThat(call("PUT", "/api/admin/settings", admin, Map.of("currentRound", 0)).status()).isEqualTo(400); // '공개 전' 단계 없음

        // 마감 직전에 띄워 둔 QR (마감 뒤 스캔하면 요청자에게도 사유가 전달돼야 함)
        String tokenLate = post("/api/verify/request", a, Map.of("missionId", lo.get(4))).body().get("token").asString();

        // 추첨: 빙고 0개여도 모두 1장씩 있으므로 3등부터 6번 모두 뽑히고, 그다음은 추첨 완료
        Res d1 = post("/api/admin/lottery/draw", admin, null);
        assertThat(d1.status()).isEqualTo(200);
        assertThat(d1.body().at("/draw/rank").asInt()).isEqualTo(3);
        for (int i = 1; i < 6; i++) {
            assertThat(post("/api/admin/lottery/draw", admin, null).status()).isEqualTo(200);
        }
        assertThat(post("/api/admin/lottery/draw", admin, null).status()).isEqualTo(409);

        JsonNode lot = get("/api/state", a).body();
        assertThat(lot.at("/bingo/locked").asBoolean()).isTrue();
        assertThat(lot.at("/lottery/results").size()).isEqualTo(6);

        // 빙고 마감 후에는 인증 불가
        Res late = post("/api/verify/confirm", b, Map.of("token", tokenLate));
        assertThat(late.status()).isEqualTo(409);
        assertThat(late.body().get("code").asString()).isEqualTo("bingo_locked");
        JsonNode lateStatus = get("/api/verify/status/" + tokenLate, a).body();
        assertThat(lateStatus.get("status").asString()).isEqualTo("failed");
        assertThat(lateStatus.get("code").asString()).isEqualTo("bingo_locked");
        assertThat(post("/api/verify/request", a, Map.of("missionId", lo.get(2))).status()).isEqualTo(409);

        // 리허설 기록 초기화
        assertThat(post("/api/admin/reset-game", admin, null).status()).isEqualTo(200);
        JsonNode reset = get("/api/state", a).body();
        assertThat(reset.at("/bingo/count").asInt()).isZero();
        assertThat(reset.at("/bingo/locked").asBoolean()).isFalse();
        assertThat(reset.at("/lottery/results").size()).isZero();
    }

    @Test
    @Order(2)
    void 관리자_참가자_미션_자리배치_저장과_검증() throws Exception {
        String admin = admin();
        JsonNode before = get("/api/admin/state", admin).body();

        // 일괄 입력처럼 id 없이 보내도 이름+뒷번호가 같으면 기존 id 유지
        List<Map<String, Object>> people = new ArrayList<>();
        for (JsonNode p : before.get("participants")) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", null);
            row.put("name", p.get("name").asString());
            row.put("gender", p.get("gender").asString());
            row.put("phone4", p.get("phone4").asString());
            people.add(row);
        }
        people.add(Map.of("name", "새참가자", "gender", "F", "phone4", "9999"));
        assertThat(call("PUT", "/api/admin/participants", admin, Map.of("participants", people)).status()).isEqualTo(200);
        JsonNode afterP = get("/api/admin/state", admin).body().get("participants");
        assertThat(afterP.size()).isEqualTo(31);
        assertThat(afterP.get(0).get("id").asString()).isEqualTo(before.at("/participants/0/id").asString());
        login("새참가자", "9999");

        // 중복 참가자 거부
        List<Map<String, Object>> dup = new ArrayList<>(people);
        dup.add(Map.of("name", "새참가자", "gender", "F", "phone4", "9999"));
        assertThat(call("PUT", "/api/admin/participants", admin, Map.of("participants", dup)).status()).isEqualTo(400);

        // 미션 추가: 기존 미션 id 유지
        List<Map<String, Object>> missions = new ArrayList<>();
        missions.add(Map.of("level", "상", "text", "새 미션"));
        for (JsonNode m : before.get("missions")) {
            missions.add(Map.of("id", m.get("id").asString(), "level", m.get("level").asString(), "text", m.get("text").asString()));
        }
        assertThat(call("PUT", "/api/admin/missions", admin, Map.of("missions", missions)).status()).isEqualTo(200);
        JsonNode afterM = get("/api/admin/state", admin).body().get("missions");
        assertThat(afterM.size()).isEqualTo(before.get("missions").size() + 1);
        assertThat(afterM.get(1).get("id").asString()).isEqualTo(before.at("/missions/0/id").asString());
        assertThat(call("PUT", "/api/admin/missions", admin,
                Map.of("missions", List.of(Map.of("level", "최상", "text", "x")))).status()).isEqualTo(400);

        // 자리 배치: 사람마다 자유롭게 조를 정한다 (같은 팀이었던 동성도 갈라 앉을 수 있음)
        String a = login("김민준", "1101");
        String partnerId = before.at("/participants/5/id").asString(); // 1라운드에 김민준과 같은 조였던 남자
        String meId = before.at("/participants/0/id").asString();
        assertThat(before.at("/rounds/0/seats/" + partnerId).asInt()).isEqualTo(before.at("/rounds/0/seats/" + meId).asInt());
        List<Map<String, Object>> rounds = new ArrayList<>();
        for (JsonNode r : before.get("rounds")) {
            Map<String, Integer> seats = new LinkedHashMap<>();
            r.get("seats").properties().forEach(e -> seats.put(e.getKey(), e.getValue().asInt()));
            rounds.add(new LinkedHashMap<>(Map.of("label", r.get("label").asString(), "time", r.get("time").asString(), "seats", seats)));
        }
        @SuppressWarnings("unchecked")
        Map<String, Integer> first = (Map<String, Integer>) rounds.get(0).get("seats");
        first.put(meId, 4);
        first.put(partnerId, 2);
        first.put("p-없는참가자", 1); // 삭제된 참가자는 조용히 무시
        Res ok = call("PUT", "/api/admin/rounds", admin, Map.of("tableCount", 5, "rounds", rounds.subList(0, 2)));
        assertThat(ok.status()).as(String.valueOf(ok.body())).isEqualTo(200);
        JsonNode saved = get("/api/admin/state", admin).body().get("rounds");
        assertThat(saved.size()).isEqualTo(2);
        assertThat(saved.at("/0/seats/" + meId).asInt()).isEqualTo(4);
        assertThat(saved.at("/0/seats/" + partnerId).asInt()).isEqualTo(2);
        assertThat(saved.at("/0/seats").has("p-없는참가자")).isFalse();

        assertThat(call("PUT", "/api/admin/settings", admin, Map.of("currentRound", 1)).status()).isEqualTo(200);
        JsonNode seating = get("/api/state", a).body().get("seating");
        assertThat(seating.get("myTable").asInt()).isEqualTo(4);
        assertThat(seating.at("/round/tables/3/men").toString()).contains("김민준");
        assertThat(seating.at("/round/tables/3/men").toString()).doesNotContain(before.at("/participants/5/name").asString());

        // 조 개수를 벗어난 번호는 거부
        first.put(meId, 6);
        Res bad = call("PUT", "/api/admin/rounds", admin, Map.of("tableCount", 5, "rounds", rounds.subList(0, 1)));
        assertThat(bad.status()).isEqualTo(400);
        assertThat(bad.body().get("error").asString()).contains("1~5");

        // 늦참: 라운드마다 조 개수를 따로 정하고, 오기 전 라운드는 불참(0)으로 둔다
        first.put(meId, ABSENT);
        rounds.get(0).put("tableCount", 5);
        rounds.get(1).put("tableCount", 6);
        @SuppressWarnings("unchecked")
        Map<String, Integer> second = (Map<String, Integer>) rounds.get(1).get("seats");
        second.put(meId, 6);
        Res late = call("PUT", "/api/admin/rounds", admin, Map.of("rounds", rounds.subList(0, 2)));
        assertThat(late.status()).as(String.valueOf(late.body())).isEqualTo(200);
        JsonNode lateRounds = get("/api/admin/state", admin).body().get("rounds");
        assertThat(lateRounds.at("/0/tableCount").asInt()).isEqualTo(5);
        assertThat(lateRounds.at("/1/tableCount").asInt()).isEqualTo(6);
        assertThat(lateRounds.at("/0/seats/" + meId).asInt()).isEqualTo(ABSENT);

        seating = get("/api/state", a).body().get("seating");
        assertThat(seating.get("myTable").asInt()).isEqualTo(ABSENT);
        assertThat(seating.at("/round/tables").size()).isEqualTo(5);
        assertThat(seating.at("/round/tables").toString()).doesNotContain("김민준");

        assertThat(call("PUT", "/api/admin/settings", admin, Map.of("currentRound", 2)).status()).isEqualTo(200);
        seating = get("/api/state", a).body().get("seating");
        assertThat(seating.get("myTable").asInt()).isEqualTo(6);
        assertThat(seating.at("/round/tables").size()).isEqualTo(6);
        assertThat(seating.at("/round/tables/5/men").toString()).contains("김민준");
        assertThat(seating.at("/history/0/table").asInt()).isEqualTo(ABSENT);

        // 라운드의 조 개수를 넘는 번호는 거부 (1라운드는 5개 조)
        first.put(meId, 6);
        Res over = call("PUT", "/api/admin/rounds", admin, Map.of("rounds", rounds.subList(0, 2)));
        assertThat(over.status()).isEqualTo(400);
        assertThat(over.body().get("error").asString()).contains("1~5");
    }

    @Test
    @Order(3)
    void 라운드3_이후_참여_조사() throws Exception {
        String admin = admin();
        assertThat(call("PUT", "/api/admin/settings", admin, Map.of("partyOpen", true)).status()).isEqualTo(200);
        JsonNode people = get("/api/admin/state", admin).body().get("participants");
        JsonNode p0 = people.get(0);
        JsonNode p1 = people.get(1);
        String a = login(p0.get("name").asString(), p0.get("phone4").asString());
        String b = login(p1.get("name").asString(), p1.get("phone4").asString());

        // 조사를 열기 전에는 응답할 수 없다
        assertThat(get("/api/state", a).body().at("/survey/open").asBoolean()).isFalse();
        assertThat(post("/api/survey", a, Map.of("join", true)).status()).isEqualTo(409);

        assertThat(call("PUT", "/api/admin/settings", admin, Map.of("surveyOpen", true)).status()).isEqualTo(200);
        JsonNode mine = get("/api/state", a).body().get("survey");
        assertThat(mine.get("open").asBoolean()).isTrue();
        assertThat(mine.get("join").isNull()).isTrue();

        assertThat(post("/api/survey", a, Map.of("join", false)).status()).isEqualTo(200);
        assertThat(post("/api/survey", a, Map.of("join", true)).status()).isEqualTo(200); // 마감 전에는 바꿀 수 있다
        assertThat(post("/api/survey", b, Map.of("join", false)).status()).isEqualTo(200);
        assertThat(post("/api/survey", b, Map.of()).status()).isEqualTo(400);
        assertThat(get("/api/state", a).body().at("/survey/join").asBoolean()).isTrue();

        JsonNode survey = get("/api/admin/state", admin).body().get("survey");
        assertThat(survey.get("open").asBoolean()).isTrue();
        assertThat(survey.get("join").toString()).contains(p0.get("name").asString());
        assertThat(survey.get("skip").toString()).contains(p1.get("name").asString());
        assertThat(survey.get("join").size() + survey.get("skip").size() + survey.get("none").size()).isEqualTo(people.size());
        assertThat(survey.get("none").size()).isEqualTo(people.size() - 2);

        // 참가자 명단을 다시 저장해도 응답은 남는다
        List<Map<String, Object>> list = new ArrayList<>();
        for (JsonNode p : people) {
            list.add(Map.of("id", p.get("id").asString(), "name", p.get("name").asString(),
                    "gender", p.get("gender").asString(), "phone4", p.get("phone4").asString()));
        }
        assertThat(call("PUT", "/api/admin/participants", admin, Map.of("participants", list)).status()).isEqualTo(200);
        assertThat(get("/api/admin/state", admin).body().at("/survey/join").size()).isEqualTo(1);

        // 마감 후에는 바꿀 수 없고, 명단은 그대로
        assertThat(call("PUT", "/api/admin/settings", admin, Map.of("surveyOpen", false)).status()).isEqualTo(200);
        assertThat(post("/api/survey", a, Map.of("join", false)).status()).isEqualTo(409);
        assertThat(get("/api/admin/state", admin).body().at("/survey/join").size()).isEqualTo(1);

        // 리허설 기록 초기화는 응답을 지우고 조사를 닫는다
        assertThat(call("PUT", "/api/admin/settings", admin, Map.of("surveyOpen", true)).status()).isEqualTo(200);
        assertThat(post("/api/survey", b, Map.of("join", true)).status()).isEqualTo(200);
        assertThat(post("/api/admin/reset-game", admin, null).status()).isEqualTo(200);
        assertThat(get("/api/admin/state", admin).body().at("/survey/none").size()).isEqualTo(people.size());
        assertThat(get("/api/admin/state", admin).body().at("/survey/open").asBoolean()).isFalse();
    }

    @Test
    @Order(4)
    void 추첨_응답이_끊겨_다시_눌러도_한_번만_뽑힌다() throws Exception {
        String admin = admin();
        assertThat(post("/api/admin/reset-game", admin, null).status()).isEqualTo(200);

        assertThat(post("/api/admin/lottery/draw", admin, Map.of("drawn", 0)).status()).isEqualTo(200);
        // 화면은 아직 0번 뽑은 줄 알고 다시 누름 → 뽑지 않고 거절
        assertThat(post("/api/admin/lottery/draw", admin, Map.of("drawn", 0)).status()).isEqualTo(409);
        assertThat(get("/api/admin/state", admin).body().at("/lottery/draws").size()).isEqualTo(1);
        // 결과를 새로 불러온 뒤에는 이어서 뽑힌다
        assertThat(post("/api/admin/lottery/draw", admin, Map.of("drawn", 1)).status()).isEqualTo(200);
        assertThat(get("/api/admin/state", admin).body().at("/lottery/draws").size()).isEqualTo(2);

        assertThat(post("/api/admin/reset-game", admin, null).status()).isEqualTo(200);
    }

    private int adminLoginFrom(String ip, String password) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/admin/login"))
                .header("Content-Type", "application/json")
                .header("X-Forwarded-For", ip)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("password", password))))
                .build(), HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    @Test
    @Order(5)
    void 다른_사람의_로그인_실패가_관리자_로그인을_막지_않는다() throws Exception {
        // 참가자 로그인 창에 관리자용 기록과 같은 이름을 넣어도 섞이지 않는다
        for (int i = 0; i < 10; i++) {
            assertThat(post("/api/login", null, Map.of("name", "#admin", "phone4", "0000")).status()).isEqualTo(401);
        }
        assertThat(post("/api/login", null, Map.of("name", "#admin", "phone4", "0000")).status()).isEqualTo(429);
        assertThat(adminLoginFrom("203.0.113.1", "test-admin")).isEqualTo(200);

        // 관리자 비밀번호를 계속 틀린 곳만 막히고, 다른 곳에서는 로그인된다
        for (int i = 0; i < 10; i++) assertThat(adminLoginFrom("203.0.113.2", "nope")).isEqualTo(401);
        assertThat(adminLoginFrom("203.0.113.2", "test-admin")).isEqualTo(429);
        assertThat(adminLoginFrom("203.0.113.1", "test-admin")).isEqualTo(200);
    }

    private static final int ABSENT = 0;
}
