package com.moviebot.movie_bot;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// 테스트할 때 실제 디스코드 봇이 실행되지 않도록 설정
@SpringBootTest(properties = "discord.bot.enabled=false")
class MovieBotApplicationTests {

	@Test
	void contextLoads() {
	}

}
