package com.moviebot.movie_bot.service;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;  // HTTP의 데이터 형식(Content-Type / Accept)을 표현하는 클래스 (JSON인지, XML인지, HTML인지 알려주는 역할)
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

// embeddinggemma 사용 (다국어 모델, 768차원)
// 질문과 영화 정보를 벡터로 변환
// 모델을 바꾸면 DB에 저장된 벡터도 모두 다시 계산해야 함
@Service
public class EmbeddingService {
    private final WebClient webClient;
    private final ObjectMapper objectMapper;

    @Value("${ollama.embedding.url}")
    private String embeddingUrl;

    @Value("${ollama.embedding.model}")
    private String embeddingModel;

    public EmbeddingService() {
        this.webClient = WebClient.builder().build();
        this.objectMapper = new ObjectMapper();
    }

    // 검색 질문을 벡터로 변환 (embeddinggemma가 권장하는 질문 형식)
    public float[] createQueryEmbedding(String question) {
        return createEmbedding("task: search result | query: " + question);
    }

    // 영화를 벡터로 변환 (embeddinggemma가 권장하는 문서 형식)
    // 배우, 감독 이름은 내용 검색 정확도를 떨어뜨리므로 제목, 장르, 줄거리만 사용
    public float[] createMovieEmbedding(String title, List<String> genres, String overview) {
        return createEmbedding("title: %s | text: 장르: %s\n줄거리: %s".formatted(
                title,
                genres == null ? "" : String.join(", ", genres),
                overview == null ? "" : overview.trim()
        ));
    }

    // 예: [0.021f, -0.134f, 0.552f, ...] 벡터형식으로 반환
    public float[] createEmbedding(String text) {
        Map<String, Object> request = Map.of(
            "model", embeddingModel,
            "prompt", text
        );

        try {
            String response = webClient.post()
                .uri(embeddingUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request)
                .retrieve()
                .bodyToMono(String.class)
                .block();

            JsonNode jsonNode = objectMapper.readTree(response);
            JsonNode embeddingNode = jsonNode.path("embedding");
            float[] embedding = new float[embeddingNode.size()];

            for (int i = 0; i < embeddingNode.size(); i++) {
                embedding[i] = (float) embeddingNode.get(i).asDouble();
            }

            return embedding;
        }
        catch (Exception e) {
            throw new RuntimeException("Embedding 생성 중 오류가 발생했습니다.", e);
        }
    }
}
