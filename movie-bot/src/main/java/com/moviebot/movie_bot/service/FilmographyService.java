package com.moviebot.movie_bot.service;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.moviebot.movie_bot.dto.ChatTurn;
import com.moviebot.movie_bot.dto.ChatTurn.MovieRef;
import com.moviebot.movie_bot.dto.MovieAnswer;
import com.moviebot.movie_bot.dto.MovieDto;
import com.moviebot.movie_bot.dto.PersonDto;

// 감독이나 배우의 작품 질문에 TMDB의 실제 작품 목록으로 답변
// LLM에 맡기면 다른 사람의 영화를 지어내므로 사용하지 않음
@Service
public class FilmographyService {

    private static final int MOVIE_COUNT = 5;

    // 예: "봉준호 감독 영화 추천해줘", "톰 하디가 나오는 영화", "라나 워쇼스키는 어떤 사람이야?", "인셉션 감독의 다른 영화"
    private static final Pattern NAMED = Pattern.compile(
            "^(?:그럼\\s+|혹시\\s+)?(?<name>.{2,20}?)\\s*(?<role>감독|배우)?님?(?:이|가|의|은|는)?\\s*"
                    + "(?<verb>만든|연출한|찍은|감독한|출연한|출연하는|나오는|나온|주연한|주연인)?\\s*(?:다른\\s*|또\\s*|유명한\\s*)?"
                    + "(?<target>영화|작품|대표작|필모|출연작|연출작|누구|어떤\\s*(?:사람|감독|배우))"
    );

    // 앞에서 이야기한 사람. 예: "그 감독이 만든 다른 영화는?", "주인공이 나온 다른 작품"
    private static final Pattern REFERENCE = Pattern.compile(
            "^(?:그럼\\s+|혹시\\s+)?(?<pointer>이|그|저)?\\s*(?:영화\\s*)?(?<role>감독|배우|사람|주인공|주연)"
                    + ".*(?:다른|또|만든|나온|찍은|출연한|대표작|필모|작품|출연작|연출작)"
    );

    // "인셉션 주인공"처럼 영화 제목 뒤에 역할이 붙은 말
    private static final Pattern TITLE_WITH_ROLE = Pattern.compile("^(?<title>.+?)\\s*(?<role>감독|배우|주인공|주연)$");

    private static final Pattern POINTER = Pattern.compile("^(이|그|저)?\\s*(영화\\s*)?(감독|배우|사람|주인공|주연|영화)?(님|들)?$");
    private static final Pattern SIMILAR = Pattern.compile("같은|비슷한");
    private static final Pattern OTHER = Pattern.compile("다른|또|더\\s");

    private final TmdbService tmdbService;
    private final MovieService movieService;

    public FilmographyService(TmdbService tmdbService, MovieService movieService) {
        this.tmdbService = tmdbService;
        this.movieService = movieService;
    }

    // 감독이나 배우의 작품을 묻는 질문이 아니면 빈 값
    public Optional<MovieAnswer> answer(String question, List<ChatTurn> history) {
        return answer(question, history, OTHER.matcher(question).find());
    }

    // excludeMentioned: 이미 이야기한 영화를 제외할지
    public Optional<MovieAnswer> answer(String question, List<ChatTurn> history, boolean excludeMentioned) {
        String text = question.strip();

        if (SIMILAR.matcher(text).find()) {
            return Optional.empty();
        }

        // 이름이나 영화 제목이 있는 질문=====================================================================
        Matcher named = NAMED.matcher(text);

        if (named.find() && !POINTER.matcher(named.group("name").strip()).matches()) {
            PersonDto person = findNamedPerson(named);

            if (person != null) {
                return Optional.of(listMovies(person, isIntroduction(named), excludeMentioned, history));
            }

            if (isIntroduction(named)) {
                return Optional.empty();
            }

            person = findPersonOfTitle(named);

            if (person != null) {
                return Optional.of(listMovies(person, false, excludeMentioned, history));
            }

            // "OO 감독 영화"인데 찾지 못하면 관계없는 영화를 추천하지 않음
            if (named.group("role") != null) {
                return Optional.of(MovieAnswer.of(
                        "'%s' %s의 작품 정보를 찾지 못했어요. 이름을 정확히 알려주시면 다시 찾아볼게요."
                                .formatted(named.group("name").strip(), named.group("role")),
                        List.of()
                ));
            }
        }

        // 앞에서 이야기한 사람을 가리키는 질문==============================================================
        Matcher reference = REFERENCE.matcher(text);

        if (!reference.find()) {
            return Optional.empty();
        }

        PersonDto person = findReferredPerson(reference, history);

        return person == null ? Optional.empty() : Optional.of(listMovies(person, false, excludeMentioned, history));
    }

    // 예: "라나 워쇼스키는 누구야?"
    private boolean isIntroduction(Matcher named) {
        String target = named.group("target");

        return target.equals("누구") || target.startsWith("어떤");
    }

    private PersonDto findNamedPerson(Matcher named) {
        String name = named.group("name").strip();
        boolean roleGiven = named.group("role") != null;
        boolean personExpected = roleGiven || named.group("verb") != null || !named.group("target").matches("영화|작품");

        // 장르나 소재를 사람 이름으로 잘못 찾지 않도록 짧은 이름은 "감독", "배우"가 있을 때만 검색
        if (TITLE_WITH_ROLE.matcher(name).matches()
                || (!roleGiven && name.replace(" ", "").length() < 3)
                || (!personExpected && !QuestionAnalyzer.findGenres(name).isEmpty())) {
            return null;
        }

        PersonDto person = tmdbService.findPerson(name, roleGiven);

        if (person == null) {
            return null;
        }

        String hint = (roleGiven ? named.group("role") : "") + (named.group("verb") == null ? "" : named.group("verb"));

        return hint.isEmpty() ? person : new PersonDto(person.id(), person.name(), isDirectorRole(hint));
    }

    // 예: "인셉션 감독의 다른 영화", "인셉션 주인공이 나온 작품"
    private PersonDto findPersonOfTitle(Matcher named) {
        String title = named.group("name").strip();
        String role = named.group("role");
        Matcher titleWithRole = TITLE_WITH_ROLE.matcher(title);

        if (titleWithRole.matches()) {
            title = titleWithRole.group("title");
            role = titleWithRole.group("role");
        }

        return role == null ? null : findPersonOfMovie(new MovieRef(title, ""), isDirectorRole(role));
    }

    private PersonDto findReferredPerson(Matcher reference, List<ChatTurn> history) {
        String role = reference.group("role");

        for (int i = history.size() - 1; i >= 0; i--) {
            ChatTurn turn = history.get(i);

            // "그 감독"은 앞 질문에서 이름을 말한 사람일 수 있음
            if (reference.group("pointer") != null) {
                Matcher named = NAMED.matcher(turn.question());

                if (named.find() && !POINTER.matcher(named.group("name").strip()).matches()) {
                    PersonDto person = findNamedPerson(named);

                    if (person != null) {
                        return person;
                    }
                }
            }

            if (!turn.movies().isEmpty()) {
                boolean director = role.equals("사람")
                        ? !turn.question().matches(".*(배우|주인공|주연|나와|나오|출연).*")
                        : isDirectorRole(role);

                return findPersonOfMovie(turn.movies().get(0), director);
            }
        }

        return null;
    }

    private PersonDto findPersonOfMovie(MovieRef ref, boolean director) {
        MovieDto movie = movieService.loadCardInfo(new MovieDto(
                null, ref.title(), "", ref.releaseDate() == null ? "" : ref.releaseDate(), null, List.of(), "", List.of()
        ));

        return movie == null ? null : tmdbService.findMainPerson(movie.getId(), director);
    }

    private static boolean isDirectorRole(String text) {
        return text.matches(".*(감독|만든|연출|찍은).*");
    }

    private MovieAnswer listMovies(PersonDto person, boolean introduction, boolean excludeMentioned, List<ChatTurn> history) {
        Set<String> mentioned = history.stream()
                .flatMap(turn -> turn.movies().stream())
                .map(MovieRef::title)
                .collect(Collectors.toSet());

        List<MovieDto> movies = tmdbService.findFilmography(person).stream()
                .filter(movie -> !excludeMentioned || !mentioned.contains(movie.getTitle()))
                .limit(MOVIE_COUNT)
                .toList();

        String name = person.name() + (person.director() ? " 감독" : " 배우");

        if (movies.isEmpty()) {
            return MovieAnswer.of("TMDB에서 " + name + "의 " + (excludeMentioned ? "다른 " : "") + "영화를 찾지 못했어요.", List.of());
        }

        String titles = movies.stream()
                .map(movie -> movie.getTitle() + "(" + movie.getReleaseDate().substring(0, 4) + ")")
                .collect(Collectors.joining(", "));

        String answer = introduction
                ? name + "이에요. 대표작으로는 " + titles + " 등이 있어요."
                : name + "의 " + (excludeMentioned ? "다른 " : "") + "영화로는 " + titles + " 등이 있어요.";

        // "감독"은 받침이 있고 "배우"는 없음
        return MovieAnswer.of(person.director() ? answer : answer.replace("배우이에요.", "배우예요."), movies);
    }
}
