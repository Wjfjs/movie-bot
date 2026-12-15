package com.moviebot.movie_bot.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.moviebot.movie_bot.dto.ChatTurn;

class MovieFactAnswerTest {

    private static final String INCEPTION = """
            영화 제목: 인셉션
            개봉일: 2010-07-21
            평점: 8.373
            상영 시간: 2시간 28분 (148분)
            장르: 액션, SF
            감독: 크리스토퍼 놀란
            줄거리:
            감독: 줄거리 안의 글

            """;

    private String answer(String question) {
        return MovieFactAnswer.answer(question, INCEPTION, List.of()).orElse("LLM");
    }

    @Test
    void 답이_정해진_질문은_저장된_값으로_답한다() {
        assertEquals("인셉션은 2시간 28분이에요. 꽤 긴 편이니 여유 있을 때 보시는 게 좋아요!", answer("인셉션 몇시간 짜리 영화야?"));
        assertEquals("인셉션은 크리스토퍼 놀란 감독이 만들었어요.", answer("감독은 누구야?"));
        assertEquals("인셉션은 2010년 7월 21일에 개봉했어요.", answer("언제 개봉했어?"));
        assertEquals("인셉션은 TMDB 평점이 10점 만점에 8.37점으로 높은 편이에요. 액션, SF 장르를 좋아하시면 잘 맞을 거예요!",
                answer("재밌어?"));
    }

    @Test
    void 설명이_필요한_질문은_LLM이_답한다() {
        assertEquals("LLM", answer("인셉션"));
        assertEquals("LLM", answer("무슨 내용이야?"));
        assertEquals("LLM", answer("감독이랑 배우 알려줘"));
    }

    @Test
    void 저장하지_않는_내용은_모른다고_답한다() {
        assertEquals(true, answer("감독이 상 받았어?").startsWith(AnswerGuard.UNKNOWN));
        assertEquals(true, answer("관객 수 알려줘").startsWith(AnswerGuard.UNKNOWN));
        assertEquals("인셉션은 크리스토퍼 놀란 감독이 만들었어요. 그 이상의 정보는 제가 가지고 있지 않아요.",
                answer("감독이 유명해?"));
    }

    @Test
    void 근거_없는_작품_이름이_들어간_문장은_지운다() {
        assertEquals("매트릭스는 1999년에 개봉했어요.", AnswerGuard.removeUnsupported(
                "매트릭스는 1999년에 개봉했어요. 감독은 ‘올드보이’도 만들었어요!", "영화 제목: 매트릭스"));
        assertEquals(AnswerGuard.UNKNOWN, AnswerGuard.removeUnsupported("<올드보이>를 만들었어요.", "영화 제목: 매트릭스"));
        assertEquals("‘매트릭스’예요.", AnswerGuard.removeUnsupported("‘매트릭스’예요.", "영화 제목: 매트릭스"));
    }

    @Test
    void 여러_영화는_순서를_계산해_비교한다() {
        String context = INCEPTION + "영화 제목: 기생충\n상영 시간: 2시간 11분 (131분)\n";

        assertEquals("상영 시간이 긴 순서는 인셉션(148분), 기생충(131분)이에요.",
                MovieFactAnswer.answer("뭐가 더 길어?", context, List.of()).orElse("LLM"));
    }

    @Test
    void 그럼_OO은_하고_물으면_앞_질문에_이어서_답한다() {
        List<ChatTurn> history = List.of(new ChatTurn("기생충 감독 누구야?", "봉준호 감독이에요.", List.of()));

        assertEquals("인셉션은 크리스토퍼 놀란 감독이 만들었어요.",
                MovieFactAnswer.answer("그럼 인셉션은?", INCEPTION, history).orElse("LLM"));
    }
}
