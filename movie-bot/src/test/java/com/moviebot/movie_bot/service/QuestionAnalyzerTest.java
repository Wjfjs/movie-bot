package com.moviebot.movie_bot.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class QuestionAnalyzerTest {

    @ParameterizedTest
    @ValueSource(strings = {"우주 영화 추천해줘", "공포 영화 볼만한 거 있어?", "슬픈 영화 뭐 있어?", "웃긴 한국 영화 추천", "인터스텔라 같은 영화"})
    void 추천_요청을_구분한다(String question) {
        assertTrue(QuestionAnalyzer.isRecommendation(question));
    }

    @ParameterizedTest
    @ValueSource(strings = {"공룡이 나오는 영화", "꿈속에 들어가서 생각을 훔치는 영화", "요리사가 식당을 여는 이야기", "마블 히어로 영화"})
    void 내용을_묘사한_질문을_구분한다(String question) {
        assertTrue(QuestionAnalyzer.isDescription(question));
    }

    @ParameterizedTest
    @ValueSource(strings = {"인셉션", "인셉션 감독 누구야?", "영화 괴물은 어떤 내용이야?", "너의 이름은 영화 줄거리",
            "인셉션은 재밌는 영화야?", "인셉션 영화 알려줘", "겨울왕국 2", "8월의 크리스마스", "살인의 추억 배우 알려줘"})
    void 제목이_있는_질문은_추천이나_묘사로_보지_않는다(String question) {
        assertFalse(QuestionAnalyzer.isRecommendation(question));
        assertFalse(QuestionAnalyzer.isDescription(question));
    }

    @Test
    void 비슷한_영화의_기준_제목을_찾는다() {
        assertEquals("인터스텔라", QuestionAnalyzer.findSimilarTitle("인터스텔라 같은 영화 추천해줘"));
        assertEquals("인셉션", QuestionAnalyzer.findSimilarTitle("영화 인셉션이랑 비슷한 영화"));
        assertEquals("", QuestionAnalyzer.findSimilarTitle("우주 영화 추천해줘"));
    }

    @Test
    void 질문에서_장르를_찾는다() {
        assertEquals(List.of(878), QuestionAnalyzer.findGenres("우주 SF 영화 추천"));
        assertEquals(List.of(27, 35), QuestionAnalyzer.findGenres("웃긴 공포 영화"));
        assertEquals(List.of(), QuestionAnalyzer.findGenres("재밌는 영화 추천해줘"));
    }
}
