# 🎬 CineChat - AI 영화 정보 봇

**디스코드와 웹 채팅**에서 영화에 대해 자연스럽게 묻고 답할 수 있는 AI 영화 정보 봇입니다.

TMDB의 영화 정보를 PostgreSQL(pgvector)에 저장해 검색하고, 내 PC에서 실행되는 LLM(Ollama)이 답변을 만듭니다. 감독, 개봉일, 상영 시간처럼 답이 정해진 질문은 LLM에 맡기지 않고 **저장된 값으로 직접 답해** 잘못된 정보를 줄였습니다.

변경 내역은 [CHANGELOG.md](CHANGELOG.md)에 있습니다.

## 목차

- [주요 기능](#주요-기능)
- [사용 예시](#사용-예시)
- [기술 스택](#기술-스택)
- [시스템 구조](#시스템-구조)
- [질문 처리 과정](#질문-처리-과정)
- [설치와 실행](#설치와-실행)
- [외부에서 접속하기](#외부에서-접속하기)
- [프로젝트 구조](#프로젝트-구조)
- [문제 해결 과정](#문제-해결-과정)
- [알려진 제한](#알려진-제한)

---

## 주요 기능

- **이어지는 대화**: 한 번 이야기한 영화를 기억해, 제목을 다시 말하지 않아도 답합니다.
- **영화 정보**: 감독, 출연진과 배역, 개봉일, 상영 시간, 평점, 장르, 줄거리를 알려 줍니다.
- **영화 추천**: 장르, 소재, 비슷한 영화로 추천합니다. "다른 거 추천해줘"도 이해합니다.
- **내용으로 찾기**: 제목을 몰라도 내용을 설명하면 저장된 영화 중에서 찾습니다.
- **감독·배우 작품**: TMDB의 실제 작품 목록으로 답합니다.
- **자동 저장**: 처음 묻는 영화는 TMDB에서 찾아 DB에 저장하고, 다음부터 재사용합니다.
- **웹 채팅 화면**: 포스터와 평점이 있는 영화 카드, 최근 대화 저장과 삭제, 휴대폰 화면을 지원합니다.

---

## 사용 예시

### 이어지는 대화

```text
나  인셉션 몇 시간이야?
봇  인셉션은 2시간 28분이에요. 꽤 긴 편이니 여유 있을 때 보시는 게 좋아요!

나  감독은 누구야?
봇  인셉션은 크리스토퍼 놀란(Christopher Nolan) 감독이 만들었어요.

나  그럼 기생충은?
봇  기생충은 봉준호(Bong Joon Ho) 감독이 만들었어요.

나  둘 중에 뭐가 더 길어?
봇  상영 시간이 긴 순서는 인셉션(148분), 기생충(131분)이에요.

나  그 감독이 만든 다른 영화는?
봇  봉준호 감독의 다른 영화로는 설국열차(2013), 살인의 추억(2003), 옥자(2017), 미키 17(2025), 괴물(2006) 등이 있어요.
```

### 할 수 있는 질문

| 종류 | 예시 |
|---|---|
| 영화 정보 | `인셉션`, `인셉션 감독 누구야?` |
| 장르 추천 | `웃긴 한국 영화 추천` |
| 소재 추천 | `공룡이 나오는 영화` |
| 비슷한 영화 | `인터스텔라 같은 영화 추천해줘` |
| 내용으로 찾기 | `꿈속에 들어가서 생각을 훔치는 영화` |
| 감독·배우 작품 | `봉준호 감독 영화 추천해줘`, `톰 하디 나오는 영화` |

### 디스코드

서버 채널에서는 봇을 멘션하고 `!영화` 뒤에 질문을 씁니다. 봇과의 개인 메시지(DM)에서는 멘션 없이 써도 됩니다.

```text
@봇이름 !영화 인셉션 감독 누구야?
```

채널과 사용자별로 대화를 30분 동안 기억합니다.

### 웹

봇을 실행하고 <http://localhost:8080>에 접속합니다. 최근 대화 10개는 사용 중인 브라우저에 저장됩니다.

---

## 기술 스택

| 구분 | 기술 |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.1.0 |
| Discord | JDA 6.1.2 |
| Movie API | TMDB API |
| LLM | Ollama - `gemma3:4b` |
| Embedding | Ollama - `embeddinggemma` (768차원) |
| Database | PostgreSQL 18 + pgvector |
| Database Access | Spring JDBC (`JdbcTemplate`) |
| HTTP Client | Spring WebClient |
| Web | HTML, CSS, JavaScript |
| 외부 접속 | Tailscale Serve |
| Build / Test | Maven, JUnit |

---

## 시스템 구조

```text
   Discord                  웹 브라우저
      │                         │  POST /api/chat
      ▼                         ▼
  DiscordBot              ChatController
      │                         │
      │                    ChatService (영화 카드)
      └───────────┬─────────────┘
                  ▼
         ConversationService ──── 이전 대화로 어떤 영화인지 파악
                  │
      ┌───────────┼──────────────────┐
      ▼           ▼                  ▼
 Filmography   RagService ───▶ Recommendation
   Service        │               Service
      │           │                  │
      │           ├──▶ VectorStoreService ──▶ PostgreSQL + pgvector
      │           ├──▶ MovieFactAnswer (저장된 값으로 답변)
      │           └──▶ OllamaService ───────▶ Ollama
      │           │                  │
      └───────────┴──▶ TMDB API ◀────┘
```

디스코드와 웹은 같은 `ConversationService`를 사용하므로 같은 방식으로 답합니다.

---

## 질문 처리 과정

### 1. 대화 맥락 파악

최근 대화 4번을 참고해 무엇을 묻는지 알아냅니다. 자주 쓰는 표현은 코드의 규칙으로 먼저 처리하고, 나머지만 LLM이 판단합니다.

```text
질문 + 이전 대화
   ↓
감독·배우의 작품 질문인가?  → TMDB 작품 목록
   ↓ 아니요
추천 요청인가?              → TMDB에서 3편 추천
   ↓ 아니요
"두 번째 영화", "그럼 기생충은?" 같은 표현인가?  → 해당 영화
   ↓ 아니요
LLM이 질문의 의도와 영화 판단
```

### 2. 영화 검색

```text
DB에서 제목 검색 (띄어쓰기, 대소문자 무시)
   ├─ 있음 → 저장된 정보 사용
   └─ 없음 → TMDB 검색 → 한 편 선택 → 상세 조회 → 임베딩 → DB 저장
```

제목 없이 내용을 설명한 질문은 pgvector의 코사인 유사도로 검색합니다. 유사도가 `0.38` 이상인 영화만 사용하고, 없으면 질문의 장르나 소재로 추천합니다.

### 3. 답변 생성

| 질문 | 답변 방법 |
|---|---|
| 상영 시간, 감독, 개봉일, 평점, 비교 | 저장된 값으로 코드가 답변 |
| 감독·배우의 작품 | TMDB 작품 목록으로 코드가 답변 |
| 추천 | TMDB 정보를 그대로 표시 |
| 줄거리, 소개 등 | 영화 정보를 전달해 LLM이 답변 |
| 수상, 흥행 등 저장하지 않는 정보 | 모른다고 답변 |

LLM이 근거 없는 작품 이름을 말하면 `AnswerGuard`가 그 문장을 지웁니다.

---

## 설치와 실행

### 1. 준비물

- Java 21, Maven
- [Ollama](https://ollama.com)
- PostgreSQL과 [pgvector](https://github.com/pgvector/pgvector) 확장
- [TMDB](https://www.themoviedb.org/settings/api) API 읽기 액세스 토큰
- [Discord](https://discord.com/developers/applications) 봇 토큰 (웹만 사용하면 필요 없음)

### 2. AI 모델 받기

```powershell
ollama pull gemma3:4b
ollama pull embeddinggemma
```

### 3. 데이터베이스 만들기

`postgres` 데이터베이스에서 실행합니다.

```sql
CREATE SCHEMA IF NOT EXISTS moviebot;
CREATE EXTENSION IF NOT EXISTS vector SCHEMA moviebot;

CREATE TABLE IF NOT EXISTS moviebot.movie_documents (
    id         BIGSERIAL PRIMARY KEY,
    title      VARCHAR(255) NOT NULL,
    content    TEXT NOT NULL,
    embedding  moviebot.vector(768) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
```

### 4. 비밀 설정 파일 만들기

`movie-bot/src/main/resources/application-local.properties` 파일을 만들고 값을 채웁니다. 이 파일은 `.gitignore`에 있어 저장소에 올라가지 않습니다.

```properties
discord.bot.token=디스코드_봇_토큰
tmdb.api.token=TMDB_읽기_액세스_토큰
spring.datasource.password=PostgreSQL_비밀번호
```

### 5. 실행

`pom.xml`이 있는 안쪽 `movie-bot` 폴더에서 실행합니다.

```powershell
cd movie-bot
mvn spring-boot:run
```

디스코드 없이 웹만 사용하려면 이렇게 실행합니다.

```powershell
mvn spring-boot:run "-Dspring-boot.run.arguments=--discord.bot.enabled=false"
```

### 6. 테스트

```powershell
mvn test
```

### 주요 설정

[application.properties](movie-bot/src/main/resources/application.properties)에서 바꿀 수 있습니다.

| 설정 | 기본값 | 설명 |
|---|---|---|
| `server.address` | `127.0.0.1` | 이 PC에서만 직접 접속 허용 |
| `test-api.enabled` | `false` | 개발용 테스트 API 사용 여부 |
| `discord.bot.enabled` | `true` | 디스코드 봇 사용 여부 |
| `ollama.model` | `gemma3:4b` | 답변 모델 |
| `ollama.embedding.model` | `embeddinggemma` | 임베딩 모델 |

임베딩 모델을 바꾸면 저장된 벡터를 다시 계산하고 유사도 기준값도 다시 정해야 합니다.

---

## 외부에서 접속하기

[Tailscale](https://tailscale.com)로 **초대한 사람의 기기에서만** 접속할 수 있습니다. 봇은 인터넷에 공개되지 않습니다.

1. PC에 Tailscale을 설치하고 로그인합니다.
2. Tailscale 관리 페이지의 **Access controls**에서 초대한 사람은 웹 화면(443)만 쓸 수 있게 제한합니다.

   ```json
   "grants": [
     { "src": ["autogroup:member"], "dst": ["*"], "ip": ["*"] },
     { "src": ["autogroup:shared"], "dst": ["*"], "ip": ["443"] }
   ]
   ```

3. 웹 채팅을 연결합니다. 실행하면 `https://PC이름.○○○.ts.net` 형식의 주소가 나옵니다.

   ```powershell
   tailscale serve --bg 8080
   ```

4. 내 휴대폰은 같은 계정으로 로그인하고, 다른 사람은 **Machines → Share**로 초대합니다.

- PC, 봇, Ollama, PostgreSQL이 켜져 있을 때만 접속됩니다.
- 웹 화면에 로그인 기능이 없으므로 인터넷 전체에 공개하는 `tailscale funnel`은 사용하지 않습니다.
- `DNS_PROBE_FINISHED_NXDOMAIN` 오류가 나오면 Tailscale이 연결됐는지, 초대를 수락했는지 확인하고 휴대폰의 **프라이빗 DNS**를 꺼 봅니다.

---

## 프로젝트 구조

```text
movie-bot/
├── CHANGELOG.md
├── README.md
└── movie-bot/
    ├── pom.xml
    └── src/
        ├── main/
        │   ├── java/com/moviebot/movie_bot/
        │   │   ├── controller/   웹 채팅 API, 개발용 테스트 API
        │   │   ├── discord/      디스코드 봇, 대화 기억
        │   │   ├── dto/          데이터 전달 객체
        │   │   ├── rag/          영화 문서, 검색 결과
        │   │   └── service/      대화, 검색, 추천, 답변 생성
        │   └── resources/
        │       ├── application.properties
        │       └── static/       웹 채팅 화면
        └── test/
```

### 주요 클래스

| 클래스 | 역할 |
|---|---|
| `DiscordBot` | 디스코드 메시지 수신과 답변 전송 |
| `ConversationMemory` | 디스코드 대화를 채널과 사용자별로 기억 |
| `ChatController`, `ChatService` | 웹 채팅 API와 영화 카드 |
| `ConversationService` | 이전 대화를 참고해 어떤 영화에 대한 질문인지 판단 |
| `RagService` | 영화 검색, TMDB 조회와 저장, 답변 생성 흐름 |
| `QuestionAnalyzer` | 추천 요청인지, 내용을 설명한 질문인지 구분 |
| `RecommendationService` | 장르, 소재, 비슷한 영화 추천 |
| `FilmographyService` | 감독과 배우의 작품 목록 |
| `MovieFactAnswer` | 답이 정해진 질문에 저장된 값으로 답변 |
| `AnswerGuard` | LLM 답변에서 근거 없는 작품 이름 제거 |
| `MovieService`, `TmdbService` | 영화 선택, 저장, TMDB API 호출 |
| `VectorStoreService` | PostgreSQL 저장, 제목 검색, 벡터 검색 |
| `EmbeddingService`, `OllamaService` | 임베딩 생성, LLM 호출 |

---

## 문제 해결 과정

### LLM이 사실을 지어내는 문제

작은 모델은 감독이 만들지 않은 영화를 만들었다고 답하거나, 상영 시간을 잘못 비교했습니다. 프롬프트만으로는 막기 어려워 역할을 나눴습니다.

- 답이 정해진 질문은 코드가 저장된 값이나 TMDB 목록으로 답합니다.
- LLM은 줄거리나 소개처럼 글을 만드는 일에만 사용합니다.
- LLM 답변에 근거 없는 작품 이름이 있으면 그 문장을 지웁니다.

### 관련 없는 영화가 검색되는 문제

처음에는 유사도 기준값이 `0.60`이라 "인셉션"을 물어도 "오디세이"(0.659)가 검색됐습니다. `0.80`으로 올려도 한국어 질문을 제대로 구분하지 못해, 임베딩 모델을 `nomic-embed-text`에서 `embeddinggemma`로 바꾸고 기준값을 `0.38`로 다시 정했습니다. 기준값은 모델마다 다르며, `0.38`은 이 프로젝트에서 테스트해 정한 값입니다.

### TMDB를 너무 많이 호출하는 문제

검색된 모든 영화를 상세 조회하던 것을 선택한 한 편만 조회하도록 바꿔, 질문 하나당 최대 81번이던 호출을 5번으로 줄였습니다.

### 저장한 영화가 사라지는 문제

메모리에 저장하던 영화와 벡터를 PostgreSQL + pgvector로 옮겨, 봇을 다시 시작해도 유지됩니다.

---

## 알려진 제한

- 제목이 같은 영화(리메이크작 등)는 한 편만 저장됩니다.
- 내용으로 찾기는 DB에 저장된 영화만 검색합니다.
- 줄거리와 소개는 LLM이 만들기 때문에 틀릴 수 있습니다.
- 웹의 최근 대화는 브라우저마다 따로 저장되어 다른 기기에서 볼 수 없습니다.

---

영화 정보와 이미지는 [TMDB](https://www.themoviedb.org)에서 제공합니다. 이 프로젝트는 TMDB API를 사용하지만 TMDB의 보증이나 인증을 받지 않았습니다.
