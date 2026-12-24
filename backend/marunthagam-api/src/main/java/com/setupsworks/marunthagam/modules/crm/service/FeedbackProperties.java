package com.setupsworks.marunthagam.modules.crm.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** ENG-02. {@code linkBase} is the public page the token is appended to. */
@ConfigurationProperties("meno.crm.feedback")
public record FeedbackProperties(@DefaultValue("http://localhost:3000/feedback/?t=") String linkBase) {
}
