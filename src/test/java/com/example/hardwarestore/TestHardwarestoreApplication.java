package com.example.hardwarestore;

import org.springframework.boot.SpringApplication;

public class TestHardwarestoreApplication {

	public static void main(String[] args) {
		SpringApplication.from(HardwarestoreApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
