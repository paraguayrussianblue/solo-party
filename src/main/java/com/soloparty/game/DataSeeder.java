package com.soloparty.game;

import com.soloparty.AppProperties;
import com.soloparty.domain.Mission;
import com.soloparty.domain.PartyRound;
import com.soloparty.domain.Participant;
import com.soloparty.domain.Repositories.MissionRepository;
import com.soloparty.domain.Repositories.ParticipantRepository;
import com.soloparty.domain.Repositories.PartyRoundRepository;
import com.soloparty.domain.Repositories.SettingsRepository;
import com.soloparty.domain.Settings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * DB가 비어 있으면 더미 데이터를 넣는다. 웹 서버가 요청을 받기 전에 실행된다. 실제 데이터는 관리자 페이지(/admin)에서 입력한다.
 * 더미 참가자 로그인: 남자 1101~1115, 여자 2201~2215 (아래 목록 순서대로)
 */
@Component
public class DataSeeder implements SmartInitializingSingleton {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    static final List<String> MEN = List.of("김민준", "이서준", "박도윤", "최예준", "정시우", "강하준", "조주원", "윤지호",
            "장지후", "임준우", "한도현", "오건우", "서우진", "신선우", "권연우");
    static final List<String> WOMEN = List.of("김서연", "이서윤", "박지우", "최서현", "정민서", "강하은", "조하윤", "윤채원",
            "장지유", "임수아", "한지민", "오다은", "서예은", "신수빈", "권하린");

    static final String[][] MISSIONS = {
            {"하", "상대방과 하이파이브 하기"},
            {"하", "상대방과 건배하기"},
            {"하", "상대방의 이름을 세 번 불러주기"},
            {"하", "상대방의 오늘 옷차림 칭찬하기"},
            {"하", "상대방과 가위바위보해서 이기기"},
            {"하", "상대방의 MBTI 맞히기"},
            {"중", "상대방과 함께 셀카 찍기"},
            {"중", "상대방과 공통점 3가지 찾기"},
            {"중", "상대방에게 어울리는 별명 지어주기"},
            {"중", "상대방과 손가락 하트 함께 만들기"},
            {"중", "상대방과 10초 동안 눈 마주치기"},
            {"중", "상대방의 최애 음식 알아내고 맛집 추천받기"},
            {"상", "상대방의 이름으로 즉석 삼행시 지어주기"},
            {"상", "상대방에게 노래 한 소절 불러주기"},
            {"상", "상대방과 연락처 교환하기"},
    };

    static final String[] TIMES = {"19:00 ~ 19:40", "19:40 ~ 20:20", "20:20 ~ 21:00"};

    private final SettingsRepository settingsRepo;
    private final ParticipantRepository participantRepo;
    private final MissionRepository missionRepo;
    private final PartyRoundRepository roundRepo;
    private final AppProperties props;
    private final Environment env;
    private final TransactionTemplate tx;
    private final JdbcTemplate jdbc;

    public DataSeeder(SettingsRepository settingsRepo, ParticipantRepository participantRepo,
                      MissionRepository missionRepo, PartyRoundRepository roundRepo,
                      AppProperties props, Environment env, TransactionTemplate tx, DataSource dataSource) {
        this.settingsRepo = settingsRepo;
        this.participantRepo = participantRepo;
        this.missionRepo = missionRepo;
        this.roundRepo = roundRepo;
        this.props = props;
        this.env = env;
        this.tx = tx;
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Override
    public void afterSingletonsInstantiated() {
        tx.executeWithoutResult(status -> {
            migrateTeamSeating();
            if (settingsRepo.count() == 0) {
                seed();
                log.info("더미 데이터를 만들었어요 (참가자 30명, 미션 {}개, {}라운드)", MISSIONS.length, TIMES.length);
            }
        });
    }

    @EventListener(ApplicationReadyEvent.class)
    public void announce() {
        String port = env.getProperty("local.server.port", env.getProperty("server.port", "8080"));
        log.info("🎄 솔로파티 서버 실행 중: http://localhost:{}  (관리자: /admin)", port);
        if (AppProperties.DEFAULT_ADMIN_PASSWORD.equals(props.adminPassword())) {
            log.warn("관리자 비밀번호가 기본값(admin1219)이에요. 배포할 때는 ADMIN_PASSWORD 환경변수를 꼭 설정하세요.");
        }
    }

    /**
     * 예전 DB 변환: 동성 팀 단위 배치(round_table: 라운드·조마다 남자팀/여자팀 번호 + participant.team)를
     * 사람 단위 배치(round_seat)로 옮기고 예전 테이블을 지운다. 예전 테이블이 없으면 아무것도 하지 않는다.
     */
    private void migrateTeamSeating() {
        Integer old = jdbc.queryForObject(
                "select count(*) from information_schema.tables where upper(table_name) = 'ROUND_TABLE'", Integer.class);
        if (old == null || old == 0) return;
        Integer existing = jdbc.queryForObject("select count(*) from round_seat", Integer.class);
        int moved = 0;
        if (existing != null && existing == 0) {
            List<Map<String, Object>> people = jdbc.queryForList("select id, gender, team from participant where team is not null");
            for (Map<String, Object> t : jdbc.queryForList("select round_id, table_index, men_team, women_team from round_table")) {
                for (Map<String, Object> p : people) {
                    Object team = "M".equals(p.get("GENDER")) ? t.get("MEN_TEAM") : t.get("WOMEN_TEAM");
                    if (team != null && ((Number) team).intValue() == ((Number) p.get("TEAM")).intValue()) {
                        jdbc.update("insert into round_seat (round_id, participant_id, table_no) values (?, ?, ?)",
                                t.get("ROUND_ID"), p.get("ID"), ((Number) t.get("TABLE_INDEX")).intValue() + 1);
                        moved++;
                    }
                }
            }
        }
        jdbc.execute("drop table round_table");
        log.info("팀 단위 자리 배치를 사람 단위로 옮겼어요 ({}자리)", moved);
    }

    private void seed() {
        Settings s = new Settings();
        s.setTitle("SOLO PARTY");
        s.setDate("2026.12.19");
        s.setTableCount(5);
        s.setCurrentRound(1);
        settingsRepo.save(s);

        List<Participant> people = new ArrayList<>();
        for (int i = 0; i < MEN.size(); i++) {
            people.add(new Participant(String.format("p%02d", i + 1), i, MEN.get(i), "M", String.valueOf(1101 + i)));
        }
        for (int i = 0; i < WOMEN.size(); i++) {
            people.add(new Participant(String.format("p%02d", i + 16), i + 15, WOMEN.get(i), "F", String.valueOf(2201 + i)));
        }
        participantRepo.saveAll(people);

        List<Mission> missions = new ArrayList<>();
        for (int i = 0; i < MISSIONS.length; i++) {
            // "~해주기"처럼 한쪽만 하는 미션은 혼자 인증, 나머지는 함께 인증
            boolean together = !MISSIONS[i][1].contains("주기") && !MISSIONS[i][1].contains("칭찬");
            missions.add(new Mission(String.format("m%02d", i + 1), i, MISSIONS[i][0], MISSIONS[i][1], together));
        }
        missionRepo.saveAll(missions);

        for (int r = 0; r < TIMES.length; r++) {
            roundRepo.save(new PartyRound(r, (r + 1) + "라운드", TIMES[r], 5, GameRules.defaultSeats(people, 5, r)));
        }
    }
}
