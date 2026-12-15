package com.moviebot.movie_bot.dto;

import java.util.List;

// 웹 채팅 응답
public record ChatResponse(String answer, List<MovieCard> movies) {

    public record MovieCard(
            Long tmdbId,
            String title,
            String releaseDate,
            String meta,
            String description,
            String posterUrl,
            String tmdbUrl
    ) {
    }
}
