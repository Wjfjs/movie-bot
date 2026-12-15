package com.moviebot.movie_bot.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.moviebot.movie_bot.dto.MovieDto;

class RecommendationServiceTest {

    private final TmdbService tmdbService = mock(TmdbService.class);
    private final EmbeddingService embeddingService = mock(EmbeddingService.class);
    private final OllamaService ollamaService = mock(OllamaService.class);
    private final RecommendationService service =
            new RecommendationService(tmdbService, embeddingService, new SimilarityService(),
                    new MovieService(tmdbService, embeddingService, mock(VectorStoreService.class)), ollamaService);

    private MovieDto movie(long id, String title, String overview) {
        return new MovieDto(id, title, overview, "2014-11-06", 8.49, List.of(), "", List.of());
    }

    @Test
    void 질문과_비슷한_영화를_줄거리와_함께_추천한다() {
        // 앞의 6편은 질문과 비슷하고, 나머지는 비슷하지 않음
        List<MovieDto> movies = IntStream.range(0, 12)
                .mapToObj(i -> movie(i, (i < 6 ? "비슷" : "다름") + i, "줄거리"))
                .toList();

        when(tmdbService.discoverMovies(List.of(878), false)).thenReturn(movies);
        when(embeddingService.createQueryEmbedding(anyString())).thenReturn(new float[] {1, 0});
        when(embeddingService.createMovieEmbedding(anyString(), any(), anyString())).thenAnswer(call ->
                call.getArgument(0, String.class).startsWith("비슷") ? new float[] {1, 0} : new float[] {0, 1});

        String answer = service.recommend("우주 SF 영화 추천해줘").text();

        assertEquals(3, answer.split("⭐", -1).length - 1);
        assertTrue(answer.contains("(2014) ⭐ 8.5"));
        assertFalse(answer.contains("다름"));
    }

    @Test
    void 추천할_영화가_없으면_빈_답변을_반환한다() {
        when(tmdbService.discoverMovies(List.of(27), true)).thenReturn(List.of(movie(1, "제목", "")));

        assertTrue(service.recommend("한국 공포 영화 추천").isEmpty());
    }

    @Test
    void 장르가_없으면_영화가_나오는_첫_키워드로_추천한다() {
        when(ollamaService.extractKeywords("공룡이 나오는 영화")).thenReturn(List.of("없는키워드", "dinosaur"));
        when(tmdbService.discoverMoviesByKeyword("dinosaur", false)).thenReturn(List.of(movie(1, "쥬라기 공원", "줄거리")));
        when(embeddingService.createQueryEmbedding(anyString())).thenReturn(new float[] {1});
        when(embeddingService.createMovieEmbedding(anyString(), any(), anyString())).thenReturn(new float[] {1});

        assertTrue(service.recommendByContent("공룡이 나오는 영화").text().contains("쥬라기 공원"));
    }

    @Test
    void 특정_영화와_비슷한_영화를_추천한다() {
        when(tmdbService.searchMovieBasic("인터스텔라")).thenReturn(List.of(movie(7, "인터스텔라", "줄거리")));
        when(tmdbService.findSimilarMovies(7L)).thenReturn(List.of(movie(8, "마션", "줄거리")));

        String answer = service.recommend("인터스텔라 같은 영화 추천해줘").text();

        assertTrue(answer.startsWith("'인터스텔라' 좋아하신다면"));
        assertTrue(answer.contains("**마션**"));
    }
}
