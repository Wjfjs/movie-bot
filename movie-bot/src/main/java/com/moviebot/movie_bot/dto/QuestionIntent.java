package com.moviebot.movie_bot.dto;

import java.util.List;

/**
 * 대화 맥락에서 파악한 질문의 의도
 *
 * @param movies 질문이 가리키는 영화 제목
 */
public record QuestionIntent(Type type, List<String> movies) {

    public enum Type {
        MOVIE,      // 특정 영화에 대한 질문
        RECOMMEND,  // 영화 추천 요청
        CHAT        // 인사, 감사 등
    }
}
