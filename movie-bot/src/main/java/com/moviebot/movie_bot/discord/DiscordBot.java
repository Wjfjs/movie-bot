package com.moviebot.movie_bot.discord;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.stereotype.Component;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.JDABuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import com.moviebot.movie_bot.service.OllamaService;
import com.moviebot.movie_bot.dto.MovieAnswer;
import com.moviebot.movie_bot.service.ConversationService;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import com.moviebot.movie_bot.service.MovieService;

// discord.bot.enabled=false로 실행하면 디스코드 없이 웹만 사용
@Component
@ConditionalOnProperty(name = "discord.bot.enabled", matchIfMissing = true)
public class DiscordBot extends ListenerAdapter {
    private final OllamaService ollamaService;  // 테스트용
    private final MovieService movieService;    // 테스트용
    private final ConversationService conversationService;
    private final ConversationMemory memory;
    private JDA jda;
    private final String token;

    // 답변 생성은 오래 걸리므로 JDA 이벤트 스레드가 아닌 별도 스레드에서 처리
    private final ExecutorService answerExecutor = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "movie-answer");
        thread.setDaemon(true);
        return thread;
    });

    public DiscordBot(@Value("${discord.bot.token}") String token, OllamaService ollamaService, MovieService movieService, ConversationService conversationService, ConversationMemory memory) throws Exception {
        this.ollamaService = ollamaService;
        this.movieService = movieService;
        this.conversationService = conversationService;
        this.memory = memory;
        this.token = token;
    }

    @PostConstruct 
    public void startBot() {
        this.jda = JDABuilder.createDefault(token)
                .addEventListeners(this)
                .build();
        
        System.out.println("[DiscordBot] JDA 시작====================================================");
    }

    @PreDestroy 
    public void stopBot() {
        answerExecutor.shutdownNow();

        if (this.jda != null) {
            this.jda.shutdown();
            System.out.println("[DiscordBot] JDA 종료====================================================");
        }
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        
        // 봇 자신의 메시지 무시
        if (event.getAuthor().isBot()) {
            return;
        }

        String content = event.getMessage().getContentRaw();

        // 봇 멘션 제거
        content = content.replaceAll("<@!?\\d+>", "").trim();

        System.out.println("Discord 메시지 : " + content);
        
        if (content.equals("!안녕")) {
            event.getChannel().sendMessage("안녕하세요! 저는 영화 정보 AI 봇입니다. 🎬").queue();
        }

        if (content.startsWith("!영화")) {
            String question = content.substring(3).trim();

            if (question.isEmpty()) {
                event.getChannel().sendMessage("영화에 대한 질문을 입력해주세요. 예: !영화 인셉션").queue();
                return;
            }

            // TMDB에서 영화 정보 가져오기
            //String movieContext = movieService.createMovieContext(question);    // 테스트용

            // ollama에 질문 시작 -> TMDB에서 가져온 영화 정보 context 전달
            //String answer = ollamaService.generateMovieAnswer(question, movieContext);    // 테스트용
            MessageChannel channel = event.getChannel();
            String conversationKey = channel.getId() + ":" + event.getAuthor().getId();
            answerExecutor.execute(() -> sendAnswer(channel, conversationKey, question));
        }
    
    }

    // 답변을 생성해서 discord에 전송
    void sendAnswer(MessageChannel channel, String conversationKey, String question) {
        try {
            channel.sendTyping().queue();   // "입력 중..." 표시

            MovieAnswer movieAnswer = conversationService.answer(question, memory.get(conversationKey));
            memory.add(conversationKey, ConversationService.toTurn(question, movieAnswer));

            String answer = movieAnswer.text();

            // discord는 빈 메시지를 보낼 수 없음
            if (answer == null || answer.isBlank()) {
                answer = "답변을 생성하지 못했습니다. 다시 질문해주세요.";
            }

            for (String part : splitMessage(answer)) {
                channel.sendMessage(part).queue();
            }
        }
        catch (Exception e) {
            e.printStackTrace();
            channel.sendMessage("답변을 생성하는 중 오류가 발생했습니다. 잠시 후 다시 시도해주세요.").queue();
        }
    }

    // discord 글자 수 제한(2000자)에 맞게 답변 나누기
    // 가능하면 줄바꿈이나 공백에서 나눔
    static List<String> splitMessage(String text) {
        List<String> parts = new ArrayList<>();
        String rest = text.strip();

        while (rest.length() > Message.MAX_CONTENT_LENGTH) {
            int end = rest.lastIndexOf('\n', Message.MAX_CONTENT_LENGTH);

            if (end <= 0) {
                end = rest.lastIndexOf(' ', Message.MAX_CONTENT_LENGTH);
            }

            if (end <= 0) {
                end = Message.MAX_CONTENT_LENGTH;

                // 이모지 중간에서 잘리지 않도록 처리
                if (Character.isHighSurrogate(rest.charAt(end - 1))) {
                    end--;
                }
            }

            parts.add(rest.substring(0, end).stripTrailing());
            rest = rest.substring(end).stripLeading();
        }

        if (!rest.isEmpty()) {
            parts.add(rest);
        }

        return parts;
    }
}
