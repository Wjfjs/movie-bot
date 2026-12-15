package com.moviebot.movie_bot.service;

import java.util.List;

import org.springframework.stereotype.Service;

import com.moviebot.movie_bot.dto.MovieDto;
import com.moviebot.movie_bot.rag.MovieDocument;


// TMDB에서 영화 정보를 가져오고, VectorStore에 저장하는 서비스
// VectorStore에 없는 영화를 TMDB에서 검색하여 추가
@Service
public class MovieService {

    // 빈 값을 그대로 넘기면 LLM이 내용을 지어내므로 정보가 없다고 명시
    private static final String UNKNOWN = "정보 없음";
    private static final String RUNTIME_LABEL = "상영 시간: ";
    static final String ID_LABEL = "TMDB ID: ";

    private final TmdbService tmdbService;
    private final EmbeddingService embeddingService;
    private final VectorStoreService vectorStoreService;

    public MovieService(
            TmdbService tmdbService,
            EmbeddingService embeddingService,
            VectorStoreService vectorStoreService) {

        this.tmdbService = tmdbService;
        this.embeddingService = embeddingService;
        this.vectorStoreService = vectorStoreService;
    }

    // ---------------------------------------------------------
    // TMDB 영화 정보를 Context 형태로 생성
    // ---------------------------------------------------------
    public String createMovieContext(String query) {

        List<MovieDto> movies = tmdbService.searchMovie(query);

        if (movies.isEmpty()) {
            return "검색된 영화 정보가 없습니다.";
        }

        StringBuilder context = new StringBuilder();

        for (MovieDto movie : movies) {

            context.append(createMovieContent(movie));
        }

        return context.toString();
    }

    // ---------------------------------------------------------
    // TMDB에서 영화 목록 검색 (기본 정보만)
    // ---------------------------------------------------------
    public List<MovieDto> searchMovies(String query) {
        return tmdbService.searchMovieBasic(query);
    }

    // ---------------------------------------------------------
    // 영화 한 편의 장르, 감독, 배우 정보 조회
    // ---------------------------------------------------------
    public MovieDto loadMovieDetails(MovieDto movie) {
        return tmdbService.loadDetails(movie);
    }

    // ---------------------------------------------------------
    // 웹 카드에 필요한 포스터, TMDB ID 조회
    // VectorStore에는 제목과 내용만 저장되어 있어 TMDB에서 다시 찾음 (없으면 null)
    // ---------------------------------------------------------
    public MovieDto loadCardInfo(MovieDto movie) {

        if (movie.getId() != null) {
            return movie;
        }

        List<MovieDto> sameTitle = tmdbService.searchMovieBasic(movie.getTitle()).stream()
                .filter(found -> normalizeTitle(found.getTitle()).equals(normalizeTitle(movie.getTitle())))
                .toList();

        // 제목이 같은 영화가 여러 편이면 개봉일이 같은 영화 선택
        return sameTitle.stream()
                .filter(found -> found.getReleaseDate().equals(movie.getReleaseDate()))
                .findFirst()
                .orElse(sameTitle.isEmpty() ? null : sameTitle.get(0));
    }

    // ---------------------------------------------------------
    // TMDB ID를 저장하기 전에 만들어진 문서이면 다시 조회해 갱신
    // (예전 문서에는 상영 시간이나 공동 감독이 빠져 있음)
    // ---------------------------------------------------------
    public MovieDocument refreshIfOutdated(MovieDocument document) {

        if (document.getContent().contains(ID_LABEL)) {
            return document;
        }

        MovieDto movie = loadCardInfo(toMovie(document));

        if (movie == null) {
            return document;
        }

        movie = loadMovieDetails(movie);

        // 조회에 실패하면 장르가 비어 있으므로 기존 정보를 유지
        if (movie.getGenres().isEmpty()) {
            return document;
        }

        MovieDocument updated = createDocument(document.getTitle(), movie);

        vectorStoreService.updateDocument(document, updated);

        return updated;
    }

    // 저장된 문서에서 제목과 개봉일만 사용 (TMDB ID는 저장되어 있지 않음)
    public MovieDto toMovie(MovieDocument document) {
        String releaseDate = document.getContent().lines()
                .filter(line -> line.startsWith("개봉일: "))
                .map(line -> line.substring("개봉일: ".length()).strip())
                .findFirst()
                .orElse("");

        return new MovieDto(null, document.getTitle(), "", releaseDate, null, List.of(), "", List.of());
    }

    private MovieDocument createDocument(String title, MovieDto movie) {
        return new MovieDocument(
                title,
                createMovieContent(movie),
                embeddingService.createMovieEmbedding(title, movie.getGenres(), movie.getOverview())
        );
    }

    // ---------------------------------------------------------
    // 영화 정보를 VectorStore에 저장
    // ---------------------------------------------------------
    public void saveMovieToVectorStore(MovieDto movie) {

        if (movie == null) {
            return;
        }

        // 영화 정보를 하나의 문자열로 구성하고 embedding 벡터로 변환
        MovieDocument document = createDocument(movie.getTitle(), movie);

        System.out.println(
                "[MovieService] VectorStore 저장 정보:\n"
                        + document.getContent()
        );

        // VectorStore에 저장
        vectorStoreService.addDocument(document);
    }

    // ---------------------------------------------------------
    // MovieDto → 영화 Context 문자열 변환
    // ---------------------------------------------------------
    public String createMovieContent(MovieDto movie) {

        StringBuilder content = new StringBuilder();

        // 영화 제목
        content.append("영화 제목: ")
                .append(movie.getTitle())
                .append("\n");

        // TMDB ID
        content.append(ID_LABEL)
                .append(movie.getId())
                .append("\n");

        // 개봉일
        content.append("개봉일: ")
                .append(valueOrUnknown(movie.getReleaseDate()))
                .append("\n");

        // 평점
        content.append("평점: ")
                .append(movie.getRating() == null || movie.getRating() == 0
                        ? UNKNOWN
                        : movie.getRating())
                .append("\n");

        // 상영 시간
        content.append(RUNTIME_LABEL)
                .append(formatRuntime(movie.getRuntime()))
                .append("\n");

        // 장르
        if (movie.getGenres() != null && !movie.getGenres().isEmpty()) {

            content.append("장르: ")
                    .append(String.join(", ", movie.getGenres()))
                    .append("\n");
        }

        // 감독
        if (movie.getDirector() != null
                && !movie.getDirector().isBlank()) {

            content.append("감독: ")
                    .append(movie.getDirector())
                    .append("\n");
        }

        // 주요 배우
        if (movie.getActors() != null
                && !movie.getActors().isEmpty()) {

            content.append("주요 배우: ")
                    .append(String.join(", ", movie.getActors()))
                    .append("\n");
        }

        // 줄거리
        content.append("줄거리:\n")
                .append(valueOrUnknown(movie.getOverview()))
                .append("\n\n");

        return content.toString();
    }

    // 예: 148 → "2시간 28분 (148분)"
    static String formatRuntime(Integer runtime) {
        if (runtime == null) {
            return UNKNOWN;
        }

        int hours = runtime / 60;
        int minutes = runtime % 60;

        if (hours == 0) {
            return minutes + "분";
        }

        return hours + "시간" + (minutes == 0 ? "" : " " + minutes + "분") + " (" + runtime + "분)";
    }

    private String valueOrUnknown(String value) {
        return value == null || value.isBlank() ? UNKNOWN : value;
    }

    // ---------------------------------------------------------
    // TMDB 검색 결과에서 가장 적절한 영화 선택
    // ---------------------------------------------------------
    public MovieDto selectBestMovie(String query, List<MovieDto> movies) {

        if (movies == null || movies.isEmpty()) {
            return null;
        }

        // 사용자의 질문을 비교하기 위해 정규화
        String normalizedQuery = normalizeTitle(query);

        MovieDto bestMovie = null;

        // 질문과 영화 제목이 정확하게 일치하는 영화 찾기
        for (MovieDto movie : movies) {

            if (movie == null || movie.getTitle() == null) {
                continue;
            }

            String normalizedTitle = normalizeTitle(movie.getTitle());

            // 질문과 영화 제목이 정확히 일치하는 경우
            if (normalizedTitle.equals(normalizedQuery)) {

                System.out.println(
                        "[MovieService] 제목 정확히 일치: "
                                + movie.getTitle()
                );

                // 줄거리 정보가 있는 영화라면 바로 선택
                if (movie.getOverview() != null
                        && !movie.getOverview().isEmpty()) {

                    return movie;
                }

                // 줄거리가 없어도 일치하는 영화는 후보로 저장
                if (bestMovie == null) {
                    bestMovie = movie;
                }
            }
        }

        // 정확히 일치하는 제목은 있지만 줄거리가 없는 경우
        if (bestMovie != null) {

            System.out.println(
                    "[MovieService] 제목 일치 영화 선택: "
                            + bestMovie.getTitle()
            );

            return bestMovie;
        }

        // 정확히 일치하는 영화가 없으면
        // TMDB가 반환한 첫 번째 영화 사용
        MovieDto firstMovie = movies.get(0);

        System.out.println(
                "[MovieService] 정확한 제목 일치 없음. "
                        + "TMDB 첫 번째 결과 선택: "
                        + firstMovie.getTitle()
        );

        return firstMovie;
    }

    // ---------------------------------------------------------
    // 영화 제목 비교용 정규화
    // ---------------------------------------------------------
    private String normalizeTitle(String title) {

        if (title == null) {
            return "";
        }

        return title
                .trim()
                .toLowerCase()
                .replaceAll("\\s+", "");
    }
}