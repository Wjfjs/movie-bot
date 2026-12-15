package com.moviebot.movie_bot.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.moviebot.movie_bot.dto.MovieAnswer;
import com.moviebot.movie_bot.service.ConversationService;

import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;

class DiscordBotTest {

    private final ConversationService conversationService = mock(ConversationService.class);
    private final ConversationMemory memory = new ConversationMemory();
    private final MessageChannel channel = mock(MessageChannel.class, RETURNS_DEEP_STUBS);

    // 생성자만 호출하므로 실제 디스코드에는 접속하지 않음
    private DiscordBot bot() throws Exception {
        return new DiscordBot("test", null, null, conversationService, memory);
    }

    @Test
    void 짧은_답변은_나누지_않는다() {
        assertEquals(List.of("안녕하세요"), DiscordBot.splitMessage("안녕하세요"));
        assertEquals(1, DiscordBot.splitMessage("가".repeat(2000)).size());
    }

    @Test
    void 긴_답변은_줄바꿈에서_나눈다() {
        String first = "가".repeat(1500);
        String second = "나".repeat(1500);

        assertEquals(List.of(first, second), DiscordBot.splitMessage(first + "\n" + second));
    }

    @Test
    void 공백이_없고_이모지가_있어도_내용을_잃지_않고_나눈다() {
        String text = "가" + "🎬".repeat(2500);
        List<String> parts = DiscordBot.splitMessage(text);

        assertTrue(parts.stream().allMatch(part -> part.length() <= 2000));
        assertTrue(parts.stream().noneMatch(part -> Character.isHighSurrogate(part.charAt(part.length() - 1))));
        assertEquals(text, String.join("", parts));
    }

    @Test
    void 긴_답변은_여러_메시지로_전송한다() throws Exception {
        when(conversationService.answer(eq("질문"), anyList())).thenReturn(MovieAnswer.of("가".repeat(4500), List.of()));

        bot().sendAnswer(channel, "채널:사용자", "질문");

        verify(channel, times(3)).sendMessage(anyString());
    }

    @Test
    void 빈_답변이면_안내_메시지를_보낸다() throws Exception {
        when(conversationService.answer(eq("질문"), anyList())).thenReturn(MovieAnswer.of(" ", List.of()));

        bot().sendAnswer(channel, "채널:사용자", "질문");

        verify(channel).sendMessage(contains("답변을 생성하지 못했습니다"));
    }

    @Test
    void 오류가_나면_안내_메시지를_보낸다() throws Exception {
        when(conversationService.answer(eq("질문"), anyList())).thenThrow(new RuntimeException("DB 오류"));

        bot().sendAnswer(channel, "채널:사용자", "질문");

        verify(channel).sendMessage(contains("오류가 발생했습니다"));
    }

    @Test
    void 답변을_기억해서_같은_사용자의_다음_질문에_전달한다() throws Exception {
        when(conversationService.answer(anyString(), anyList())).thenReturn(MovieAnswer.of("답변", List.of()));

        bot().sendAnswer(channel, "채널:사용자", "인셉션");

        assertEquals("인셉션", memory.get("채널:사용자").get(0).question());
        assertTrue(memory.get("채널:다른 사용자").isEmpty());
    }
}
