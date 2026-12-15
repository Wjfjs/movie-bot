package com.moviebot.movie_bot.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.moviebot.movie_bot.dto.ChatTurn;
import com.moviebot.movie_bot.dto.ChatTurn.MovieRef;
import com.moviebot.movie_bot.dto.QuestionIntent;
import com.moviebot.movie_bot.dto.QuestionIntent.Type;

class ConversationServiceTest {

    private static final MovieRef INCEPTION = new MovieRef("인셉션", "2010-07-21");
    private static final MovieRef PARASITE = new MovieRef("기생충", "2019-05-30");
    private static final List<ChatTurn> INCEPTION_TALK = List.of(turn("인셉션 몇 시간이야?", INCEPTION));

    private final RagService ragService = mock(RagService.class);
    private final OllamaService ollamaService = mock(OllamaService.class);
    private final FilmographyService filmographyService = mock(FilmographyService.class);
    private final ConversationService service = new ConversationService(ragService, ollamaService, filmographyService);

    private static ChatTurn turn(String question, MovieRef... movies) {
        return new ChatTurn(question, "답변", List.of(movies));
    }

    private void intent(Type type, String... movies) {
        when(ollamaService.analyzeQuestion(anyString(), anyList())).thenReturn(new QuestionIntent(type, List.of(movies)));
    }

    @Test
    void 제목이_없는_질문은_대화에_나온_영화로_답한다() {
        intent(Type.MOVIE, "인셉션");

        service.answer("감독은 누구야?", INCEPTION_TALK);

        verify(ragService).answerAbout("감독은 누구야?", List.of(INCEPTION), INCEPTION_TALK);
    }

    @Test
    void 대화와_질문에_없는_영화를_지어내면_직전_영화로_답한다() {
        intent(Type.MOVIE, "타이타닉");

        service.answer("얼마나 길어?", INCEPTION_TALK);

        verify(ragService).answerAbout(anyString(), eq(List.of(INCEPTION)), anyList());
    }

    @Test
    void 질문에_새로운_영화가_나오면_그_영화를_검색한다() {
        intent(Type.MOVIE, "기생충");

        service.answer("그럼 기생충은?", INCEPTION_TALK);

        verify(ragService).answer("그럼 기생충은?", INCEPTION_TALK);
    }

    @Test
    void 비교하는_질문은_직전_영화도_함께_찾는다() {
        intent(Type.MOVIE, "기생충");

        service.answer("기생충이랑 뭐가 더 길어?", INCEPTION_TALK);

        verify(ragService).answerAbout(anyString(), eq(List.of(new MovieRef("기생충", null), INCEPTION)), anyList());
    }

    @Test
    void 둘_중에는_최근_영화_두_편을_비교한다() {
        intent(Type.MOVIE, "기생충");

        service.answer("둘 중에 뭐가 더 평점 높아?", List.of(turn("인셉션", INCEPTION), turn("기생충", PARASITE)));

        verify(ragService).answerAbout(anyString(), eq(List.of(PARASITE, INCEPTION)), anyList());
    }

    @Test
    void LLM이_비교할_영화를_빠뜨려도_질문에서_찾는다() {
        intent(Type.MOVIE, "인셉션");

        service.answer("기생충이랑 비교하면 뭐가 평점 높아?", INCEPTION_TALK);

        verify(ragService).answerAbout(anyString(), eq(List.of(INCEPTION, new MovieRef("기생충", null))), anyList());
    }

    @Test
    void 추천_요청으로_잘못_판단한_질문은_이야기하던_영화로_답한다() {
        intent(Type.RECOMMEND, "인셉션");

        service.answer("아이랑 같이 봐도 돼?", INCEPTION_TALK);

        verify(ragService).answerAbout(anyString(), eq(List.of(INCEPTION)), anyList());
    }

    @Test
    void 제목만_이어서_물으면_LLM_판단과_달라도_그_영화로_답한다() {
        intent(Type.CHAT);

        service.answer("그럼 기생충은?", INCEPTION_TALK);

        verify(ragService).answer("그럼 기생충은?", INCEPTION_TALK);
    }

    @Test
    void 순서로_가리킨_영화는_제목으로_바꿔_질문한다() {
        intent(Type.MOVIE, "인셉션");   // LLM이 순서를 잘못 세어도

        service.answer("두 번째 영화 감독 누구야?", List.of(turn("영화 추천해줘", INCEPTION, PARASITE)));

        verify(ragService).answerAbout(eq("기생충 감독 누구야?"), eq(List.of(PARASITE)), anyList());
    }

    @Test
    void 다른_영화도_만들었는지_물으면_그_영화를_확인한다() {
        service.answer("올드보이도 만들었어?", INCEPTION_TALK);

        verify(ragService).answer("올드보이도 만들었어?", INCEPTION_TALK);
    }

    @Test
    void 저장하지_않는_내용을_영화_제목으로_보지_않는다() {
        intent(Type.MOVIE, "인셉션");

        service.answer("관객 수는?", INCEPTION_TALK);

        verify(ragService).answerAbout("관객 수는?", List.of(INCEPTION), INCEPTION_TALK);
    }

    @Test
    void 비슷한_영화는_직전_영화를_기준으로_추천한다() {
        service.answer("비슷한 영화 추천해줘", INCEPTION_TALK);

        verify(ragService).recommend("인셉션 같은 영화 추천해줘", Set.of("인셉션"));
    }

    @Test
    void 다른_거_추천은_이전_조건으로_이미_나온_영화를_빼고_추천한다() {
        service.answer("다른 거 추천해줘", List.of(turn("공포 영화 추천해줘", PARASITE)));

        verify(ragService).recommend("공포 영화 추천해줘", Set.of("기생충"));
    }

    @Test
    void 새로운_추천_요청에는_이전_영화를_섞지_않는다() {
        service.answer("공포 영화 추천해줘", INCEPTION_TALK);

        verify(ragService).recommend("공포 영화 추천해줘", Set.of("인셉션"));
        verify(ollamaService, never()).analyzeQuestion(any(), any());
    }

    @Test
    void 인사에는_영화를_검색하지_않고_답한다() {
        intent(Type.CHAT);
        when(ollamaService.generateChatAnswer("고마워", INCEPTION_TALK)).thenReturn("천만에요!");

        assertEquals("천만에요!", service.answer("고마워", INCEPTION_TALK).text());
    }
}
