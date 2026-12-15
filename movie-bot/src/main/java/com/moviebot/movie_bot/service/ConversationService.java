package com.moviebot.movie_bot.service;

import java.util.LinkedHashSet;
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
import com.moviebot.movie_bot.dto.QuestionIntent;

// 이전 대화를 참고해 질문에 답변 (웹, 디스코드 공용)
// 제목이 없는 질문은 대화에 나온 영화 중 어떤 영화인지 알아냄
@Service
public class ConversationService {

    private static final int MAX_TURNS = 4;             // 참고할 이전 대화 수
    private static final int MAX_TEXT_LENGTH = 300;     // 이전 질문, 답변 하나의 최대 길이

    // 앞에서 말한 영화와 비슷한 영화 요청. 예: "비슷한 영화 추천해줘", "이런 영화 또 있어?"
    private static final Pattern SIMILAR_TO_LAST = Pattern.compile(
            "^((이|그|저)(거|것)?\\s*(영화)?\\s*(이랑|랑|와|과|하고)?\\s*)?(비슷한|같은)\\s*(영화|거|것|작품|느낌)"
                    + "|^(이런|그런)\\s*(영화|거|것|작품|느낌)"
    );

    // 직전과 같은 조건으로 다시 추천 요청. 예: "다른 거 추천해줘", "더 추천해줘"
    private static final Pattern RECOMMEND_AGAIN = Pattern.compile(
            "^(다른\\s*(거|것|건|영화|작품)|(또|더|하나\\s*더)\\s*(추천|없|있|다른))"
    );

    // 여러 영화 비교. 예: "기생충이랑 뭐가 더 길어?"
    private static final Pattern COMPARISON = Pattern.compile("비교|보다|(랑|하고|와|과)\\s.*(더|뭐가|어느|어떤|차이)");

    // 비교할 영화 제목. LLM이 한 편만 찾는 경우가 많아 직접 확인
    private static final Pattern COMPARED_TITLE = Pattern.compile("^(?:그럼\\s+|영화\\s+)*(.+?)\\s*(?:이랑|랑|하고|보다|와|과)\\s");

    // 앞 질문을 다른 영화에 이어서 묻는 말. 예: "그럼 기생충은?", "인터스텔라는?"
    private static final Pattern TITLE_ONLY = Pattern.compile("^(?:그럼\\s+|그러면\\s+)?(?:영화\\s+)?(.+?)[은는]\\s*\\?+$");

    // 추천 목록에서 순서로 가리키는 말. 예: "두 번째 거 감독 누구야?"
    private static final Pattern ORDER = Pattern.compile("((첫|두|세|네|다섯|[1-5])\\s*번째?|마지막)\\s*(영화|거|것|작품)?");

    // 앞에서 말한 사람이 다른 영화에도 참여했는지 묻는 말. 예: "올드보이도 만들었어?", "그 배우 기생충에도 나왔어?"
    private static final Pattern ALSO = Pattern.compile(
            "^(?:(?:이|그|저)?\\s*(?:감독|배우|사람|주인공)님?(?:이|은)?\\s+)?(.+?)에?도\\s*(?:만들었|찍었|연출|감독했|나왔|나와|나오|출연)"
    );

    // 비교하는 말 앞에 나오지만 제목이 아닌 말. 예: "생각보다 길어?", "이거보다"
    private static final Pattern NOT_TITLE = Pattern.compile("이건|그건|저건|다른.*|.*번째.*|첫.*|마지막.*|처음.*|이|그|저|이거|그거|생각|예상|아이|애들|가족|친구|부모님|(이|그|저)\\s*(거|것|영화)|.*(둘|중).*");

    // 최근 영화 두 편. 예: "둘 중에 뭐가 길어?"
    private static final Pattern BOTH = Pattern.compile("^(이|그|저)?\\s*(둘|두\\s*(편|영화))");

    // 영화를 찾아 달라는 말. LLM이 추천 요청으로 잘못 판단한 질문을 거르는 데 사용
    private static final Pattern REQUEST = Pattern.compile("있어|있나|있을까|없어|없나|찾아|보고\\s*싶|볼래|볼까|골라");

    // 직전에 나온 영화 모두. 예: "이 중에 제일 짧은 거", "둘 중에 뭐가 길어?"
    private static final Pattern AMONG_LAST = Pattern.compile(
            "^(이|그|저)?\\s*(둘|셋|두\\s*편|세\\s*편|영화들?)?\\s*중(에|에서)?\\s"
    );

    private final RagService ragService;
    private final OllamaService ollamaService;
    private final FilmographyService filmographyService;

    public ConversationService(RagService ragService, OllamaService ollamaService, FilmographyService filmographyService) {
        this.ragService = ragService;
        this.ollamaService = ollamaService;
        this.filmographyService = filmographyService;
    }

    public MovieAnswer answer(String question, List<ChatTurn> previousTurns) {
        List<ChatTurn> history = recentTurns(previousTurns);
        List<MovieRef> lastMovies = findLastMovies(history);

        // 감독이나 배우의 작품 질문=======================================================================
        Optional<MovieAnswer> filmography = filmographyService.answer(question, history);

        if (filmography.isPresent()) {
            return filmography.get();
        }

        // 추천 요청====================================================================================
        if (!lastMovies.isEmpty() && SIMILAR_TO_LAST.matcher(question).find()) {
            return ragService.recommend(similarRequest(lastMovies.get(0)), mentionedTitles(history));
        }

        if (RECOMMEND_AGAIN.matcher(question).find()) {
            String request = findLastRecommendRequest(question, history);

            return filmographyService.answer(request, history, true)
                    .orElseGet(() -> ragService.recommend(request, mentionedTitles(history)));
        }

        if (QuestionAnalyzer.isRecommendation(question)) {
            return ragService.recommend(question, mentionedTitles(history));
        }

        // 대화가 없으면 내용을 묘사한 질문을 바로 검색. 예: "공룡이 나오는 영화"
        if (history.isEmpty() && QuestionAnalyzer.isDescription(question)) {
            return ragService.answer(question, history);
        }

        // 예: "두 번째 영화 감독 누구야?" (LLM은 순서를 자주 잘못 셈)
        MovieRef ordered = findByOrder(question, lastMovies);

        if (ordered != null) {
            return answerAboutMovies(question, List.of(ordered.title()), history, lastMovies);
        }

        // 예: "올드보이도 만들었어?" (앞에서 말한 영화가 아니라 올드보이의 감독을 확인)
        Matcher also = ALSO.matcher(question.strip());

        if (!lastMovies.isEmpty() && also.find() && !NOT_TITLE.matcher(also.group(1)).matches()) {
            return answerAboutMovies(question, List.of(also.group(1)), history, lastMovies);
        }

        // 예: "그럼 기생충은?" (LLM이 앞에서 말한 영화로 답하거나 인사로 판단하는 경우가 있어 직접 확인)
        Matcher titleOnly = TITLE_ONLY.matcher(question.strip());

        if (!lastMovies.isEmpty()
                && titleOnly.find()
                && !MovieContextFilter.hasTopic(question)
                && !MovieFactAnswer.isUnsupported(question)
                && !NOT_TITLE.matcher(titleOnly.group(1)).matches()) {
            return answerAboutMovies(question, List.of(titleOnly.group(1)), history, lastMovies);
        }

        // 대화 맥락으로 의도 파악========================================================================
        QuestionIntent intent = ollamaService.analyzeQuestion(question, history);

        System.out.println("[대화] 의도: " + intent);

        // 예: "아이랑 같이 봐도 돼?"는 추천 요청이 아니라 지금 이야기하는 영화에 대한 질문
        if (intent.type() == QuestionIntent.Type.RECOMMEND
                && !lastMovies.isEmpty()
                && !REQUEST.matcher(question).find()
                && !QuestionAnalyzer.isDescription(question)
                && QuestionAnalyzer.findGenres(question).isEmpty()) {
            return answerAboutMovies(question, intent.movies(), history, lastMovies);
        }

        return switch (intent.type()) {
            case CHAT -> MovieAnswer.of(ollamaService.generateChatAnswer(question, history), List.of());
            case RECOMMEND -> QuestionAnalyzer.isDescription(question)
                    ? ragService.answer(question, List.of())
                    : ragService.recommend(question, mentionedTitles(history));
            case MOVIE -> answerAboutMovies(question, intent.movies(), history, lastMovies);
        };
    }

    private MovieAnswer answerAboutMovies(
            String question,
            List<String> titles,
            List<ChatTurn> history,
            List<MovieRef> lastMovies) {

        Set<MovieRef> movies = new LinkedHashSet<>();
        boolean newMovie = false;

        for (String title : titles) {
            MovieRef mentioned = findMentioned(title, history);

            if (mentioned != null) {
                movies.add(mentioned);
            }
            else if (normalize(question).contains(normalize(title))) {
                // 대화에 없던 영화가 질문에 나옴
                movies.add(new MovieRef(title, null));
                newMovie = true;
            }
        }

        // "이 중에", "둘 중에"는 직전에 나온 영화를 모두, "OO이랑 비교"는 직전 영화 한 편을 함께 비교
        if (BOTH.matcher(question).find()) {
            movies.clear();
            movies.addAll(lastDistinctMovies(history, 2));
        }
        else if (AMONG_LAST.matcher(question).find()) {
            movies.addAll(lastMovies.size() > 1 ? lastMovies : lastDistinctMovies(history, 2));
        }
        else if (COMPARISON.matcher(question).find() && movies.size() <= 1) {
            MovieRef compared = findComparedMovie(question, movies, history);

            if (compared != null) {
                movies.add(compared);
            }

            if (movies.size() == 1) {
                movies.addAll(lastDistinctMovies(history, 1));
            }
        }

        // 새 영화 한 편에 대한 질문은 제목을 더 정확하게 뽑는 기존 검색 사용
        if (newMovie && movies.size() == 1) {
            return ragService.answer(question, history);
        }

        if (movies.isEmpty()) {
            if (lastMovies.isEmpty() || QuestionAnalyzer.isDescription(question)) {
                return ragService.answer(question, history);
            }

            // 영화를 알아내지 못했으면 직전에 이야기한 영화로 판단
            movies.addAll(lastMovies);
        }

        System.out.println("[대화] 질문한 영화: " + movies);

        // "두 번째 영화"를 그대로 주면 LLM이 시리즈의 2편으로 이해하므로 제목으로 바꿈
        String clearQuestion = movies.size() == 1
                ? ORDER.matcher(question).replaceFirst(Matcher.quoteReplacement(movies.iterator().next().title()))
                : question;

        return ragService.answerAbout(clearQuestion, List.copyOf(movies), history);
    }

    // 최근 대화만 남기고 긴 글은 줄임
    private List<ChatTurn> recentTurns(List<ChatTurn> turns) {
        if (turns == null) {
            return List.of();
        }

        return turns.stream()
                .skip(Math.max(0, turns.size() - MAX_TURNS))
                .filter(turn -> turn != null && turn.question() != null && turn.answer() != null)
                .map(turn -> new ChatTurn(
                        shorten(turn.question()),
                        shorten(turn.answer()),
                        turn.movies() == null ? List.of() : turn.movies().stream()
                                .filter(movie -> movie != null && movie.title() != null && !movie.title().isBlank())
                                .limit(5)
                                .toList()
                ))
                .toList();
    }

    private String shorten(String text) {
        String line = text.strip().replaceAll("\\s+", " ");

        return line.length() <= MAX_TEXT_LENGTH ? line : line.substring(0, MAX_TEXT_LENGTH) + "…";
    }

    // 가장 최근 답변에 나온 영화
    private List<MovieRef> findLastMovies(List<ChatTurn> history) {
        for (int i = history.size() - 1; i >= 0; i--) {
            if (!history.get(i).movies().isEmpty()) {
                return history.get(i).movies();
            }
        }

        return List.of();
    }

    // 최근에 이야기한 순서로 서로 다른 영화
    private List<MovieRef> lastDistinctMovies(List<ChatTurn> history, int count) {
        Set<MovieRef> movies = new LinkedHashSet<>();

        for (int i = history.size() - 1; i >= 0; i--) {
            movies.addAll(history.get(i).movies());
        }

        return movies.stream().limit(count).toList();
    }

    // "다른 거 추천해줘"가 가리키는 이전 추천 조건 (없으면 질문 그대로)
    private String findLastRecommendRequest(String question, List<ChatTurn> history) {
        for (int i = history.size() - 1; i >= 0; i--) {
            String previous = history.get(i).question();

            // "비슷한 영화 추천해줘"였으면 그때 이야기하던 영화 기준으로 다시 추천
            if (SIMILAR_TO_LAST.matcher(previous).find()) {
                List<MovieRef> movies = findLastMovies(history.subList(0, i));

                return movies.isEmpty() ? question : similarRequest(movies.get(0));
            }

            if (!RECOMMEND_AGAIN.matcher(previous).find()
                    && (QuestionAnalyzer.isRecommendation(previous) || QuestionAnalyzer.isDescription(previous))) {
                return previous;
            }
        }

        return question;
    }

    private String similarRequest(MovieRef movie) {
        return movie.title() + " 같은 영화 추천해줘";
    }

    // 대화에 나온 영화 중 제목이 같은 영화 (없으면 null)
    private MovieRef findMentioned(String title, List<ChatTurn> history) {
        for (int i = history.size() - 1; i >= 0; i--) {
            for (MovieRef movie : history.get(i).movies()) {
                if (normalize(movie.title()).equals(normalize(title))) {
                    return movie;
                }
            }
        }

        return null;
    }

    // 직전 목록에서 순서로 가리킨 영화 (없으면 null)
    private MovieRef findByOrder(String question, List<MovieRef> lastMovies) {
        Matcher matcher = ORDER.matcher(question);

        if (lastMovies.size() < 2 || !matcher.find()) {
            return null;
        }

        String order = matcher.group(2);

        if (order == null) {
            return lastMovies.get(lastMovies.size() - 1);   // 마지막
        }

        int index = order.matches("\\d") ? Integer.parseInt(order) - 1 : List.of("첫", "두", "세", "네", "다섯").indexOf(order);

        return index < lastMovies.size() ? lastMovies.get(index) : null;
    }

    // "기생충이랑 비교하면 뭐가 길어?"에서 기생충 (이미 찾은 영화이거나 제목이 아니면 null)
    private MovieRef findComparedMovie(String question, Set<MovieRef> found, List<ChatTurn> history) {
        Matcher matcher = COMPARED_TITLE.matcher(question);

        if (!matcher.find() || NOT_TITLE.matcher(matcher.group(1)).matches()) {
            return null;
        }

        String title = matcher.group(1);

        if (found.stream().anyMatch(movie -> normalize(title).contains(normalize(movie.title())))) {
            return null;
        }

        MovieRef mentioned = findMentioned(title, history);

        return mentioned != null ? mentioned : new MovieRef(title, null);
    }

    private Set<String> mentionedTitles(List<ChatTurn> history) {
        return history.stream()
                .flatMap(turn -> turn.movies().stream())
                .map(MovieRef::title)
                .collect(Collectors.toSet());
    }

    private String normalize(String text) {
        return text.toLowerCase().replaceAll("[\\s\\p{Punct}]+", "");
    }

    // 답변을 다음 질문에서 참고할 대화로 변환
    public static ChatTurn toTurn(String question, MovieAnswer answer) {
        return new ChatTurn(question, answer.summary(), answer.movies().stream()
                .map(movie -> new MovieRef(movie.getTitle(), movie.getReleaseDate()))
                .toList());
    }
}
