package com.moviebot.movie_bot.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.moviebot.movie_bot.dto.ChatTurn;
import com.moviebot.movie_bot.dto.MovieAnswer;
import com.moviebot.movie_bot.dto.MovieDto;
import com.moviebot.movie_bot.rag.MovieDocument;
import com.moviebot.movie_bot.rag.SearchResult;

// 질문 처리 순서
// 1. 추천 요청          → TMDB 장르 검색으로 추천
// 2. 제목이 있는 질문   → VectorStore 제목 검색 → TMDB 검색 후 저장
// 3. 내용을 묘사한 질문 → VectorStore 벡터 검색
// 4. 찾은 영화 정보를 Context로 LLM이 답변 생성
@Service
public class RagService {
    private final EmbeddingService embeddingService;
    private final VectorStoreService vectorStoreService;
    private final OllamaService ollamaService;
    private final MovieService movieService;
    private final RecommendationService recommendationService;

    private static final double SIMILARITY_THRESHOLD = 0.38; // 유사도 임계값 (embeddinggemma 기준, 모델을 바꾸면 다시 측정 필요)

    private static final MovieAnswer NOT_FOUND = MovieAnswer.of(
            "관련된 영화 정보를 찾을 수 없습니다. 영화 제목이나 장르를 알려주시면 다시 찾아볼게요.",
            List.of()
    );

    public RagService(EmbeddingService embeddingService, VectorStoreService vectorStoreService, OllamaService ollamaService, MovieService movieService, RecommendationService recommendationService) {
        this.embeddingService = embeddingService;
        this.vectorStoreService = vectorStoreService;
        this.ollamaService = ollamaService;
        this.movieService = movieService;
        this.recommendationService = recommendationService;
    }

    // VectorStore에서 질문과 관련된 영화 검색
    // 1. 제목 정확히 일치하는 영화 검색
    // 2. 없으면 Embedding 검색
    public List<SearchResult> searchMovies(String question, int topk) {
        List<SearchResult> results = searchByTitle(resolveTitle(question), topk);

        return results.isEmpty() ? searchByEmbedding(question, topk) : results;
    }

    // 질문에서 검색에 사용할 영화 제목 결정
    // 제목을 찾지 못하면 질문을 그대로 사용
    private String resolveTitle(String question) {

        // 질문 자체가 저장된 영화 제목이면 추출할 필요 없음
        // 내용을 묘사한 질문에는 제목이 없으므로 추출하지 않음
        if (!vectorStoreService.findByTitle(question).isEmpty()
                || QuestionAnalyzer.isDescription(question)) {
            return question;
        }

        String title = ollamaService.extractMovieTitle(question);

        // LLM이 질문에 없는 제목을 지어낸 경우 사용하지 않음
        if (title == null
                || title.isBlank()
                || !normalize(question).contains(normalize(title))) {

            System.out.println("[RAG] 질문에서 영화 제목을 찾지 못함: " + title);
            return question;
        }

        System.out.println("[RAG] 추출된 영화 제목: " + title);
        return title;
    }

    // 띄어쓰기와 문장부호를 무시하고 비교 (예: "스파이더맨 노 웨이 홈" = "스파이더맨: 노 웨이 홈")
    private String normalize(String text) {
        return text.toLowerCase().replaceAll("[\\s\\p{Punct}]+", "");
    }

    // 제목이 정확히 일치하는 영화 검색
    private List<SearchResult> searchByTitle(String title, int topk) {
        List<MovieDocument> titleMatches = vectorStoreService.findByTitle(title);

        System.out.println("[RAG] 제목 검색 결과 수: " + titleMatches.size());

        // 제목이 정확히 일치하는 경우 유사도를 1.0으로 설정
        return titleMatches.stream()
                .limit(topk)
                .map(document -> new SearchResult(document, 1.0))
                .toList();
    }

    // 질문과 내용이 비슷한 영화 검색
    private List<SearchResult> searchByEmbedding(String question, int topk) {
        float[] queryEmbedding = embeddingService.createQueryEmbedding(question);    // 사용자 질문을 embedding 벡터로 변환

        System.out.println(
                "[RAG] VectorStore 검색 기준 similarity = "
                        + SIMILARITY_THRESHOLD
        );

        return vectorStoreService.search(queryEmbedding, topk, SIMILARITY_THRESHOLD); // 벡터 스토어에서 가장 관련있는 영화 검색 후 반환
    }

    // VectorStore 검색 결과를 Ollama Context로 변환
    private String createContextFromResults(List<SearchResult> results) {
        if (results == null || results.isEmpty()) {
            return "";
        }

        StringBuilder context = new StringBuilder();

        for (SearchResult result : results) {
            if (result == null) {
                continue;
            }

            MovieDocument document = result.getDocument();

            if (document == null) {
                System.out.println("[RAG] 경고: MovieDocument가 null입니다.");
                continue;
            }
            
            context.append("""
                    영화 제목: %s
                    유사도: %.3f
                    영화 정보:
                    %s
                    
                    """.formatted(
                    document.getTitle(),
                    result.getSimilarity(),
                    document.getContent()
            ));
        }

        if (context.isEmpty()) {
            return "관련된 영화 정보를 찾을 수 없습니다.";
        }

        return context.toString();
    }

    // 최종 영화 답변 생성 (글만 필요할 때)
    public String generateAnswer(String question) {
        return answer(question).text();
    }

    // 최종 영화 답변과 답변에 나온 영화 생성
    //
    // 1. 추천 요청이면 영화 추천
    // 2. VectorStore 제목 검색
    // 3. 내용을 묘사한 질문이면 VectorStore 벡터 검색, 아니면 TMDB 검색
    // 4. 그래도 없으면 VectorStore 벡터 검색, 장르 추천 순서로 시도
    public MovieAnswer answer(String question) {
        return answer(question, List.of());
    }

    public MovieAnswer answer(String question, List<ChatTurn> history) {
        System.out.println(
                "\n========================================"
        );

        System.out.println(
                "[RAG] 사용자 질문: "
                        + question
        );

        System.out.println(
                "========================================"
        );

        // 질문이 저장된 영화 제목과 같으면 추천 요청으로 보지 않음 (제목에 "추천" 등이 들어간 영화)
        List<SearchResult> results = searchByTitle(question, 3);

        // 영화 추천============================================================================================================
        if (results.isEmpty() && QuestionAnalyzer.isRecommendation(question)) {
            MovieAnswer recommendation = recommendationService.recommend(question);

            return recommendation.isEmpty() ? NOT_FOUND : recommendation;
        }

        if (!results.isEmpty()) {
            return answerFromResults(question, results, history);
        }

        // 내용을 묘사한 질문: VectorStore 벡터 검색================================================================================
        if (QuestionAnalyzer.isDescription(question)) {
            return answerFromDescription(question, history);
        }

        // 제목이 있는 질문: VectorStore 제목 검색 → TMDB 검색=======================================================================
        String title = resolveTitle(question); // 질문에서 영화 제목 추출

        results = searchByTitle(title, 3);

        if (!results.isEmpty()) {
            return answerFromResults(question, results, history);
        }

        MovieDto movie = findMovieFromTmdb(title);

        if (movie == null) {
            return answerFromDescription(question, history);
        }

        // 선택된 영화 정보를 VectorStore에 저장
        movieService.saveMovieToVectorStore(movie);

        return MovieAnswer.of(
                generateAnswer(question, movieService.createMovieContent(movie), history),
                List.of(movie)
        );
    }

    // VectorStore 검색 결과로 답변 생성
    private MovieAnswer answerFromResults(String question, List<SearchResult> searchResults, List<ChatTurn> history) {
        // 상영 시간이 없는 예전 문서는 최신 정보로 갱신
        List<SearchResult> results = searchResults.stream()
                .map(result -> new SearchResult(movieService.refreshIfOutdated(result.getDocument()), result.getSimilarity()))
                .toList();

        String answer = generateAnswer(question, createContextFromResults(results), history);

        // 여러 영화가 검색되면 답변에 실제로 나온 영화만 선택, 없으면 가장 비슷한 영화 사용
        List<SearchResult> mentioned = results.stream()
                .filter(result -> normalize(answer).contains(normalize(result.getDocument().getTitle())))
                .toList();

        return MovieAnswer.of(answer, (mentioned.isEmpty() ? results.subList(0, 1) : mentioned).stream()
                .map(result -> movieService.toMovie(result.getDocument()))
                .toList());
    }

    // 대화에서 알아낸 영화(한 편 이상)에 대한 질문에 답변
    public MovieAnswer answerAbout(String question, List<ChatTurn.MovieRef> refs, List<ChatTurn> history) {
        StringBuilder context = new StringBuilder();
        List<MovieDto> movies = new ArrayList<>();

        for (ChatTurn.MovieRef ref : refs) {
            Optional<MovieDocument> saved = vectorStoreService.findByTitle(ref.title()).stream()
                    .filter(document -> isSameYear(movieService.toMovie(document), ref))
                    .findFirst();

            if (saved.isPresent()) {
                MovieDocument document = movieService.refreshIfOutdated(saved.get());

                context.append(document.getContent());
                movies.add(movieService.toMovie(document));
                continue;
            }

            MovieDto movie = findMovieFromTmdb(ref);

            if (movie != null) {
                movieService.saveMovieToVectorStore(movie);

                context.append(movieService.createMovieContent(movie));
                movies.add(movie);
            }
        }

        if (movies.isEmpty()) {
            return NOT_FOUND;
        }

        return MovieAnswer.of(
                generateAnswer(question, context.toString(), history),
                movies
        );
    }

    // 추천 요청에 답변 (excludedTitles를 빼면 남는 영화가 없을 때는 빼지 않고 추천)
    public MovieAnswer recommend(String question, Set<String> excludedTitles) {
        MovieAnswer recommendation = recommendationService.recommend(question, excludedTitles);

        if (recommendation.isEmpty()) {
            recommendation = recommendationService.recommend(question);
        }

        return recommendation.isEmpty() ? NOT_FOUND : recommendation;
    }

    // 답이 정해진 질문은 저장된 값으로, 나머지는 LLM으로 답변
    private String generateAnswer(String question, String context, List<ChatTurn> history) {
        return MovieFactAnswer.answer(question, context, history)
                .orElseGet(() -> ollamaService.generateMovieAnswer(question, context, history));
    }

    // 개봉 연도가 같은지 비교해 제목이 같은 다른 영화와 구분 (연도를 모르면 같은 영화로 판단)
    private boolean isSameYear(MovieDto movie, ChatTurn.MovieRef ref) {
        String date = movie.getReleaseDate();

        if (ref.releaseDate() == null || !ref.releaseDate().matches("\\d{4}.*") || date == null || !date.matches("\\d{4}.*")) {
            return true;
        }

        return date.substring(0, 4).equals(ref.releaseDate().substring(0, 4));
    }

    // 내용이 비슷한 영화로 답변 생성, 없으면 질문의 장르나 소재로 추천
    private MovieAnswer answerFromDescription(String question, List<ChatTurn> history) {
        List<SearchResult> results = searchByEmbedding(question, 3);

        if (!results.isEmpty()) {
            return answerFromResults(question, results, history);
        }

        MovieAnswer recommendation = recommendationService.recommendByContent(question);

        return recommendation.isEmpty() ? NOT_FOUND : recommendation;
    }

    // TMDB에서 제목으로 영화를 찾아 상세 정보까지 조회 (없으면 null)
    private MovieDto findMovieFromTmdb(String title) {
        return findMovieFromTmdb(new ChatTurn.MovieRef(title, null));
    }

    private MovieDto findMovieFromTmdb(ChatTurn.MovieRef ref) {
        String title = ref.title();

        System.out.println("[RAG] TMDB에서 영화 검색: " + title);

        List<MovieDto> movies = movieService.searchMovies(title);
        List<MovieDto> sameYearMovies = movies.stream().filter(movie -> isSameYear(movie, ref)).toList();
        MovieDto selectedMovie = movieService.selectBestMovie(title, sameYearMovies.isEmpty() ? movies : sameYearMovies);

        if (selectedMovie == null) {
            System.out.println("[RAG] TMDB 검색 결과 없음");
            return null;
        }

        System.out.println("[RAG] 선택된 영화: " + selectedMovie.getTitle());

        // 선택된 영화만 장르, 감독, 배우 정보 조회
        return movieService.loadMovieDetails(selectedMovie);
    }
}
