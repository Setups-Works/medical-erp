package com.setupsworks.marunthagam;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class MarunthagamApplication {

    public static void main(String[] args) {
        SpringApplication.run(MarunthagamApplication.class, args);
    }
}
