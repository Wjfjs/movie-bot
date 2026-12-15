package com.moviebot.movie_bot.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.moviebot.movie_bot.dto.ChatRequest;
import com.moviebot.movie_bot.dto.ChatResponse;
import com.moviebot.movie_bot.service.ChatService;

// 웹 채팅 화면(static/index.html)에서 사용하는 API
@RestController
public class ChatController {
    private static final int MAX_MESSAGE_LENGTH = 500;

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping("/api/chat")
    public ChatResponse chat(@RequestBody ChatRequest request) {
        String message = request.message();

        if (message == null || message.isBlank() || message.length() > MAX_MESSAGE_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "질문은 1~500자로 입력해주세요.");
        }

        return chatService.chat(message.strip(), request.lastMovie());
    }
}
