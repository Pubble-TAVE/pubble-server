package com.pubble.pubble_server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.TimeZone;

@SpringBootApplication
public class PubbleServerApplication {

	public static void main(String[] args) {
		// 서버 OS 시간대(EC2는 UTC)와 관계없이 앱 기준 시간을 KST로 고정
		TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"));
		SpringApplication.run(PubbleServerApplication.class, args);
	}

}
