package com.setupsworks.meno.modules.notification.service;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.notification.api.WhatsAppMedia;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Talks to the whatsapp-gateway. Every failure becomes a friendly 502. */
@Component
@EnableConfigurationProperties(WhatsAppGatewayProperties.class)
class WhatsAppGatewayClient {

    record Session(String state, String qr, String phone) {
    }

    private final WhatsAppGatewayProperties properties;
    private final JsonMapper json;
    private final RestClient http;

    WhatsAppGatewayClient(WhatsAppGatewayProperties properties, JsonMapper json) {
        this.properties = properties;
        this.json = json;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(15));
        this.http = RestClient.builder().requestFactory(factory)
                .defaultHeader("Authorization", "Bearer " + properties.secret()).build();
    }

    Session start(UUID id) {
        return session(() -> http.post().uri(session(id)).retrieve().body(String.class));
    }

    Session status(UUID id) {
        return session(() -> http.get().uri(session(id)).retrieve().body(String.class));
    }

    void logout(UUID id) {
        session(() -> http.delete().uri(session(id)).retrieve().body(String.class));
    }

    /** Queues one text and returns the id its delivery reports will carry. */
    String send(UUID id, String to, String text) {
        try {
            String answer = http.post().uri(session(id) + "/messages").contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("to", to, "text", text)).retrieve().body(String.class);
            return json.readTree(answer).path("messageId").asString("");
        } catch (RestClientException e) {
            throw unreachable();
        }
    }

    WhatsAppMedia.Media media(UUID id, String messageId, long maxBytes) {
        try {
            ResponseEntity<byte[]> answer = http.get().uri(session(id) + "/media/{m}?maxBytes={b}", messageId, maxBytes)
                    .retrieve().toEntity(byte[].class);
            byte[] bytes = answer.getBody();
            if (bytes == null || bytes.length > maxBytes) {
                throw unreachable();
            }
            MediaType type = answer.getHeaders().getContentType();
            return new WhatsAppMedia.Media(type == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE : type.toString(), bytes);
        } catch (RestClientException e) {
            throw unreachable();
        }
    }

    private String session(UUID id) {
        return properties.url().replaceAll("/+$", "") + "/sessions/" + id;
    }

    private Session session(java.util.function.Supplier<String> call) {
        try {
            JsonNode n = json.readTree(call.get());
            return new Session(n.path("state").asString("DISCONNECTED"), n.path("qr").asString(null),
                    n.path("phone").asString(null));
        } catch (RestClientException e) {
            throw unreachable();
        }
    }

    private static MenoException unreachable() {
        return new MenoException(HttpStatus.BAD_GATEWAY, "WHATSAPP_GATEWAY_UNREACHABLE",
                "The linked-phone service could not be reached. Try again in a moment.");
    }
}
