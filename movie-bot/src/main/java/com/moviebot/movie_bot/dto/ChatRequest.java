package com.moviebot.movie_bot.dto;

/**
 * 웹 채팅 요청
 *
 * @param message   사용자 질문
 * @param lastMovie 직전에 이야기한 영화 제목 (없으면 null). "감독은 누구야?" 같은 이어지는 질문에 사용
 */
public record ChatRequest(String message, String lastMovie) {
}
