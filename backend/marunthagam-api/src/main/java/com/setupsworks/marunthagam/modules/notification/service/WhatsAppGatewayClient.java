package com.setupsworks.marunthagam.modules.notification.service;

import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppMedia;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Talks to the whatsapp-gateway. Every failure becomes a friendly 502. */
@Component
@EnableConfigurationProperties(WhatsAppGatewayProperties.class)
class WhatsAppGatewayClient {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppGatewayClient.class);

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

    /** Queues one message and returns the id its delivery reports will carry. A document goes with the text as its caption. */
    String send(UUID id, String to, String text, WhatsAppSender.Document document) {
        try {
            if (document != null) {
                try {
                    return post(id, Map.of("to", to, "text", text, "document", Map.of("fileName", document.fileName(),
                            "data", Base64.getEncoder().encodeToString(document.content()))));
                } catch (HttpClientErrorException e) {
                    // A gateway that cannot take the file refused it, so nothing was queued: the words still go.
                    log.warn("The linked-phone service refused a document ({}); sending the text only", e.getStatusCode());
                }
            }
            return post(id, Map.of("to", to, "text", text));
        } catch (RestClientException e) {
            throw unreachable();
        }
    }

    private String post(UUID id, Map<String, Object> message) {
        String answer = http.post().uri(session(id) + "/messages").contentType(MediaType.APPLICATION_JSON)
                .body(message).retrieve().body(String.class);
        return json.readTree(answer).path("messageId").asString("");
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

    private static MarunthagamException unreachable() {
        return new MarunthagamException(HttpStatus.BAD_GATEWAY, "WHATSAPP_GATEWAY_UNREACHABLE",
                "The linked-phone service could not be reached. Try again in a moment.");
    }
}
