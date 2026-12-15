package com.moviebot.movie_bot.service;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;

// Ollama 모델(application.properties의 ollama.model)로 최종 답변 생성
@Service
public class OllamaService {    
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
            return generateJson(prompt, "title", Map.of("type", "string")).asText().trim();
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

            for (JsonNode keyword : generateJson(prompt, "keywords",
                    Map.of("type", "array", "items", Map.of("type", "string")))) {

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

    // {"이름": 값} 형식의 JSON으로 답변을 받아 값만 반환
    private JsonNode generateJson(String prompt, String name, Map<String, Object> type) throws JsonProcessingException {
        Map<String, Object> request = Map.of(
                "model", ollamaModel,
                "prompt", prompt,
                "stream", false,
                "format", Map.of(
                        "type", "object",
                        "properties", Map.of(name, type),
                        "required", List.of(name)
                ),
                "options", Map.of(
                        "temperature", 0,
                        "num_predict", 60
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

        return objectMapper.readTree(json).path(name);
    }

    public String generateMovieAnswer(String question, String movieContext) {
        String prompt = """
            당신은 한국어 영화 정보 전문 AI입니다.

            반드시 아래 [영화 정보]에 포함된 내용만 사용하여 답변하세요.

            [답변 규칙]
            1. 기본 답변 언어는 자연스러운 한국어입니다.
            2. 장르명, 영화 제목, 배우 이름, 감독 이름, 캐릭터 이름 등 필요한 고유명사는
               한국어와 원어를 함께 표기할 수 있습니다.
            3. 외국어를 표기할 경우 반드시 "한국어(원어)" 형식을 사용하세요.
               예:
               - 슈퍼히어로(superhero)
               - 스파이더맨(Spider-Man)
               - 커스틴 던스트(Kirsten Dunst)
            4. 영화 정보에 원어가 제공되지 않은 경우 원어를 추측해서 추가하지 마세요.
            5. 영화 정보에 없는 배우 이름을 추가하지 마세요.
            6. 영화 정보에 없는 감독 이름을 추가하지 마세요.
            7. 영화 정보에 없는 등장인물을 추가하지 마세요.
            8. 영화 정보에 없는 영화 내용을 추가하지 마세요.
            9. 자신의 학습 데이터를 이용하여 영화 정보를 보충하지 마세요.
            10. 추측하거나 상상해서 답변하지 마세요.
            11. 여러 영화의 정보가 제공되더라도 서로 다른 영화의 정보를 섞지 마세요.
            12. 영화 정보에 없는 정보는 만들어내지 마세요.
            13. 줄거리 설명은 제공된 줄거리의 내용만 자연스럽게 정리하세요.
            14. 사용자가 영화 제목만 입력했다면 제목, 개봉일, 평점, 장르와 줄거리를 중심으로 설명하세요.
            15. 답변은 2~5개의 자연스러운 문장으로 작성하세요.
            16. 불필요한 외국어 문장이나 의미 없는 외국어 단어를 사용하지 마세요.
            17. 원어 표기가 필요한 경우에만 한국어(원어) 형식을 사용하세요.
            18. 배우의 배역은 [영화 정보]의 주요 배우 목록에 "배우 - 배역 역"으로 적힌 것만 사용하세요.
            19. 배역 이름은 [영화 정보]에 적힌 글자 그대로 쓰고, 줄거리에 나오는 이름으로 바꾸거나 연결하지 마세요.
            20. 배역이 적혀 있지 않은 배우는 이름만 쓰고, 어떤 역할을 맡았는지 언급하지 마세요.
            21. 줄거리를 설명할 때 등장인물 이름 옆에 배우 이름을 괄호로 붙이지 마세요.
            22. 사용자가 제목 없이 영화 내용을 묘사했다면, 어떤 영화인지 제목을 먼저 알려주세요.

            [영화 정보]
            %s

            [사용자 질문]
            %s

            [최종 답변]
            위의 [영화 정보]만 사용하여 질문에 답변하세요.
            """.formatted(movieContext, question);

        Map<String, Object> request = Map.of(
                "model", ollamaModel,
                "prompt", prompt,
                "stream", false,
                "options", Map.of(
                        "temperature", 0.2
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

            JsonNode jsonNode = objectMapper.readTree(response);

            return jsonNode
                    .path("response")
                    .asText()
                    .trim();

        } 
        catch (Exception e) {
            e.printStackTrace();

            return "AI 답변을 생성하는 중 오류가 발생했습니다.";
        }
    }
}
