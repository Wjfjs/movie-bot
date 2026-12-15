package com.moviebot.movie_bot.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.moviebot.movie_bot.dto.ChatResponse;
import com.moviebot.movie_bot.dto.MovieAnswer;
import com.moviebot.movie_bot.dto.MovieDto;

class ChatServiceTest {

    private final RagService ragService = mock(RagService.class);
    private final TmdbService tmdbService = mock(TmdbService.class);
    private final ChatService chatService = new ChatService(ragService,
            new MovieService(tmdbService, mock(EmbeddingService.class), mock(VectorStoreService.class)));

    private MovieDto movie(Long id, String title, String releaseDate, String posterPath) {
        return new MovieDto(id, title, "줄거리", releaseDate, 7.5, List.of(), "", List.of(), posterPath);
    }

    @Test
    void 이어지는_질문에는_직전_영화_제목을_넣는다() {
        assertEquals("인셉션 감독은 누구야?", ChatService.addLastMovie("감독은 누구야?", "인셉션"));
        assertEquals("인셉션 배우 알려줘", ChatService.addLastMovie("그 영화 배우 알려줘", "인셉션"));
    }

    @Test
    void 새로운_질문은_그대로_사용한다() {
        assertEquals("기생충 감독 누구야?", ChatService.addLastMovie("기생충 감독 누구야?", "인셉션"));
        assertEquals("우주 영화 추천해줘", ChatService.addLastMovie("우주 영화 추천해줘", "인셉션"));
        assertEquals("감독은 누구야?", ChatService.addLastMovie("감독은 누구야?", null));
    }

    @Test
    void 저장된_영화는_제목과_개봉일로_포스터를_찾는다() {
        when(ragService.answer("미녀와 야수")).thenReturn(MovieAnswer.of("답변",
                List.of(movie(null, "미녀와 야수", "2017-03-16", null))));
        when(tmdbService.searchMovieBasic("미녀와 야수")).thenReturn(List.of(
                movie(1L, "미녀와 야수", "1992-07-04", "/old.jpg"),
                movie(2L, "미녀와 야수", "2017-03-16", "/new.jpg")));

        ChatResponse response = chatService.chat("미녀와 야수", null);

        assertEquals("답변", response.answer());
        assertEquals("https://image.tmdb.org/t/p/w342/new.jpg", response.movies().get(0).posterUrl());
        assertEquals("2017 · ⭐ 7.5", response.movies().get(0).meta());
    }
}
