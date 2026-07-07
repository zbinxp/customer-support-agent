package com.example.agentbackend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class AgentBackendDemoApplication {

	public static void main(String[] args) {
		SpringApplication.run(AgentBackendDemoApplication.class, args);
	}

}
