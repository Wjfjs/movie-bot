# 🎬 CineChat - AI 영화 정보 봇

> 디스코드와 웹에서 영화 이야기를 나누듯 묻고 답하는 **RAG 기반 AI 챗봇**

"인셉션 몇 시간이야?", "감독은 누구야?", "그럼 기생충은?"처럼 이어서 물어도 대화의 맥락을 이해하고 답합니다.

TMDB의 영화 정보를 PostgreSQL(pgvector)에 저장해 검색하고, 내 PC에서 실행되는 LLM(Ollama)이 답변을 만듭니다. 작은 LLM이 사실을 지어내는 문제를 줄이기 위해 **사실은 코드가, 문장은 LLM이** 맡도록 설계했습니다.

![인터스텔라와 비슷한 영화 세 편을 포스터 카드로 추천하는 CineChat 화면](docs/images/recommend.png)

### 핵심 요약

- **RAG**: 제목 검색, 벡터 검색, TMDB 검색을 단계적으로 연결
- **대화 맥락 추론**: 코드 규칙과 LLM을 함께 사용해 제목 없는 질문도 이해
- **지어낸 답변 방지**: 답이 정해진 질문은 저장된 값으로 답하고, 근거 없는 작품 이름은 제거
- **TMDB 호출 감소**: 질문 하나당 최대 81번 → 5번
- **테스트**: 단위 테스트를 포함한 자동 테스트 75개

## 목차

- [주요 기능](#주요-기능)
- [화면](#화면)
- [사용 예시](#사용-예시)
- [기술 스택](#기술-스택)
- [시스템 구조](#시스템-구조)
- [핵심 구현](#핵심-구현)
- [문제 해결 과정](#문제-해결-과정)
- [프로젝트 구조](#프로젝트-구조)
- [실행 방법](#실행-방법)
- [외부에서 접속하기](#외부에서-접속하기)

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

## 화면

| 첫 화면 | 이어지는 대화 |
|:---:|:---:|
| <img src="docs/images/home.png" width="420" alt="추천 질문 네 개가 있는 첫 화면"> | <img src="docs/images/conversation.png" width="420" alt="앞에서 이야기한 두 영화의 상영 시간을 비교한 답변"> |
| 추천 질문을 무작위로 보여 줍니다. | "둘 중에 뭐가 더 길어?"처럼 앞의 대화에 이어서 묻습니다. |

| 휴대폰 채팅 | 휴대폰 메뉴 |
|:---:|:---:|
| <img src="docs/images/mobile-chat.png" width="240" alt="휴대폰 크기의 채팅 화면"> | <img src="docs/images/mobile-menu.png" width="240" alt="새 대화와 최근 대화가 있는 휴대폰 메뉴"> |
| 화면 크기에 맞춰 카드를 보여 줍니다. | ☰ 버튼으로 새 대화와 최근 대화를 엽니다. |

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
| 소재 추천 | `공룡 영화 추천해줘` |
| 비슷한 영화 | `인터스텔라 같은 영화 추천해줘` |
| 내용으로 찾기 | `꿈속에 들어가서 생각을 훔치는 영화`, `공룡이 나오는 영화` |
| 감독·배우 작품 | `봉준호 감독 영화 추천해줘`, `톰 하디 나오는 영화` |

### 디스코드

서버 채널에서는 봇을 멘션하고 `!영화` 뒤에 질문을 씁니다. 봇과의 개인 메시지(DM)에서는 멘션 없이 써도 됩니다.

```text
@봇이름 !영화 인셉션 감독 누구야?
```

채널과 사용자별로 대화를 30분 동안 기억합니다.

### 웹

봇을 실행하고 <http://localhost:8080>에 접속합니다. 답변과 함께 포스터와 평점이 있는 영화 카드를 보여 주고, 최근 대화 10개를 브라우저에 저장합니다.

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

## 핵심 구현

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

### 2. 단계적인 영화 검색

```text
DB에서 제목 검색 (띄어쓰기, 대소문자 무시)
   ├─ 있음 → 저장된 정보 사용
   └─ 없음 → TMDB 검색 → 한 편 선택 → 상세 조회 → 임베딩 → DB 저장
```

제목 없이 내용을 설명한 질문은 pgvector의 코사인 유사도로 검색합니다. 유사도가 `0.38` 이상인 영화만 사용하고, 없으면 질문의 장르나 소재로 추천합니다.

### 3. 사실과 문장을 나눈 답변 생성

| 질문 | 답변 방법 |
|---|---|
| 상영 시간, 감독, 개봉일, 평점, 비교 | 저장된 값으로 코드가 답변 |
| 감독·배우의 작품 | TMDB 작품 목록으로 코드가 답변 |
| 추천 | TMDB 정보를 그대로 표시 |
| 줄거리, 소개 등 | 영화 정보를 전달해 LLM이 답변 |
| 수상, 흥행 등 저장하지 않는 정보 | 모른다고 답변 |

LLM이 근거 없는 작품 이름을 말하면 `AnswerGuard`가 그 문장을 지웁니다.

### 4. 벡터 저장소

영화 정보와 768차원 임베딩을 한 테이블에 저장합니다. 임베딩은 제목, 장르, 줄거리만으로 만들어 내용이 비슷한 영화를 찾는 데 집중했습니다.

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

### 로그인 없는 서비스를 외부에 여는 문제

지인도 쓸 수 있게 하고 싶었지만 웹 화면에 로그인 기능이 없어, 인터넷에 그대로 공개하면 누구나 AI와 DB를 사용할 수 있었습니다.

- Tailscale로 초대한 사람의 기기에서만 접속할 수 있게 했습니다.
- 초대한 사람에게는 웹 화면 포트만 열고, DB 같은 다른 포트는 막았습니다.
- 서버는 이 PC에서 오는 연결만 받고, 개발용 테스트 API는 기본으로 껐습니다.

---

## 프로젝트 구조

```text
movie-bot/
├── CHANGELOG.md
├── README.md
├── docs/images/               README 화면 캡처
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

## 실행 방법

**준비물**: Java 21, Maven, [Ollama](https://ollama.com), PostgreSQL + [pgvector](https://github.com/pgvector/pgvector), [TMDB](https://www.themoviedb.org/settings/api) API 토큰, [Discord](https://discord.com/developers/applications) 봇 토큰

```powershell
# AI 모델 받기
ollama pull gemma3:4b
ollama pull embeddinggemma

# 실행
cd movie-bot
mvn spring-boot:run

# 테스트
mvn test
```

---

## 외부에서 접속하기

초대받은 사람만 접속할 수 있습니다. 초대 링크와 접속 주소는 개발자에게 받아 주세요.

1. 휴대폰이나 PC에 [Tailscale](https://tailscale.com/download)을 설치하고 본인 계정으로 로그인합니다.
2. 받은 **초대 링크**를 열고, 같은 계정으로 로그인해 수락합니다.
3. Tailscale을 **연결(Connected)** 상태로 켭니다.
4. 브라우저에서 받은 **접속 주소**를 엽니다.

주소를 찾을 수 없다는 오류(`DNS_PROBE_FINISHED_NXDOMAIN`)가 나오면 Tailscale이 연결됐는지, 초대를 수락했는지 확인하고 휴대폰의 **프라이빗 DNS**를 꺼 주세요.

---

변경 내역은 [CHANGELOG.md](CHANGELOG.md)에 있습니다.

영화 정보와 이미지는 [TMDB](https://www.themoviedb.org)에서 제공합니다. 이 프로젝트는 TMDB API를 사용하지만 TMDB의 보증이나 인증을 받지 않았습니다.
