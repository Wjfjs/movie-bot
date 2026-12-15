package com.moviebot.movie_bot.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.moviebot.movie_bot.dto.MovieAnswer;
import com.moviebot.movie_bot.dto.MovieDto;

// 영화 추천
// 1. "OO 같은 영화"     → TMDB가 추천하는 비슷한 영화
// 2. 장르가 있는 질문   → 장르별 인기 영화 중 질문과 내용이 비슷한 영화
// 3. 소재가 있는 질문   → LLM이 영어 키워드로 바꿔 TMDB 키워드 검색
// 4. 아무 조건이 없으면 → 인기 영화
// 영화 정보를 지어내지 않도록 LLM을 거치지 않고 TMDB 정보를 그대로 보여줌
@Service
public class RecommendationService {

    private static final int RECOMMEND_COUNT = 3;
    private static final int CANDIDATE_COUNT = 6;   // 매번 같은 답이 나오지 않도록 이 중에서 무작위 선택
    private static final int OVERVIEW_LENGTH = 150;
    private static final String DEFAULT_HEADER = "이런 영화는 어떠세요? 🎬";

    private final TmdbService tmdbService;
    private final EmbeddingService embeddingService;
    private final SimilarityService similarityService;
    private final MovieService movieService;
    private final OllamaService ollamaService;

    public RecommendationService(
            TmdbService tmdbService,
            EmbeddingService embeddingService,
            SimilarityService similarityService,
            MovieService movieService,
            OllamaService ollamaService) {

        this.tmdbService = tmdbService;
        this.embeddingService = embeddingService;
        this.similarityService = similarityService;
        this.movieService = movieService;
        this.ollamaService = ollamaService;
    }

    // 추천 답변 생성 (추천할 영화가 없으면 EMPTY)
    public MovieAnswer recommend(String question) {
        return recommend(question, Set.of());
    }

    // excludedTitles: 이미 이야기한 영화라서 추천에서 제외할 제목
    public MovieAnswer recommend(String question, Set<String> excludedTitles) {
        String similarTitle = QuestionAnalyzer.findSimilarTitle(question);

        if (!similarTitle.isEmpty()) {
            MovieAnswer answer = recommendSimilar(similarTitle, excludedTitles);

            if (!answer.isEmpty()) {
                return answer;
            }
        }

        MovieAnswer answer = recommendByContent(question, excludedTitles);

        if (!answer.isEmpty()) {
            return answer;
        }

        return createAnswer(
                DEFAULT_HEADER,
                selectCandidates(
                        tmdbService.discoverMovies(List.of(), QuestionAnalyzer.isKoreanMovie(question)),
                        excludedTitles
                )
        );
    }

    // 질문의 장르나 소재에 맞는 영화 추천 (장르나 소재를 찾지 못하면 EMPTY)
    public MovieAnswer recommendByContent(String question) {
        return recommendByContent(question, Set.of());
    }

    private MovieAnswer recommendByContent(String question, Set<String> excludedTitles) {
        boolean koreanOnly = QuestionAnalyzer.isKoreanMovie(question);
        List<Integer> genres = QuestionAnalyzer.findGenres(question);

        List<MovieDto> movies = genres.isEmpty()
                ? findByKeyword(question, koreanOnly)
                : tmdbService.discoverMovies(genres, koreanOnly);

        movies = selectCandidates(movies, excludedTitles);

        System.out.println("[추천] 장르: " + genres + " / 후보: " + movies.size() + "개");

        if (movies.isEmpty()) {
            return MovieAnswer.EMPTY;
        }

        // 질문과 내용이 비슷한 순서로 후보를 좁힘
        sortBySimilarity(question, movies);

        return createAnswer(
                DEFAULT_HEADER,
                movies.subList(0, Math.min(CANDIDATE_COUNT, movies.size()))
        );
    }

    // 중요한 키워드부터 검색해 영화가 나오는 첫 키워드 사용
    private List<MovieDto> findByKeyword(String question, boolean koreanOnly) {
        for (String keyword : ollamaService.extractKeywords(question)) {
            List<MovieDto> movies = tmdbService.discoverMoviesByKeyword(keyword, koreanOnly);

            System.out.println("[추천] 키워드: " + keyword + " / 결과: " + movies.size() + "개");

            if (!movies.isEmpty()) {
                return movies;
            }
        }

        return List.of();
    }

    private MovieAnswer recommendSimilar(String title, Set<String> excludedTitles) {
        MovieDto movie = movieService.selectBestMovie(title, movieService.searchMovies(title));

        if (movie == null) {
            return MovieAnswer.EMPTY;
        }

        // TMDB가 관련도 순으로 주는 결과 중 앞쪽만 사용
        List<MovieDto> movies = selectCandidates(tmdbService.findSimilarMovies(movie.getId()), excludedTitles);

        return createAnswer(
                "'%s' 좋아하신다면 이런 영화는 어떠세요? 🎬".formatted(movie.getTitle()),
                movies.subList(0, Math.min(CANDIDATE_COUNT, movies.size()))
        );
    }

    // 줄거리가 있고 아직 이야기하지 않은 영화만 선택
    private List<MovieDto> selectCandidates(List<MovieDto> movies, Set<String> excludedTitles) {
        return new ArrayList<>(movies.stream()
                .filter(movie -> movie.getOverview() != null && !movie.getOverview().isBlank())
                .filter(movie -> !excludedTitles.contains(movie.getTitle()))
                .toList());
    }

    private void sortBySimilarity(String question, List<MovieDto> movies) {
        float[] queryEmbedding = embeddingService.createQueryEmbedding(question);
        Map<Long, Double> similarities = new HashMap<>();

        for (MovieDto movie : movies) {
            float[] embedding = embeddingService.createMovieEmbedding(
                    movie.getTitle(),
                    movie.getGenres(),
                    movie.getOverview()
            );

            similarities.put(movie.getId(), similarityService.cosineSimilarity(queryEmbedding, embedding));
        }

        movies.sort(Comparator.comparing((MovieDto movie) -> similarities.get(movie.getId())).reversed());
    }

    // 후보 중 무작위로 골라 답변 생성
    private MovieAnswer createAnswer(String header, List<MovieDto> candidates) {
        if (candidates.isEmpty()) {
            return MovieAnswer.EMPTY;
        }

        List<MovieDto> movies = new ArrayList<>(candidates);
        Collections.shuffle(movies);

        movies = movies.subList(0, Math.min(RECOMMEND_COUNT, movies.size()));

        StringBuilder answer = new StringBuilder(header).append("\n");

        for (MovieDto movie : movies) {
            String releaseDate = movie.getReleaseDate();
            String year = releaseDate != null && releaseDate.length() >= 4
                    ? " (" + releaseDate.substring(0, 4) + ")"
                    : "";

            answer.append("\n**%s**%s ⭐ %.1f\n%s\n".formatted(
                    movie.getTitle(),
                    year,
                    movie.getRating(),
                    shorten(movie.getOverview())
            ));
        }

        return new MovieAnswer(answer.toString().strip(), header, movies);
    }

    private String shorten(String overview) {
        String text = overview.strip().replaceAll("\\s+", " ");

        return text.length() <= OVERVIEW_LENGTH
                ? text
                : text.substring(0, OVERVIEW_LENGTH).strip() + "…";
    }
}
