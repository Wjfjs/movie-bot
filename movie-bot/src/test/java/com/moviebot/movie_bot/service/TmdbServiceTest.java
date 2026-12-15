package com.moviebot.movie_bot.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TmdbServiceTest {

    @Test
    void 한국어_이름과_영어_이름을_함께_표기한다() {
        assertEquals("송강호(Song Kang-ho)", TmdbService.combineName("송강호", "Song Kang-ho"));
        assertEquals("Michael Peña", TmdbService.combineName("Michael Peña", "Michael Peña"));
    }

    @Test
    void 한국어_이름이_다른_문자로_되어_있으면_영어_이름만_사용한다() {
        assertEquals("Oded Fehr", TmdbService.combineName("עודד פהר", "Oded Fehr"));
        assertEquals("Zhao Benshan", TmdbService.combineName("赵本山", "Zhao Benshan"));
    }
}
