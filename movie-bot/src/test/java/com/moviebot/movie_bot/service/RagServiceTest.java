package com.moviebot.movie_bot.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.moviebot.movie_bot.dto.ChatTurn;
import com.moviebot.movie_bot.dto.MovieAnswer;
import com.moviebot.movie_bot.dto.MovieDto;
import com.moviebot.movie_bot.rag.MovieDocument;
import com.moviebot.movie_bot.rag.SearchResult;

class RagServiceTest {

    private final EmbeddingService embeddingService = mock(EmbeddingService.class);
    private final VectorStoreService vectorStoreService = mock(VectorStoreService.class);
    private final OllamaService ollamaService = mock(OllamaService.class);
    private final TmdbService tmdbService = mock(TmdbService.class);

    private final RecommendationService recommendationService = mock(RecommendationService.class);

    private RagService ragService;

    @BeforeEach
    void setUp() {
        MovieService movieService = new MovieService(tmdbService, embeddingService, vectorStoreService);
        ragService = new RagService(embeddingService, vectorStoreService, ollamaService, movieService, recommendationService);

        when(vectorStoreService.findByTitle(anyString())).thenReturn(List.of());
        when(vectorStoreService.search(any(), anyInt(), anyDouble())).thenReturn(List.of());
        when(ollamaService.generateMovieAnswer(anyString(), anyString(), anyList())).thenReturn("답변");
        when(recommendationService.recommend(anyString())).thenReturn(MovieAnswer.EMPTY);
        when(recommendationService.recommendByContent(anyString())).thenReturn(MovieAnswer.EMPTY);
    }

    private MovieDto movie(long id, String title, String director) {
        return new MovieDto(id, title, "줄거리", "2010-07-21", 8.4, List.of(), director, List.of());
    }

    @Test
    void 문장형_질문은_추출한_제목으로_TMDB를_검색하고_한_편만_상세_조회한다() {
        String question = "인셉션 배우 알려줘";
        MovieDto other = movie(1, "인셉션: 더 코볼 잡", "");
        MovieDto inception = movie(2, "인셉션", "");

        when(ollamaService.extractMovieTitle(question)).thenReturn("인셉션");
        when(tmdbService.searchMovieBasic("인셉션")).thenReturn(List.of(other, inception));
        when(tmdbService.loadDetails(inception)).thenReturn(movie(2, "인셉션", "크리스토퍼 놀란"));

        assertEquals("답변", ragService.generateAnswer(question));

        verify(tmdbService, times(1)).loadDetails(any());
        verify(tmdbService, never()).searchMovie(anyString());
        verify(ollamaService).generateMovieAnswer(eq(question), contains("크리스토퍼 놀란"), anyList());
    }

    @Test
    void 추출한_제목이_저장되어_있으면_TMDB를_호출하지_않는다() {
        String question = "인셉션 감독 누구야?";

        when(ollamaService.extractMovieTitle(question)).thenReturn("인셉션");
        when(vectorStoreService.findByTitle("인셉션"))
                .thenReturn(List.of(new MovieDocument("인셉션", "TMDB ID: 1\n상영 시간: 2시간\n저장된 정보", new float[0])));

        ragService.generateAnswer(question);

        verify(ollamaService).generateMovieAnswer(eq(question), contains("저장된 정보"), anyList());
        verify(tmdbService, never()).searchMovieBasic(anyString());
    }

    @Test
    void 질문에_없는_제목이_추출되면_질문을_그대로_사용한다() {
        String question = "우주 탐험대의 귀환";

        when(ollamaService.extractMovieTitle(question)).thenReturn("인터스텔라");

        ragService.generateAnswer(question);

        verify(tmdbService).searchMovieBasic(question);
        verify(tmdbService, never()).searchMovieBasic("인터스텔라");
    }

    @Test
    void 질문이_저장된_제목과_같으면_제목을_추출하지_않는다() {
        when(vectorStoreService.findByTitle("인셉션"))
                .thenReturn(List.of(new MovieDocument("인셉션", "TMDB ID: 1\n상영 시간: 2시간\n저장된 정보", new float[0])));

        ragService.generateAnswer("인셉션");

        verify(ollamaService, never()).extractMovieTitle(anyString());
    }

    @Test
    void 추천_요청은_추천_서비스로_답한다() {
        when(recommendationService.recommend("우주 영화 추천해줘")).thenReturn(MovieAnswer.of("추천 답변", List.of()));

        assertEquals("추천 답변", ragService.generateAnswer("우주 영화 추천해줘"));

        verify(tmdbService, never()).searchMovieBasic(anyString());
    }

    @Test
    void 내용을_묘사한_질문은_벡터_검색으로_답하고_TMDB_제목_검색을_하지_않는다() {
        String question = "꿈속에 들어가서 생각을 훔치는 영화";
        MovieDocument inception = new MovieDocument("인셉션", "TMDB ID: 1\n상영 시간: 2시간\n저장된 정보", new float[0]);

        when(vectorStoreService.search(any(), anyInt(), anyDouble()))
                .thenReturn(List.of(new SearchResult(inception, 0.5)));

        ragService.generateAnswer(question);

        verify(ollamaService).generateMovieAnswer(eq(question), contains("저장된 정보"), anyList());
        verify(tmdbService, never()).searchMovieBasic(anyString());
    }

    @Test
    void 여러_영화가_검색되면_답변에_나온_영화만_돌려준다() {
        String question = "꿈속에 들어가서 생각을 훔치는 영화";

        when(vectorStoreService.search(any(), anyInt(), anyDouble())).thenReturn(List.of(
                new SearchResult(new MovieDocument("부고니아", "개봉일: 2025-11-05\nTMDB ID: 1\n상영 시간: 2시간\n", new float[0]), 0.5),
                new SearchResult(new MovieDocument("인셉션", "개봉일: 2010-07-21\nTMDB ID: 1\n상영 시간: 2시간\n", new float[0]), 0.45)));
        when(ollamaService.generateMovieAnswer(eq(question), anyString(), anyList())).thenReturn("인셉션입니다.");

        List<MovieDto> movies = ragService.answer(question).movies();

        assertEquals(1, movies.size());
        assertEquals("인셉션", movies.get(0).getTitle());
        assertEquals("2010-07-21", movies.get(0).getReleaseDate());
    }

    @Test
    void 저장되지_않은_제목은_비슷한_영화_대신_TMDB에서_찾는다() {
        MovieDto mummy = movie(1, "미이라", "");

        when(ollamaService.extractMovieTitle("미이라")).thenReturn("미이라");
        when(vectorStoreService.search(any(), anyInt(), anyDouble()))
                .thenReturn(List.of(new SearchResult(new MovieDocument("미이라 2", "TMDB ID: 1\n상영 시간: 2시간\n2편 정보", new float[0]), 0.6)));
        when(tmdbService.searchMovieBasic("미이라")).thenReturn(List.of(mummy));
        when(tmdbService.loadDetails(mummy)).thenReturn(mummy);

        ragService.generateAnswer("미이라");

        verify(ollamaService).generateMovieAnswer(eq("미이라"), contains("영화 제목: 미이라\n"), anyList());
    }

    @Test
    void 상영_시간이_없는_저장된_영화는_TMDB에서_다시_조회해_갱신한다() {
        MovieDto found = movie(27205, "인셉션", "");
        MovieDto detail = new MovieDto(27205L, "인셉션", "줄거리", "2010-07-21", 8.4,
                List.of("SF"), "크리스토퍼 놀란", List.of(), null, 148);

        when(vectorStoreService.findByTitle("인셉션"))
                .thenReturn(List.of(new MovieDocument("인셉션", "개봉일: 2010-07-21\n", new float[0])));
        when(tmdbService.searchMovieBasic("인셉션")).thenReturn(List.of(found));
        when(tmdbService.loadDetails(found)).thenReturn(detail);

        ragService.answer("인셉션");

        verify(vectorStoreService).updateDocument(any(), any());
        verify(ollamaService).generateMovieAnswer(eq("인셉션"), contains("상영 시간: 2시간 28분 (148분)"), anyList());
    }

    @Test
    void 대화에_나온_영화는_개봉_연도까지_같은_영화를_찾는다() {
        MovieDto old = new MovieDto(1L, "혹성탈출", "줄거리", "1968-02-07", 7.7, List.of(), "", List.of());
        MovieDto remake = new MovieDto(2L, "혹성탈출", "줄거리", "2001-07-25", 5.8, List.of(), "", List.of());

        when(tmdbService.searchMovieBasic("혹성탈출")).thenReturn(List.of(remake, old));
        when(tmdbService.loadDetails(old)).thenReturn(old);

        MovieAnswer answer = ragService.answerAbout("감독은?",
                List.of(new ChatTurn.MovieRef("혹성탈출", "1968-02-07")), List.of());

        assertEquals(1L, answer.movies().get(0).getId());
    }
}
