package com.asktheclass;

import org.springframework.boot.SpringApplication;

public class TestAskTheClassApplication {

	public static void main(String[] args) {
		SpringApplication.from(AskTheClassApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
