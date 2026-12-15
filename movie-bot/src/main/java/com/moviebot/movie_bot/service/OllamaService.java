package com.moviebot.movie_bot.service;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moviebot.movie_bot.dto.ChatTurn;
import com.moviebot.movie_bot.dto.QuestionIntent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;

// Ollama 모델(application.properties의 ollama.model)로 최종 답변 생성
@Service
public class OllamaService {    
    private static final Map<String, Object> STRING_LIST =
            Map.of("type", "array", "items", Map.of("type", "string"));

    private final WebClient webClient;
    private final ObjectMapper objectMapper;

    @Value("${ollama.api.url}")
    private String ollamaApiUrl;

    @Value("${ollama.model}")
    private String ollamaModel;
    
    public OllamaService() {
        this.webClient = WebClient.builder().build();
        this.objectMapper = new ObjectMapper();
    }

    public String generate(String question) {
        String prompt = """
                당신은 한국어로 영화 정보를 설명하는 AI입니다.

                [답변 규칙]
                1. 반드시 자연스러운 한국어로 답변하세요.
                2. 영어, 일본어, 중국어, 러시아어, 태국어 등 다른 언어를 사용하지 마세요.
                3. 의미 없는 외국어 문자나 이상한 단어를 생성하지 마세요.
                4. 질문에 대한 답변만 간결하게 작성하세요.
                5. 모르는 정보는 추측하지 마세요.

                [사용자 질문]
                %s
                """.formatted(question);
        
        Map<String, Object> request = Map.of(
            "model", ollamaModel,
            "prompt", prompt,
            "stream", false,
            "options", Map.of(
                    // 낮을 수록 무작위성을 줄임
                    "temperature", 0.2
            )
        );
        
        try {
            String response = WebClient.create().post()
                .uri(ollamaApiUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request)
                .retrieve()
                .bodyToMono(String.class)
                .block();
                
            JsonNode jsonResponse = objectMapper.readTree(response);

            return jsonResponse.path("response").asText().trim();
        } catch (Exception e) {
            e.printStackTrace();
            
            return "죄송합니다. 영화 정보를 가져오는 중 오류가 발생했습니다.";
        }
    }

    // 사용자 질문에서 영화 제목만 추출 (제목이 없거나 추출에 실패하면 빈 문자열)
    // 예: "인셉션 감독 누구야?" → "인셉션"
    public String extractMovieTitle(String question) {
        String prompt = """
                사용자 질문에서 영화 제목만 찾아 JSON으로 답하세요.

                [규칙]
                1. 제목은 질문에 적힌 글자 그대로 쓰세요. 번역하거나 고치지 마세요.
                2. "감독", "배우", "줄거리", "평점", "알려줘" 같은 말은 제목이 아닙니다.
                3. 질문에 특정 영화 제목이 없으면 빈 문자열로 답하세요.

                [예시]
                질문: 기생충 감독 누구야?
                답: {"title": "기생충"}
                질문: 어벤져스 엔드게임 줄거리 알려줘
                답: {"title": "어벤져스 엔드게임"}
                질문: 타이타닉
                답: {"title": "타이타닉"}
                질문: 재미있는 공포 영화 추천해줘
                답: {"title": ""}

                질문: %s
                답:
                """.formatted(question);

        try {
            return generateJson(prompt, Map.of("title", Map.of("type", "string"))).path("title").asText().trim();
        }
        catch (Exception e) {
            System.out.println("[Ollama] 영화 제목 추출 실패: " + e.getMessage());

            return "";
        }
    }

    // 질문에서 영화 소재를 뽑아 영어 키워드로 변환 (TMDB 키워드는 영어만 지원)
    // 예: "공룡이 나오는 영화" → ["dinosaur"]
    public List<String> extractKeywords(String question) {
        String prompt = """
                사용자 질문에서 찾는 영화의 핵심 소재를 영어 키워드로 바꿔 JSON으로 답하세요.

                [규칙]
                1. 가장 중요한 소재부터 최대 3개, 각각 1~2단어의 일반적인 소문자 명사로 쓰세요.
                2. "재밌는", "좋은", "추천" 같은 말은 소재가 아닙니다.
                3. 구체적인 소재가 없으면 빈 목록으로 답하세요.

                [예시]
                질문: 뱀파이어가 나오는 영화
                답: {"keywords": ["vampire"]}
                질문: 재밌는 영화 추천해줘
                답: {"keywords": []}
                질문: 바다에서 해적과 싸우는 이야기
                답: {"keywords": ["pirate", "sea"]}

                질문: %s
                답:
                """.formatted(question);

        try {
            List<String> keywords = new ArrayList<>();

            for (JsonNode keyword : generateJson(prompt, Map.of("keywords", STRING_LIST)).path("keywords")) {

                if (!keyword.asText().isBlank() && keywords.size() < 3) {
                    keywords.add(keyword.asText().trim().toLowerCase());
                }
            }

            return keywords;
        }
        catch (Exception e) {
            System.out.println("[Ollama] 키워드 추출 실패: " + e.getMessage());

            return List.of();
        }
    }

    // 지정한 형식의 JSON으로 답변 생성
    private JsonNode generateJson(String prompt, Map<String, Object> properties) throws JsonProcessingException {
        Map<String, Object> request = Map.of(
                "model", ollamaModel,
                "prompt", prompt,
                "stream", false,
                "format", Map.of(
                        "type", "object",
                        "properties", properties,
                        "required", List.copyOf(properties.keySet())
                ),
                "options", Map.of(
                        "temperature", 0,
                        "num_predict", 100
                )
        );

        String response = webClient.post()
                .uri(ollamaApiUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request)
                .retrieve()
                .bodyToMono(String.class)
                .block();

        String json = objectMapper.readTree(response).path("response").asText();

        return objectMapper.readTree(json);
    }

    // 대화 맥락에서 질문의 의도와 질문이 가리키는 영화 파악
    // 예: 인셉션을 이야기하던 중 "감독은 누구야?" → MOVIE, ["인셉션"]
    public QuestionIntent analyzeQuestion(String question, List<ChatTurn> history) {
        String prompt = """
                대화를 읽고 [질문]이 어떤 영화에 대한 것인지 판단해 JSON으로 답하세요.

                [규칙]
                1. type은 다음 중 하나입니다.
                   - "movie": 특정 영화에 대한 질문 (감독, 배우, 줄거리, 상영 시간, 평점, 재미, 감상 등)
                   - "recommend": 영화를 추천해 달라거나 찾아 달라는 요청
                   - "chat": 인사, 감사, 영화와 관계없는 말
                2. movies에는 질문이 가리키는 영화 제목을 쓰세요.
                   - 질문에 제목이 있으면 질문에 적힌 제목을 그대로 쓰세요.
                   - 질문에 제목이 없으면 대화에서 가장 최근에 이야기한 영화를 쓰세요.
                   - "두 번째 영화"처럼 순서로 말하면 최근에 추천한 목록에서 찾으세요.
                   - 여러 영화를 비교하면 모두 쓰세요.
                3. 대화와 질문에 없는 영화 제목은 절대 쓰지 마세요. 알 수 없으면 빈 목록으로 두세요.

                [예시]
                대화: (없음)
                질문: 타이타닉 감독 누구야?
                답: {"type": "movie", "movies": ["타이타닉"]}
                대화:
                사용자: 타이타닉 감독 누구야?
                봇: 제임스 카메론 감독이에요. (영화: 타이타닉)
                질문: 얼마나 길어?
                답: {"type": "movie", "movies": ["타이타닉"]}
                대화:
                사용자: 공포 영화 추천해줘
                봇: 이런 영화는 어떠세요? (영화: 1. 컨저링, 2. 그것, 3. 곡성)
                질문: 세 번째 영화 배우 알려줘
                답: {"type": "movie", "movies": ["곡성"]}
                대화:
                사용자: 타이타닉 줄거리 알려줘
                봇: 배에서 만난 두 남녀의 사랑 이야기예요. (영화: 타이타닉)
                질문: 고마워!
                답: {"type": "chat", "movies": []}
                대화:
                사용자: 타이타닉 줄거리 알려줘
                봇: 배에서 만난 두 남녀의 사랑 이야기예요. (영화: 타이타닉)
                질문: 비슷한 영화 있어?
                답: {"type": "recommend", "movies": ["타이타닉"]}

                [실제 대화]
                대화:%s
                질문: %s
                답:
                """.formatted(history.isEmpty() ? " (없음)" : "\n" + formatHistory(history), question);

        try {
            JsonNode result = generateJson(prompt, Map.of(
                    "type", Map.of("type", "string", "enum", List.of("movie", "recommend", "chat")),
                    "movies", STRING_LIST
            ));

            List<String> movies = new ArrayList<>();

            for (JsonNode movie : result.path("movies")) {
                if (!movie.asText().isBlank()) {
                    movies.add(movie.asText().trim());
                }
            }

            return new QuestionIntent(
                    QuestionIntent.Type.valueOf(result.path("type").asText().toUpperCase()),
                    movies
            );
        }
        catch (Exception e) {
            System.out.println("[Ollama] 질문 의도 파악 실패: " + e.getMessage());

            return new QuestionIntent(QuestionIntent.Type.MOVIE, List.of());
        }
    }

    // 이전 대화를 프롬프트에 넣을 글로 변환
    private String formatHistory(List<ChatTurn> history) {
        StringBuilder text = new StringBuilder();

        for (ChatTurn turn : history) {
            text.append("사용자: ").append(turn.question()).append("\n");
            text.append("봇: ").append(turn.answer());

            List<ChatTurn.MovieRef> movies = turn.movies();

            if (movies.size() == 1) {
                text.append(" (영화: ").append(movies.get(0).title()).append(")");
            }
            else if (movies.size() > 1) {
                List<String> titles = new ArrayList<>();

                for (int i = 0; i < movies.size(); i++) {
                    titles.add((i + 1) + ". " + movies.get(i).title());
                }

                text.append(" (영화: ").append(String.join(", ", titles)).append(")");
            }

            text.append("\n");
        }

        return text.toString().stripTrailing();
    }

    // 답변할 때는 직전 대화만 참고 (길게 주면 이전 답변을 따라 쓰는 경우가 많음)
    private String formatLastTurn(List<ChatTurn> history) {
        if (history.isEmpty()) {
            return "(없음)";
        }

        ChatTurn last = history.get(history.size() - 1);

        return "사용자: " + last.question() + "\n봇: " + last.answer();
    }

    // 영화 정보로 질문에 답변
    // 프롬프트에 실제 영화 예시를 넣으면 예시의 감독이나 평점을 답으로 쓰는 경우가 있어 넣지 않음
    public String generateMovieAnswer(String question, String movieContext, List<ChatTurn> history) {
        String prompt = """
                당신은 영화 질문에 답하는 한국어 도우미입니다. 아래 [영화 정보]에 적힌 사실만으로 답하세요.

                [규칙]
                1. "~예요", "~해요"로 끝나는 친근한 존댓말로 1~2문장만 쓰세요. 반말은 쓰지 마세요.
                   예: "○○은 □시간 □분이에요. 꽤 긴 편이니 여유 있을 때 보시는 게 좋아요!"
                2. 첫 문장에서 질문에 바로 답하고, 묻지 않은 내용은 덧붙이지 마세요.
                3. [영화 정보]에 없는 사람, 사건, 감상은 절대 쓰지 마세요. 정보가 없으면 모른다고 답하세요.
                4. 숫자와 이름은 [영화 정보]에 적힌 그대로 쓰세요.
                5. 줄거리를 물으면 [영화 정보]의 줄거리를 2~4문장으로 이야기해 주세요.
                6. 배우를 물으면 목록의 배우를 모두 알려주고, 배역은 "배우 - 배역 역"으로 적힌 것만 쓰세요.
                7. 영화 제목만 말했다면 감독, 장르, 줄거리를 2~4문장으로 소개하세요.
                8. 여러 영화를 비교하면 [영화 정보]의 "비교 결과"를 그대로 따르세요.
                9. 아이와 봐도 되는지 물으면 장르와 줄거리를 근거로 답하고, 관람 등급은 확인해 보라고 하세요.
                10. 제목 없이 영화 내용을 묘사했다면 어떤 영화인지 제목을 먼저 알려주세요.

                [영화 정보]
                %s

                [이전 대화]
                %s

                [질문]
                %s

                [답변]
                """.formatted(
                        MovieContextFilter.filter(question, movieContext, history),
                        MovieContextFilter.hasTopic(question) ? "(없음)" : formatLastTurn(history),
                        question
                );

        return AnswerGuard.removeUnsupported(generateText(prompt, 0), movieContext, question);
    }

    // 인사, 감사 등 영화 정보가 필요 없는 말에 답변
    public String generateChatAnswer(String message, List<ChatTurn> history) {
        String prompt = """
                당신은 영화 정보를 알려주고 추천해 주는 한국어 영화 도우미입니다.
                사용자의 말에 친근한 대화체로 1~2문장만 답하세요.
                영화 제목이나 영화 정보를 새로 꺼내지 말고, 필요하면 궁금한 영화를 물어봐 달라고 하세요.
                할 수 있는 일: 영화의 감독, 배우, 줄거리, 상영 시간, 평점 안내와 영화 추천

                [이전 대화]
                %s

                [사용자]
                %s

                [답변]
                """.formatted(formatLastTurn(history), message);

        return AnswerGuard.removeUnsupported(generateText(prompt, 0.5), formatHistory(history), message);
    }

    private String generateText(String prompt, double temperature) {
        Map<String, Object> request = Map.of(
                "model", ollamaModel,
                "prompt", prompt,
                "stream", false,
                "options", Map.of(
                        "temperature", temperature
                )
        );

        try {
            String response = webClient.post()
                    .uri(ollamaApiUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(request)
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();

            return objectMapper.readTree(response).path("response").asText().trim();
        }
        catch (Exception e) {
            e.printStackTrace();

            return "AI 답변을 생성하는 중 오류가 발생했습니다.";
        }
    }
}
