package com.moviebot.movie_bot.service;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

// LLM 답변에서 근거 없는 작품 이름이 들어간 문장을 제거
final class AnswerGuard {

    static final String UNKNOWN = "그 내용은 제가 가진 정보에 없어서 정확히 알려드리기 어려워요.";

    // 따옴표나 괄호로 묶은 이름. 예: ‘올드보이’, <올드보이>
    private static final Pattern QUOTED = Pattern.compile(
            "[‘'“\"<《〈「『]([^‘’'“”\"<>《》〈〉「」『』\\n]{2,40})[’'”\">》〉」』]"
    );

    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?…])\\s+");

    private AnswerGuard() {
    }

    // sources: 답변의 근거로 준 글 (영화 정보, 질문)
    static String removeUnsupported(String answer, String... sources) {
        String source = normalize(String.join(" ", sources));
        List<String> sentences = SENTENCE_END.splitAsStream(answer).toList();

        List<String> supported = sentences.stream()
                .filter(sentence -> quotedNames(sentence).allMatch(name -> source.contains(normalize(name))))
                .toList();

        if (supported.size() == sentences.size()) {
            return answer;
        }

        System.out.println("[답변 확인] 근거 없는 문장 제거: " + answer);

        String result = supported.stream().collect(Collectors.joining(" ")).strip();

        return result.isEmpty() ? UNKNOWN : result;
    }

    private static Stream<String> quotedNames(String sentence) {
        Matcher matcher = QUOTED.matcher(sentence);

        return matcher.results().map(result -> result.group(1));
    }

    private static String normalize(String text) {
        return text.toLowerCase().replaceAll("[\\s\\p{Punct}]+", "");
    }
}
