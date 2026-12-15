package com.moviebot.movie_bot.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.moviebot.movie_bot.dto.ChatTurn;

// 상영 시간, 감독, 개봉일, 평점처럼 답이 정해진 질문은 저장된 값으로 직접 답변
// 작은 LLM은 간단한 질문에도 없는 줄거리나 인물을 지어내서 덧붙이는 경우가 있음
final class MovieFactAnswer {

    // 값만으로 답할 수 없는 질문은 LLM이 답변. 예: "감독이 만든 다른 영화는?"
    private static final Pattern NEEDS_LLM = Pattern.compile("다른|왜|어떻게|말고|유명|촬영|넘|이상|이하|안\\s*(돼|되)|맞아|맞지|아니야");

    // 영화 정보에 저장하지 않는 내용. 예: "감독이 상 받았어?", "관객 수 알려줘"
    private static final Pattern UNSUPPORTED = Pattern.compile(
            "수상|상\\s*(을|도)?\\s*(받|탔|탄)|오스카|아카데미|관객|흥행|제작비|촬영|속편|후속|쿠키|OST|ost|주제가|원작|넷플릭스|어디서\\s*(봐|볼)"
    );

    private static final String UNKNOWN = "정보 없음";

    private MovieFactAnswer() {
    }

    // 영화 정보에 저장하지 않는 내용을 묻는지
    static boolean isUnsupported(String question) {
        return UNSUPPORTED.matcher(question).find();
    }

    // 직접 답할 수 없는 질문이면 빈 값
    static Optional<String> answer(String question, String movieContext, List<ChatTurn> history) {
        Set<String> topics = MovieContextFilter.resolveTopics(question, history);
        Map<String, String> movie = readSingleMovie(movieContext);

        // 영화 정보에 없는 내용은 LLM이 지어내므로 모른다고 답변
        Matcher unsupported = UNSUPPORTED.matcher(question);

        if (movie != null && unsupported.find() && !movieContext.contains(unsupported.group().strip())) {
            return Optional.of(AnswerGuard.UNKNOWN + " 감독, 배우, 줄거리, 상영 시간, 평점은 알려드릴 수 있어요!");
        }

        if (movie != null && topics.equals(Set.of("감독")) && NEEDS_LLM.matcher(question).find()) {
            return known(movie, "감독").map(value -> movie.get("영화 제목") + topicParticle(movie.get("영화 제목"))
                    + " " + value + " 감독이 만들었어요. 그 이상의 정보는 제가 가지고 있지 않아요.");
        }

        if (topics.isEmpty() || NEEDS_LLM.matcher(question).find()) {
            return Optional.empty();
        }

        if (movie == null) {
            return compareMovies(movieContext, topics);
        }

        String title = movie.get("영화 제목");

        if (topics.equals(Set.of("상영 시간"))) {
            return known(movie, "상영 시간").map(value -> runtimeAnswer(title, value));
        }

        if (topics.equals(Set.of("감독"))) {
            return known(movie, "감독").map(value ->
                    title + topicParticle(title) + " " + value + " 감독이 만들었어요.");
        }

        if (topics.equals(Set.of("개봉일"))) {
            return known(movie, "개봉일")
                    .filter(value -> value.matches("\\d{4}-\\d{2}-\\d{2}"))
                    .map(value -> "%s%s %d년 %d월 %d일에 개봉했어요.".formatted(
                            title, topicParticle(title),
                            Integer.parseInt(value.substring(0, 4)),
                            Integer.parseInt(value.substring(5, 7)),
                            Integer.parseInt(value.substring(8))));
        }

        if (topics.equals(Set.of("평점", "장르"))) {
            return known(movie, "평점").map(value -> ratingAnswer(title, value, movie.get("장르")));
        }

        return Optional.empty();
    }

    // 예: "상영 시간이 긴 순서는 인셉션(148분), 기생충(131분)이에요."
    private static Optional<String> compareMovies(String movieContext, Set<String> topics) {
        // 내용이 비슷해서 검색된 영화들이면 비교하는 질문이 아님
        if (movieContext.contains("유사도:") || topics.contains("감독") || topics.contains("주요 배우") || topics.contains("줄거리")) {
            return Optional.empty();
        }

        String answer = MovieContextFilter.compare(movieContext, topics).lines()
                .map(line -> line.replace("비교 결과 - ", "").replaceFirst(": ", "는 ").replace(" > ", ", ") + "이에요.")
                .collect(Collectors.joining(" "));

        return Optional.of(answer).filter(text -> !text.isBlank());
    }

    // value 예: "2시간 28분 (148분)"
    private static String runtimeAnswer(String title, String value) {
        int minutes = Integer.parseInt(value.replaceFirst("^.*?(\\d+)분\\)?$", "$1"));
        String time = value.replaceFirst("\\s*\\(.*\\)$", "");
        String answer = title + topicParticle(title) + " " + time + (time.endsWith("간") || time.endsWith("분") ? "이에요." : "예요.");

        if (minutes >= 140) {
            return answer + " 꽤 긴 편이니 여유 있을 때 보시는 게 좋아요!";
        }

        if (minutes <= 100) {
            return answer + " 길지 않아서 가볍게 보기 좋아요!";
        }

        return answer;
    }

    private static String ratingAnswer(String title, String value, String genres) {
        double rating = Double.parseDouble(value);
        String level = rating >= 7.5 ? "높은 편이에요" : rating >= 6 ? "무난한 편이에요" : "조금 낮은 편이에요";

        String answer = "%s%s TMDB 평점이 10점 만점에 %s점으로 %s.".formatted(
                title, topicParticle(title), MovieContextFilter.formatNumber(rating), level);

        return genres == null || genres.isBlank()
                ? answer
                : answer + " " + genres + " 장르를 좋아하시면 잘 맞을 거예요!";
    }

    private static Optional<String> known(Map<String, String> movie, String label) {
        return Optional.ofNullable(movie.get(label)).filter(value -> !value.isBlank() && !value.equals(UNKNOWN));
    }

    // "항목: 값" 형식의 줄을 읽음 (영화가 여러 편이면 null)
    private static Map<String, String> readSingleMovie(String movieContext) {
        Map<String, String> values = new HashMap<>();

        for (String line : movieContext.split("\n")) {
            String text = line.strip();

            // 줄거리 안의 글은 읽지 않음
            if (text.startsWith("줄거리:")) {
                values.put("줄거리", "");
                continue;
            }

            int colon = text.indexOf(": ");

            if (colon < 0) {
                continue;
            }

            String label = text.substring(0, colon);
            String value = text.substring(colon + 2).strip();

            if (label.equals("영화 제목") && values.containsKey(label) && !values.get(label).equals(value)) {
                return null;
            }

            values.putIfAbsent(label, value);
        }

        return values.containsKey("영화 제목") ? values : null;
    }

    // 받침이 있으면 "은", 없으면 "는" (한글이 아니면 "은(는)")
    private static String topicParticle(String title) {
        char last = title.charAt(title.length() - 1);

        if (last < '가' || last > '힣') {
            return "은(는)";
        }

        return (last - '가') % 28 == 0 ? "는" : "은";
    }
}
