package com.pubble.pubble_server;

import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PubbleServerApplicationTests {

	@Test
	void contextLoads() {
	}

}
