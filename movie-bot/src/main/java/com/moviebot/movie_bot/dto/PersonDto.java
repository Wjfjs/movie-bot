package com.moviebot.movie_bot.dto;

/**
 * 감독 또는 배우
 *
 * @param director 감독이면 true, 배우이면 false
 */
public record PersonDto(Long id, String name, boolean director) {
}
