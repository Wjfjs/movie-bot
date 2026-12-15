package com.moviebot.movie_bot.discord;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.moviebot.movie_bot.dto.ChatTurn;

// 디스코드 대화 기억 (채널과 사용자별로 구분)
// 메모리에만 저장하므로 봇을 다시 시작하면 사라짐
@Component
public class ConversationMemory {

    private static final int MAX_TURNS = 4;
    private static final Duration EXPIRE_AFTER = Duration.ofMinutes(30);

    private final Map<String, Conversation> conversations = new ConcurrentHashMap<>();

    private record Conversation(List<ChatTurn> turns, Instant lastUsed) {

        boolean isExpired() {
            return lastUsed.plus(EXPIRE_AFTER).isBefore(Instant.now());
        }
    }

    public List<ChatTurn> get(String key) {
        Conversation conversation = conversations.get(key);

        return conversation == null || conversation.isExpired() ? List.of() : conversation.turns();
    }

    public void add(String key, ChatTurn turn) {
        conversations.values().removeIf(Conversation::isExpired);

        conversations.compute(key, (ignored, conversation) -> {
            List<ChatTurn> turns = new ArrayList<>(conversation == null ? List.of() : conversation.turns());
            turns.add(turn);

            return new Conversation(
                    List.copyOf(turns.subList(Math.max(0, turns.size() - MAX_TURNS), turns.size())),
                    Instant.now()
            );
        });
    }
}
