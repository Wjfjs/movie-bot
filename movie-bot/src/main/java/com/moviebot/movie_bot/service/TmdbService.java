package com.moviebot.movie_bot.service;

import com.moviebot.movie_bot.dto.MovieDto;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class TmdbService {

    // 한글, 영문이 아닌 문자 (한국어 이름이 없으면 TMDB가 현지 문자로 제공하는 경우가 있음)
    private static final Pattern FOREIGN_SCRIPT = Pattern.compile(
            "[^\\p{IsHangul}\\p{IsLatin}\\p{IsCommon}\\p{IsInherited}]"
    );

    private final WebClient webClient;
    private final ObjectMapper objectMapper;

    @Value("${tmdb.api.token}")
    private String apiToken;

    @Value("${tmdb.api.url}")
    private String apiUrl;

    public TmdbService() {
        this.webClient = WebClient.builder().build();
        this.objectMapper = new ObjectMapper();
    }

    // ---------------------------------------------------------
    // 영화 검색 (모든 결과의 상세 정보 포함, 영화마다 4번씩 추가 호출)
    // ---------------------------------------------------------
    public List<MovieDto> searchMovie(String query) {
        return searchMovieBasic(query).stream()
                .map(this::loadDetails)
                .toList();
    }

    // ---------------------------------------------------------
    // 영화 검색 (장르, 감독, 배우를 제외한 기본 정보만)
    // ---------------------------------------------------------
    public List<MovieDto> searchMovieBasic(String query) {

        try {

            // 한국어 영화 검색
            String response = webClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .scheme("https")
                            .host("api.themoviedb.org")
                            .path("/3/search/movie")
                            .queryParam("query", query)
                            .queryParam("language", "ko-KR")
                            .queryParam("region", "KR")
                            .build())
                    .headers(headers -> headers.setBearerAuth(apiToken))
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();

            System.out.println("TMDB 검색 응답 : " + response);

            return parseMovies(response);

        } catch (Exception e) {

            e.printStackTrace();

            return List.of();
        }
    }

    // ---------------------------------------------------------
    // 장르별 인기 영화 검색 (추천용, 기본 정보만)
    // ---------------------------------------------------------
    public List<MovieDto> discoverMovies(List<Integer> genreIds, boolean koreanOnly) {

        String genres = genreIds.stream()
                .map(String::valueOf)
                .collect(Collectors.joining(","));

        return discover("with_genres", genres, koreanOnly);
    }

    // ---------------------------------------------------------
    // 소재별 인기 영화 검색 (예: dinosaur, TMDB 키워드는 영어만 지원)
    // ---------------------------------------------------------
    public List<MovieDto> discoverMoviesByKeyword(String keyword, boolean koreanOnly) {

        List<MovieDto> movies = discoverByExactKeyword(keyword, koreanOnly);

        // 복수형이면 단수형으로 다시 검색 (예: zombies → zombie)
        if (movies.isEmpty() && keyword.endsWith("s") && !keyword.endsWith("ss")) {
            return discoverByExactKeyword(keyword.substring(0, keyword.length() - 1), koreanOnly);
        }

        return movies;
    }

    private List<MovieDto> discoverByExactKeyword(String keyword, boolean koreanOnly) {

        try {

            String response = request("/3/search/keyword", Map.of("query", keyword));

            // 이름이 정확히 일치하는 키워드만 사용
            for (JsonNode result : objectMapper.readTree(response).path("results")) {

                if (result.path("name").asText().equalsIgnoreCase(keyword)) {
                    return discover("with_keywords", result.path("id").asText(), koreanOnly);
                }
            }

        } catch (Exception e) {

            System.out.println("[TMDB] 키워드 검색 실패: " + keyword);
        }

        return List.of();
    }

    // ---------------------------------------------------------
    // 특정 영화를 좋아하는 사람에게 추천하는 영화 (기본 정보만)
    // ---------------------------------------------------------
    public List<MovieDto> findSimilarMovies(Long movieId) {

        try {

            return parseMovies(request(
                    "/3/movie/" + movieId + "/recommendations",
                    Map.of("language", "ko-KR")
            ));

        } catch (Exception e) {

            System.out.println("[TMDB] 비슷한 영화 조회 실패: " + movieId);

            return List.of();
        }
    }

    private List<MovieDto> discover(String filterName, String filterValue, boolean koreanOnly) {

        Map<String, Object> params = new HashMap<>();
        params.put("language", "ko-KR");
        params.put("include_adult", false);
        params.put("sort_by", "vote_count.desc");
        params.put("vote_average.gte", 6.5);

        if (!filterValue.isEmpty()) {
            params.put(filterName, filterValue);
        }

        if (koreanOnly) {
            params.put("with_original_language", "ko");
        }

        try {

            return parseMovies(request("/3/discover/movie", params));

        } catch (Exception e) {

            System.out.println("[TMDB] 추천 영화 검색 실패: " + filterName + "=" + filterValue);

            return List.of();
        }
    }

    // TMDB API 호출 (값은 URI 변수로 전달해 특수문자도 안전하게 인코딩)
    private String request(String path, Map<String, Object> params) {

        return webClient.get()
                .uri(uriBuilder -> {
                    uriBuilder
                            .scheme("https")
                            .host("api.themoviedb.org")
                            .path(path);

                    params.keySet().forEach(name -> uriBuilder.queryParam(name, "{" + name + "}"));

                    return uriBuilder.build(params);
                })
                .headers(headers -> headers.setBearerAuth(apiToken))
                .retrieve()
                .bodyToMono(String.class)
                .block();
    }

    // ---------------------------------------------------------
    // TMDB 목록 응답에서 영화 기본 정보 추출
    // ---------------------------------------------------------
    private List<MovieDto> parseMovies(String response) throws JsonProcessingException {

        JsonNode root = objectMapper.readTree(response);

        List<MovieDto> movies = new ArrayList<>();

        for (JsonNode movie : root.path("results")) {

            Long movieId = movie.path("id").asLong();

            String title = movie.path("title").asText();

            String overview = movie.path("overview").asText();

            String releaseDate = movie.path("release_date").asText();

            Double rating = movie.path("vote_average").asDouble();

            String posterPath = movie.path("poster_path").asText(null);

            // -------------------------------------------------
            // MovieDto 생성
            // -------------------------------------------------

            MovieDto dto = new MovieDto(
                    movieId,
                    title,
                    overview,
                    releaseDate,
                    rating,
                    List.of(),
                    "",
                    List.of(),
                    posterPath,
                    null
            );

            movies.add(dto);
        }

        return movies;
    }

    // ---------------------------------------------------------
    // 영화 한 편에 장르, 감독, 배우 정보 추가
    // ---------------------------------------------------------
    public MovieDto loadDetails(MovieDto movie) {

        Long movieId = movie.getId();

        // -------------------------------------------------
        // 영화 상세 정보
        // -------------------------------------------------

        // 한국어 상세 정보
        JsonNode koreanDetail = getMovieDetail(
                movieId,
                "ko-KR"
        );

        // 영어 상세 정보
        JsonNode englishDetail = getMovieDetail(
                movieId,
                "en-US"
        );

        // -------------------------------------------------
        // 상영 시간 (TMDB는 정보가 없으면 0으로 제공)
        // -------------------------------------------------

        int minutes = koreanDetail.path("runtime").asInt(0);

        Integer runtime = minutes > 0 ? minutes : null;

        // -------------------------------------------------
        // 장르
        // -------------------------------------------------

        List<String> genres = getGenres(
                koreanDetail,
                englishDetail
        );

        // -------------------------------------------------
        // 감독 / 배우
        // -------------------------------------------------

        // 한국어 credits
        JsonNode koreanCredits = getMovieCredits(
                movieId,
                "ko-KR"
        );

        // 영어 credits
        JsonNode englishCredits = getMovieCredits(
                movieId,
                "en-US"
        );

        String director = getDirector(
                koreanCredits,
                englishCredits
        );

        List<String> actors = getActors(
                koreanCredits,
                englishCredits
        );

        return new MovieDto(
                movieId,
                movie.getTitle(),
                movie.getOverview(),
                movie.getReleaseDate(),
                movie.getRating(),
                genres,
                director,
                actors,
                movie.getPosterPath(),
                runtime
        );
    }

    // ---------------------------------------------------------
    // 영화 상세 정보 조회
    // ---------------------------------------------------------
    private JsonNode getMovieDetail(
            Long movieId,
            String language) {

        try {

            String response = webClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .scheme("https")
                            .host("api.themoviedb.org")
                            .path("/3/movie/" + movieId)
                            .queryParam("language", language)
                            .build())
                    .headers(headers -> headers.setBearerAuth(apiToken))
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();

            return objectMapper.readTree(response);

        } catch (Exception e) {

            System.out.println(
                    "[TMDB] 영화 상세 정보 조회 실패: "
                            + movieId
                            + " / "
                            + language
            );

            return objectMapper.createObjectNode();
        }
    }

    // ---------------------------------------------------------
    // 장르 추출
    // ---------------------------------------------------------
    private List<String> getGenres(
            JsonNode koreanDetail,
            JsonNode englishDetail) {

        List<String> genres = new ArrayList<>();

        JsonNode koreanGenres = koreanDetail.path("genres");
        JsonNode englishGenres = englishDetail.path("genres");

        int count = Math.min(
                koreanGenres.size(),
                englishGenres.size()
        );

        for (int i = 0; i < count; i++) {

            String koreanName =
                    koreanGenres.get(i).path("name").asText();

            String englishName =
                    englishGenres.get(i).path("name").asText();

            if (!koreanName.isBlank()
                    && !englishName.isBlank()) {

                genres.add(
                        koreanName
                                + "("
                                + englishName
                                + ")"
                );

            } else if (!koreanName.isBlank()) {

                genres.add(koreanName);

            } else if (!englishName.isBlank()) {

                genres.add(englishName);
            }
        }

        return genres;
    }

    // ---------------------------------------------------------
    // 영화 출연진 / 제작진 조회
    // ---------------------------------------------------------
    private JsonNode getMovieCredits(
            Long movieId,
            String language) {

        try {

            String response = webClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .scheme("https")
                            .host("api.themoviedb.org")
                            .path("/3/movie/" + movieId + "/credits")
                            .queryParam("language", language)
                            .build())
                    .headers(headers -> headers.setBearerAuth(apiToken))
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();

            return objectMapper.readTree(response);

        } catch (Exception e) {

            System.out.println(
                    "[TMDB] 출연진 정보 조회 실패: "
                            + movieId
                            + " / "
                            + language
            );

            return objectMapper.createObjectNode();
        }
    }

    // ---------------------------------------------------------
    // 감독 추출
    // ---------------------------------------------------------
    private String getDirector(
            JsonNode koreanCredits,
            JsonNode englishCredits) {

        JsonNode koreanCrew = koreanCredits.path("crew");
        JsonNode englishCrew = englishCredits.path("crew");

        String koreanDirector = "";
        String englishDirector = "";

        // 한국어 감독 이름
        for (JsonNode crew : koreanCrew) {

            if ("Director".equals(
                    crew.path("job").asText())) {

                koreanDirector = crew.path("name").asText();

                break;
            }
        }

        // 영어 감독 이름
        for (JsonNode crew : englishCrew) {

            if ("Director".equals(
                    crew.path("job").asText())) {

                englishDirector = crew.path("name").asText();

                break;
            }
        }

        return combineName(
                koreanDirector,
                englishDirector
        );
    }

    // ---------------------------------------------------------
    // 주요 배우 추출
    // ---------------------------------------------------------
    private List<String> getActors(
            JsonNode koreanCredits,
            JsonNode englishCredits) {

        List<String> actors = new ArrayList<>();

        JsonNode koreanCast = koreanCredits.path("cast");
        JsonNode englishCast = englishCredits.path("cast");

        // 최대 5명의 주요 배우
        int count = Math.min(
                5,
                Math.min(
                        koreanCast.size(),
                        englishCast.size()
                )
        );

        for (int i = 0; i < count; i++) {

            String koreanName =
                    koreanCast.get(i)
                            .path("name")
                            .asText();

            String englishName =
                    englishCast.get(i)
                            .path("name")
                            .asText();

            String combinedName =
                    combineName(
                            koreanName,
                            englishName
                    );

            // 배역 이름 (TMDB는 한국어 요청에도 대부분 영어로 제공)
            String character =
                    koreanCast.get(i)
                            .path("character")
                            .asText()
                            .trim();

            if (!combinedName.isBlank()) {
                actors.add(character.isBlank()
                        ? combinedName
                        : combinedName + " - " + character + " 역");
            }
        }

        return actors;
    }

    // ---------------------------------------------------------
    // 한국어 이름 + 영어 이름 결합
    // 예:
    // 커스틴 던스트(Kirsten Dunst)
    // ---------------------------------------------------------
    static String combineName(
            String koreanName,
            String englishName) {

        if (koreanName == null) {
            koreanName = "";
        }

        if (englishName == null) {
            englishName = "";
        }

        koreanName = koreanName.trim();
        englishName = englishName.trim();

        // 한국어 이름이 한자, 히브리어 등으로 되어 있으면 영어 이름만 사용
        if (!englishName.isBlank() && FOREIGN_SCRIPT.matcher(koreanName).find()) {
            return englishName;
        }

        // 둘 다 존재
        if (!koreanName.isBlank()
                && !englishName.isBlank()) {

            // 두 이름이 같은 경우 하나만 사용
            if (koreanName.equalsIgnoreCase(englishName)) {
                return koreanName;
            }

            return koreanName
                    + "("
                    + englishName
                    + ")";
        }

        // 한국어 이름만 존재
        if (!koreanName.isBlank()) {
            return koreanName;
        }

        // 영어 이름만 존재
        return englishName;
    }
}