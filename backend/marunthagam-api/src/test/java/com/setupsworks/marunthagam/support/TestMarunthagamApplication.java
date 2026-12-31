package com.setupsworks.marunthagam.support;

import com.setupsworks.marunthagam.MarunthagamApplication;

import org.springframework.boot.SpringApplication;

/** Runs the app against a throw-away PostgreSQL container: {@code ./mvnw spring-boot:test-run}. */
public class TestMarunthagamApplication {

    public static void main(String[] args) {
        SpringApplication.from(MarunthagamApplication::main).with(TestcontainersConfiguration.class).run(args);
    }
}
