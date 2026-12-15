package com.moviebot.movie_bot.service;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import com.moviebot.movie_bot.dto.ChatResponse;
import com.moviebot.movie_bot.dto.MovieAnswer;
import com.moviebot.movie_bot.dto.MovieDto;

// 웹 채팅
// 디스코드와 같은 RagService로 답변을 만들고, 영화 카드 정보를 추가
@Service
public class ChatService {

    private static final String POSTER_URL = "https://image.tmdb.org/t/p/w342";
    private static final String MOVIE_URL = "https://www.themoviedb.org/movie/";

    // 직전 영화를 가리키는 말. 예: "그 영화 감독 누구야?"
    private static final Pattern REFERENCE = Pattern.compile("^(그|이|저|방금)\\s*(영화|작품)");

    // 제목 없이 영화 정보만 묻는 질문. 예: "감독은 누구야?"
    private static final Pattern INFO_ONLY = Pattern.compile(
            "^(감독|배우|출연진?|주연|주인공|줄거리|내용|평점|개봉일?|장르)(은|는|이|가|도|을|를|만|\\s|\\?|$)"
    );

    private final RagService ragService;
    private final MovieService movieService;

    public ChatService(RagService ragService, MovieService movieService) {
        this.ragService = ragService;
        this.movieService = movieService;
    }

    public ChatResponse chat(String message, String lastMovie) {
        MovieAnswer answer = ragService.answer(addLastMovie(message, lastMovie));

        List<ChatResponse.MovieCard> cards = answer.movies().stream()
                .map(movieService::loadCardInfo)
                .filter(Objects::nonNull)
                .map(this::toCard)
                .toList();

        return new ChatResponse(answer.summary(), cards);
    }

    // 이어지는 질문이면 직전 영화 제목을 넣어 완전한 질문으로 변경
    // 예: "그 영화 감독 누구야?" → "인셉션 감독 누구야?"
    static String addLastMovie(String message, String lastMovie) {
        if (lastMovie == null || lastMovie.isBlank()) {
            return message;
        }

        Matcher reference = REFERENCE.matcher(message);

        if (reference.find()) {
            return reference.replaceFirst(Matcher.quoteReplacement(lastMovie));
        }

        return INFO_ONLY.matcher(message).find() ? lastMovie + " " + message : message;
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
                year + " · " + rating,
                movie.getOverview() == null || movie.getOverview().isBlank()
                        ? "등록된 한국어 줄거리가 없습니다."
                        : movie.getOverview(),
                movie.getPosterPath() == null ? null : POSTER_URL + movie.getPosterPath(),
                MOVIE_URL + movie.getId()
        );
    }
}
