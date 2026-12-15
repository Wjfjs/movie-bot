package com.moviebot.movie_bot.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.moviebot.movie_bot.dto.ChatTurn;

class MovieContextFilterTest {

    private static final String CONTEXT = """
            영화 제목: 인셉션
            개봉일: 2010-07-21
            평점: 8.4
            상영 시간: 2시간 28분 (148분)
            장르: SF
            감독: 크리스토퍼 놀란
            주요 배우: 레오나르도 디카프리오 - Dom 역
            줄거리:
            첫째 줄
            둘째 줄

            """;

    private String filter(String question) {
        return MovieContextFilter.filter(question, CONTEXT, List.of());
    }

    @Test
    void 질문이_묻는_항목만_남긴다() {
        assertEquals("영화 제목: 인셉션\n감독: 크리스토퍼 놀란", filter("감독은 누구야?"));
        assertEquals("영화 제목: 인셉션\n상영 시간: 2시간 28분 (148분)", filter("인셉션 몇시간 짜리 영화야?"));
        assertEquals("영화 제목: 인셉션\n줄거리:\n첫째 줄\n둘째 줄", filter("무슨 내용인데?"));
    }

    @Test
    void 제목만_입력하면_전체_정보를_사용한다() {
        assertEquals(CONTEXT, filter("인셉션"));
    }

    @Test
    void 여러_영화는_비교한_순서를_함께_알려준다() {
        String context = "영화 제목: 인셉션\n평점: 8.373\n영화 제목: 기생충\n평점: 8.489\n";

        assertEquals("비교 결과 - 평점이 높은 순서: 기생충(8.49점) > 인셉션(8.37점)",
                MovieContextFilter.filter("뭐가 평점 높아?", context, List.of()).lines().reduce((a, b) -> b).orElse(""));
    }

    @Test
    void 그럼_OO은_하고_물으면_앞_질문의_항목을_사용한다() {
        List<ChatTurn> history = List.of(new ChatTurn("기생충 몇 시간이야?", "2시간 11분이에요.", List.of()));

        assertEquals("영화 제목: 인셉션\n상영 시간: 2시간 28분 (148분)",
                MovieContextFilter.filter("그럼 인셉션은?", CONTEXT, history));
    }
}
