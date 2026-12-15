package com.moviebot.movie_bot.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moviebot.movie_bot.dto.ChatTurn;
import com.moviebot.movie_bot.dto.ChatTurn.MovieRef;
import com.moviebot.movie_bot.dto.MovieDto;
import com.moviebot.movie_bot.dto.PersonDto;

class FilmographyServiceTest {

    private static final PersonDto WACHOWSKI = new PersonDto(9340L, "라나 워쇼스키", true);
    private static final PersonDto REEVES = new PersonDto(6384L, "키아누 리브스", false);
    private static final List<ChatTurn> MATRIX_TALK =
            List.of(new ChatTurn("매트릭스 감독 누구야?", "답변", List.of(new MovieRef("매트릭스", "1999-05-15"))));

    private final TmdbService tmdbService = mock(TmdbService.class);
    private final MovieService movieService = mock(MovieService.class);
    private final FilmographyService service = new FilmographyService(tmdbService, movieService);

    private static MovieDto movie(long id, String title, String date) {
        return new MovieDto(id, title, "줄거리", date, 7.0, List.of(), "", List.of());
    }

    @BeforeEach
    void setUp() {
        when(movieService.loadCardInfo(argThat(movie -> movie != null && movie.getTitle().equals("매트릭스"))))
                .thenReturn(movie(603, "매트릭스", "1999-05-15"));
        when(tmdbService.findMainPerson(603L, true)).thenReturn(WACHOWSKI);
        when(tmdbService.findMainPerson(603L, false)).thenReturn(REEVES);
        when(tmdbService.findPerson("라나 워쇼스키", false)).thenReturn(WACHOWSKI);
        when(tmdbService.findPerson("라나 워쇼스키", true)).thenReturn(WACHOWSKI);
        when(tmdbService.findFilmography(any())).thenReturn(List.of(
                movie(603, "매트릭스", "1999-05-15"), movie(83542, "클라우드 아틀라스", "2012-10-26")));
    }

    private String answer(String question, List<ChatTurn> history) {
        return service.answer(question, history).map(answer -> answer.text()).orElse("없음");
    }

    @Test
    void 앞에서_말한_영화의_감독이나_배우의_다른_작품을_찾는다() {
        String expected = "라나 워쇼스키 감독의 다른 영화로는 클라우드 아틀라스(2012) 등이 있어요.";

        assertEquals(expected, answer("그 감독이 만든 다른 영화는?", MATRIX_TALK));
        assertEquals(expected, answer("감독의 다른 작품 알려줘", MATRIX_TALK));
        assertEquals(expected, answer("매트릭스 감독의 다른 영화", List.of(MATRIX_TALK.get(0))));
        assertEquals("키아누 리브스 배우의 다른 영화로는 클라우드 아틀라스(2012) 등이 있어요.",
                answer("주인공이 나온 다른 영화는?", MATRIX_TALK));
    }

    @Test
    void 이름으로_작품을_찾는다() {
        assertTrue(answer("라나 워쇼스키 감독 영화 추천해줘", List.of()).startsWith("라나 워쇼스키 감독의 영화로는 매트릭스(1999)"));
        assertTrue(answer("라나 워쇼스키가 만든 영화 뭐 있어?", List.of()).startsWith("라나 워쇼스키 감독의 영화로는"));
        assertTrue(answer("라나 워쇼스키는 어떤 사람이야?", List.of()).startsWith("라나 워쇼스키 감독이에요. 대표작으로는"));
    }

    @Test
    void 사람을_찾지_못하면_지어내지_않는다() {
        assertTrue(answer("홍길동 감독 영화 추천해줘", List.of()).contains("찾지 못했어요"));
    }

    @Test
    void 작품_질문이_아니면_답하지_않는다() {
        for (String question : List.of("매트릭스 감독 누구야?", "감독은 누구야?", "주인공 누가 했어?", "공포 영화 추천해줘",
                "공룡이 나오는 영화", "다른 영화 추천해줘", "매트릭스 같은 영화 추천해줘", "한국 범죄 영화 추천해줘",
                "인셉션 몇시간 짜리 영화야?", "이 영화 감독 누구야?", "꿈속에 들어가서 생각을 훔치는 영화 뭐야?")) {
            assertEquals("없음", answer(question, MATRIX_TALK), question);
        }
    }

    @Test
    void 개봉하지_않은_영화와_감독이_아닌_작품은_제외한다() throws Exception {
        var credits = new ObjectMapper().readTree("""
                {"crew": [
                  {"id": 1, "job": "Director", "release_date": "2012-10-26", "vote_count": 10},
                  {"id": 2, "job": "Producer", "release_date": "2005-03-15", "vote_count": 99},
                  {"id": 3, "job": "Director", "release_date": "2999-01-01", "vote_count": 99},
                  {"id": 4, "job": "Director", "release_date": "1999-03-31", "vote_count": 50},
                  {"id": 5, "job": "Director"}
                ]}
                """);

        assertEquals(List.of(4L, 1L), TmdbService.selectFilmography(credits, true, "2026-12-15").stream()
                .map(movie -> movie.path("id").asLong())
                .toList());
    }
}
