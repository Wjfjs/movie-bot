package com.moviebot.movie_bot.service;

import java.text.DecimalFormat;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.moviebot.movie_bot.dto.ChatTurn;

// 영화 정보에서 질문이 묻는 항목만 선택
// 작은 LLM에 모든 정보를 주면 배우를 감독으로 말하는 등 항목을 섞거나 묻지 않은 내용까지 답함
final class MovieContextFilter {

    private static final String TITLE = "영화 제목";

    // MovieService.createMovieContent()에서 사용하는 항목 이름
    private static final List<String> LABELS =
            List.of(TITLE, "개봉일", "평점", "상영 시간", "장르", "감독", "주요 배우", "줄거리", "유사도", "영화 정보", "TMDB ID");

    // 질문에 나오는 말 → 답변에 필요한 항목
    private static final Map<Pattern, List<String>> TOPICS = Map.of(
            Pattern.compile("몇\\s*시간|몇\\s*분|상영|러닝|시간\\s*(은|이|알려)|길어|길이|길지|긴\\s*(편|거|영화)|짧"), List.of("상영 시간"),
            Pattern.compile("감독|만든|만들|연출"), List.of("감독"),
            Pattern.compile("배우|출연|주인공|주연|조연|나와|나오|역할|배역|무슨\\s*역|누가\\s*했|캐스팅"), List.of("주요 배우"),
            Pattern.compile("줄거리|내용|(?<!토이 )스토리|무슨\\s*이야기|어떤\\s*이야기|결말"), List.of("줄거리"),
            Pattern.compile("평점|평가|점수|재밌|재미|볼\\s*만|평이|평은|명작"), List.of("평점", "장르"),
            Pattern.compile("개봉|언제|몇\\s*년|나온\\s*지|옛날|최신"), List.of("개봉일"),
            Pattern.compile("장르"), List.of("장르"),
            Pattern.compile("아이(랑|들|와|가|도)|애들|어린이|부모님|관람|등급|무서워|무섭|잔인"), List.of("장르", "줄거리")
    );

    // 앞 질문과 같은 내용을 다른 영화에 묻는 말. 예: "그럼 기생충은?"
    private static final Pattern SAME_QUESTION = Pattern.compile("^(그럼|그러면)\\s|[은는]\\s*\\?+$");

    private static final Pattern RUNTIME = Pattern.compile("상영 시간: .*?(\\d+)분\\)?\\s*(?:\\n|$)");
    private static final Pattern RATING = Pattern.compile("평점: ([\\d.]+)");
    private static final Pattern RELEASE_YEAR = Pattern.compile("개봉일: (\\d{4})");

    private MovieContextFilter() {
    }

    // 묻는 항목을 알 수 없으면 (예: 영화 제목만 입력) 전체 정보를 그대로 반환
    static String filter(String question, String movieContext, List<ChatTurn> history) {
        Set<String> topics = resolveTopics(question, history);

        if (topics.isEmpty()) {
            return movieContext.replaceAll("(?m)^\\s*" + MovieService.ID_LABEL + ".*\\R", "");
        }

        StringBuilder filtered = new StringBuilder();
        boolean selected = false;
        String lastTitle = "";

        for (String line : movieContext.split("\n")) {
            String text = line.strip();
            String label = LABELS.stream().filter(name -> text.startsWith(name + ":")).findFirst().orElse(null);

            // 항목 이름이 없는 줄은 바로 앞 항목의 내용 (줄거리)
            if (label != null) {
                selected = topics.contains(label) || label.equals(TITLE);

                if (label.equals(TITLE)) {
                    if (text.equals(lastTitle)) {
                        continue;
                    }

                    lastTitle = text;
                    filtered.append("\n");
                }
            }

            if (selected && !text.isEmpty()) {
                filtered.append(formatRating(text)).append("\n");
            }
        }

        return (filtered.toString().strip() + "\n" + compare(movieContext, topics)).strip();
    }

    // 예: "평점: 8.373" → "평점: 8.37점 (10점 만점)"
    private static String formatRating(String line) {
        Matcher matcher = RATING.matcher(line);

        return matcher.matches()
                ? "평점: " + formatNumber(Double.parseDouble(matcher.group(1))) + "점 (10점 만점)"
                : line;
    }

    static String formatNumber(double value) {
        return new DecimalFormat("0.##").format(value);
    }

    // 질문이 묻는 항목 (알 수 없으면 빈 목록)
    static Set<String> resolveTopics(String question, List<ChatTurn> history) {
        Set<String> topics = findTopics(question);

        // 예: "인셉션 몇 시간이야?" 다음에 "그럼 기생충은?"
        if (topics.isEmpty() && !history.isEmpty() && SAME_QUESTION.matcher(question.strip()).find()) {
            return findTopics(history.get(history.size() - 1).question());
        }

        return topics;
    }

    // 질문에서 무엇을 묻는지 알 수 있는지
    static boolean hasTopic(String question) {
        return !findTopics(question).isEmpty();
    }

    // 작은 LLM은 숫자 크기를 자주 잘못 비교하므로 순서를 미리 계산
    static String compare(String movieContext, Set<String> topics) {
        StringBuilder result = new StringBuilder();

        if (topics.contains("상영 시간")) {
            result.append(sortMovies(movieContext, RUNTIME, "상영 시간이 긴 순서", "분", true));
        }

        if (topics.contains("평점")) {
            result.append(sortMovies(movieContext, RATING, "평점이 높은 순서", "점", true));
        }

        if (topics.contains("개봉일")) {
            result.append(sortMovies(movieContext, RELEASE_YEAR, "먼저 개봉한 순서", "년", false));
        }

        return result.toString();
    }

    private static String sortMovies(String movieContext, Pattern pattern, String name, String unit, boolean descending) {
        Map<String, Double> values = new LinkedHashMap<>();

        // 영화별로 나눠 제목과 값을 찾음
        for (String movie : movieContext.split("(?m)^\\s*" + TITLE + ": ")) {
            Matcher matcher = pattern.matcher(movie);

            if (matcher.find()) {
                values.put(movie.lines().findFirst().orElse("").strip(), Double.parseDouble(matcher.group(1)));
            }
        }

        if (values.size() < 2) {
            return "";
        }

        Comparator<Map.Entry<String, Double>> order = Map.Entry.comparingByValue();

        return "비교 결과 - " + name + ": " + values.entrySet().stream()
                .sorted(descending ? order.reversed() : order)
                .map(entry -> entry.getKey() + "(" + formatNumber(entry.getValue()) + unit + ")")
                .collect(Collectors.joining(" > ")) + "\n";
    }

    private static Set<String> findTopics(String question) {
        Set<String> topics = new LinkedHashSet<>();

        TOPICS.forEach((pattern, labels) -> {
            if (pattern.matcher(question).find()) {
                topics.addAll(labels);
            }
        });

        return topics;
    }
}
