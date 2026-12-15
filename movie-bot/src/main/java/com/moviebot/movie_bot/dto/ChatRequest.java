package com.moviebot.movie_bot.dto;

import java.util.List;

/**
 * 웹 채팅 요청
 *
 * @param message 사용자 질문
 * @param history 같은 대화창의 이전 대화 (오래된 순서, 없으면 null)
 */
public record ChatRequest(String message, List<ChatTurn> history) {
}
