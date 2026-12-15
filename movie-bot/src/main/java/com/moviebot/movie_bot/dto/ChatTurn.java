package com.moviebot.movie_bot.dto;

import java.util.List;

/**
 * 이전 대화 한 번 (질문과 답변)
 *
 * @param question 사용자 질문
 * @param answer   봇 답변
 * @param movies   답변에 나온 영화
 */
public record ChatTurn(String question, String answer, List<MovieRef> movies) {

    /**
     * 대화에 나온 영화
     *
     * @param releaseDate 제목이 같은 영화를 구분하기 위한 개봉일
     */
    public record MovieRef(String title, String releaseDate) {
    }
}
