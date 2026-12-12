# SOLO PARTY

12월 19일 솔로파티용 웹 서비스입니다. 참가자는 QR로 들어와 **이름 + 휴대폰 뒷번호 4자리**로 로그인합니다.

- **자리**: 지금 라운드에서 내가 몇 조인지, 같은 조에 누가 있는지 봅니다. 동성 3명이 한 팀으로 같이 이동하고, 총 3라운드입니다.
- **빙고**: 3×3 판(중 하 중 / 하 상 하 / 중 하 중)입니다. 미션을 하고 상대에게 QR로 인증받으면 같은 난이도 칸 하나를 지울 수 있습니다.
- **추첨**: 빙고 개수에 따라 추첨권을 받습니다 (0빙고 1장 · 1~2빙고 2장 · 3~7빙고 3장 · 8빙고 5장). 3등 3명 → 2등 2명 → 1등 1명 순서로 비복원 추첨합니다.
- **관리자** (`/admin`): 라운드 진행, 참가자·미션·자리 배치 입력, 빙고 현황, 추첨 무대(전체 화면)를 관리합니다.

## 기술 스택

| 구분 | 기술 |
|---|---|
| 언어 | Java 21 |
| 백엔드 | Spring Boot 4.2 (Spring Web MVC, Spring Data JPA / Hibernate) |
| 데이터베이스 | H2 2.5 파일 모드 (`AUTO_SERVER=TRUE`라서 앱 실행 중에도 IntelliJ 등으로 열람 가능) |
| QR 생성 | ZXing 3.5 (서버) |
| QR 스캔 | 브라우저 카메라(`getUserMedia`) + jsQR (`static/vendor/jsQR.js`) |
| 프런트엔드 | 바닐라 HTML / CSS / JavaScript ES 모듈 (프레임워크·빌드 없음), 폴링으로 상태 갱신 |
| 폰트 | Pretendard (jsDelivr CDN) |
| 빌드 · 테스트 | Gradle 9 (Wrapper), JUnit 5 |
| 배포 | Docker 멀티 스테이지 빌드 (Eclipse Temurin 21), Cloudflare Tunnel 또는 Caddy로 HTTPS |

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

## 휴대폰에서 테스트 (HTTPS)

QR 스캔에 카메라를 쓰므로 HTTPS가 필요합니다. 가장 빠른 방법은 Cloudflare 임시 터널입니다.

```bash
cloudflared tunnel --url http://localhost:8080
```

출력되는 `https://….trycloudflare.com` 주소로 접속하면 됩니다. 이 주소는 실행할 때마다 바뀝니다.

## 배포 (AWS Lightsail / EC2)

30명 규모에는 가장 작은 인스턴스(1GB 메모리)로 충분합니다.

```bash
# 서버에서 (Docker 설치 후)
docker build -t solo-party .
docker run -d --name solo-party --restart unless-stopped \
  -p 8080:8080 -v solo-party-data:/data \
  -e ADMIN_PASSWORD='바꿀-비밀번호' -e PUBLIC_URL='https://내-도메인' \
  solo-party
```

HTTPS는 아래 둘 중 하나로 붙입니다.

- **Caddy** (도메인이 있을 때): `내-도메인 { reverse_proxy localhost:8080 }` 한 줄이면 인증서가 자동으로 발급됩니다. 보안 그룹에서 80/443 포트를 여세요.
- **Cloudflare Tunnel**: 서버에서 `cloudflared`를 돌리면 포트를 열지 않아도 됩니다.

서버는 한 대만 띄우세요. 인증 QR 대기 상태를 메모리에 두기 때문입니다.

## 구조

```
src/main/java/com/soloparty
├─ domain/   JPA 엔티티, 리포지토리
├─ game/     규칙(GameRules), 서비스(GameService), 화면 데이터(StateViews), 더미 데이터
└─ web/      REST API (ParticipantApi, AdminApi), 페이지 라우팅
src/main/resources/static   프런트엔드 (빌드 없는 ES 모듈)
```
