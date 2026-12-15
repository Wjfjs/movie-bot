package com.moviebot.movie_bot.service;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.springframework.stereotype.Service;

import com.moviebot.movie_bot.dto.ChatResponse;
import com.moviebot.movie_bot.dto.ChatTurn;
import com.moviebot.movie_bot.dto.MovieAnswer;
import com.moviebot.movie_bot.dto.MovieDto;

// 웹 채팅
// 디스코드와 같은 ConversationService로 답변을 만들고, 영화 카드 정보를 추가
@Service
public class ChatService {

    private static final String POSTER_URL = "https://image.tmdb.org/t/p/w342";
    private static final String MOVIE_URL = "https://www.themoviedb.org/movie/";

    private final ConversationService conversationService;
    private final MovieService movieService;

    public ChatService(ConversationService conversationService, MovieService movieService) {
        this.conversationService = conversationService;
        this.movieService = movieService;
    }

    public ChatResponse chat(String message, List<ChatTurn> history) {
        MovieAnswer answer = conversationService.answer(message, history);

        List<ChatResponse.MovieCard> cards = answer.movies().stream()
                .map(movieService::loadCardInfo)
                .filter(Objects::nonNull)
                .map(this::toCard)
                .toList();

        return new ChatResponse(answer.summary(), cards);
    }

    private ChatResponse.MovieCard toCard(MovieDto movie) {
        String releaseDate = movie.getReleaseDate();
        String year = releaseDate != null && releaseDate.length() >= 4
                ? releaseDate.substring(0, 4)
                : "개봉일 미정";
        String rating = movie.getRating() == null || movie.getRating() == 0
                ? "평점 없음"
                : String.format(Locale.ROOT, "⭐ %.1f", movie.getRating());

        return new ChatResponse.MovieCard(
                movie.getId(),
                movie.getTitle(),
                releaseDate,
                year + " · " + rating,
                movie.getOverview() == null || movie.getOverview().isBlank()
                        ? "등록된 한국어 줄거리가 없습니다."
                        : movie.getOverview(),
                movie.getPosterPath() == null ? null : POSTER_URL + movie.getPosterPath(),
                MOVIE_URL + movie.getId()
        );
    }
}
