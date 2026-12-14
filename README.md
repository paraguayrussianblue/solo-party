# SOLO PARTY

2026년 12월 19일 솔로파티용 웹 서비스입니다. 참가자는 QR로 들어와 **이름 + 휴대폰 뒷번호 4자리**로 로그인합니다.

- **입장**: 관리자가 **입장 허용 · 파티 시작**을 누르기 전까지는 로그인해도 대기 화면만 보입니다. 이때는 인증과 칸 지우기도 서버에서 막습니다. 입장이 열리면 참가자 화면이 새로고침 없이 바로 바뀌고, **입장 닫기**를 누르면 모두 다시 대기 화면으로 돌아갑니다.
- **자리**: 지금 라운드에서 내가 몇 조인지, 같은 조에 누가 있는지 봅니다. 라운드마다 사람마다 조가 새로 정해져서 같은 조였던 사람들도 자유롭게 흩어지고, 총 3라운드입니다. 관리자 화면의 **자동 배치**가 조별 남녀 수를 맞추고 이미 만난 사람과는 되도록 다시 만나지 않게 섞어 줍니다.
- **빙고**: 3×3 판입니다. 미션을 하고 상대에게 QR로 인증받으면 해당 난이도 칸 하나를 지울 수 있습니다.
- **추첨**: 빙고 개수에 따라 추첨권을 받습니다 (0빙고 1장 · 1-2빙고 2장 · 3-7빙고 3장 · 8빙고 5장). 3등 3명 → 2등 2명 → 1등 1명 순서로 비복원 추첨합니다.
- **관리자** (`/admin`): 입장 허용, 라운드 진행, 참가자·미션·자리 배치 입력, 빙고 현황, 추첨 무대(전체 화면)를 관리합니다.

## 기술 스택

| 구분 | 기술 |
|---|---|
| 언어 | Java 21 |
| 백엔드 | Spring Boot 4.2 (Spring Web MVC, Spring Data JPA / Hibernate) |
| 데이터베이스 | H2 2.5 파일 모드 (`AUTO_SERVER=TRUE`라서 앱 실행 중에도 IntelliJ 등으로 열람 가능) |
| QR 생성 | ZXing 3.5 (서버) |
| QR 스캔 | 브라우저 카메라(`getUserMedia`) + jsQR (`static/vendor/jsQR.js`) |
| 프런트엔드 | 바닐라 HTML / CSS / JavaScript ES 모듈, 폴링으로 상태 갱신 |
| 폰트 | Pretendard (jsDelivr CDN) |
| 빌드 · 테스트 | Gradle 9 (Wrapper), JUnit 5 |
| 배포 | AWS EC2 (Ubuntu) + systemd로 jar 실행, Caddy 리버스 프록시로 HTTPS 자동 발급, DuckDNS 도메인 |

## 실행

JDK 21 이상이 필요합니다.

```bash
./gradlew bootRun          # http://localhost:8080 , 관리자: http://localhost:8080/admin
./gradlew test             # 테스트
./gradlew bootJar          # build/libs/solo-party.jar
java -jar build/libs/solo-party.jar
```

처음 실행하면 더미 데이터(참가자 30명, 미션 15개, 3라운드)가 들어갑니다.
데이터는 `./data/soloparty.mv.db` (H2 파일)에 저장됩니다. 지우면 다시 더미 데이터로 시작합니다.

| 환경 변수 | 기본값 | 설명 |
|---|---|---|
| `PORT` | `8080` | 서버 포트 |
| `ADMIN_PASSWORD` | `admin1219` | 관리자 비밀번호 (**실제 행사 전에 꼭 바꾸세요**) |
| `DATA_DIR` | `./data` | DB 파일 위치 |
| `PUBLIC_URL` | (자동) | 입장 QR에 넣을 주소 (예: `https://party.example.com`) |


## 배포 (AWS EC2)

운영 주소는 **https://soloparty.duckdns.org** (관리자: `/admin`)입니다.

| 항목 | 구성 |
|---|---|
| 서버 | EC2 `t3.micro` · 서울 리전(ap-northeast-2) · Ubuntu 26.04 · 탄력적 IP · 스왑 1GB |
| 실행 | Java 21 (`openjdk-21-jre-headless`)로 jar 직접 실행, systemd 서비스 `solo-party` |
| HTTPS | Caddy가 인증서를 자동 발급하고 `localhost:8080`으로 프록시 |
| 도메인 | DuckDNS 무료 서브도메인. A 레코드를 탄력적 IP로 연결 |
| 데이터 | `/opt/solo-party/data` (H2 파일) |
| 설정 | `/opt/solo-party/app.env` (`chmod 600`. 관리자 비밀번호가 들어 있으니 커밋하지 마세요) |

서버는 한 대만 띄우세요. 인증 QR 대기 상태를 메모리에 두기 때문입니다.

새 DB나 입장 기능이 생기기 전의 DB는 **입장이 닫힌 상태**로 시작합니다. 파티 당일(또는 테스트할 때) 관리자 화면 진행 탭 맨 위의 **입장 허용 · 파티 시작**을 눌러 주세요.


## 구조

```
src/main/java/com/soloparty
├─ domain/   JPA 엔티티, 리포지토리
├─ game/     규칙(GameRules), 서비스(GameService), 화면 데이터(StateViews), 더미 데이터
└─ web/      REST API (ParticipantApi, AdminApi), 페이지 라우팅
src/main/resources/static   프런트엔드 (빌드 없는 ES 모듈)
```
