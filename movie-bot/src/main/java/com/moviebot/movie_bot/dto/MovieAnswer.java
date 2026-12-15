package com.moviebot.movie_bot.dto;

import java.util.List;

/**
 * 질문에 대한 답변
 *
 * @param text    영화 정보까지 모두 적은 답변 (디스코드용)
 * @param summary 영화 카드와 함께 보여줄 답변 (웹용)
 * @param movies  답변에 나온 영화
 */
public record MovieAnswer(String text, String summary, List<MovieDto> movies) {

    // 답변할 내용이 없음
    public static final MovieAnswer EMPTY = new MovieAnswer("", "", List.of());

    public static MovieAnswer of(String text, List<MovieDto> movies) {
        return new MovieAnswer(text, text, movies);
    }

    public boolean isEmpty() {
        return text.isBlank();
    }
}
