package com.setupsworks.marunthagam.modules.notification.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.setupsworks.marunthagam.modules.notification.api.PushSender;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Push through Expo's push service (docs.expo.dev/push-notifications/sending-notifications, read on 02-01-2027), or nothing. An unknown
 * provider, or {@code expo} without its access token, fails start-up rather than silently dropping messages.
 */
@Service
class ConfiguredPushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(ConfiguredPushSender.class);
    /** The app makes this Android channel before it registers (apps/mobile/src/devices/push.ts). Without it Android shows nothing. */
    private static final String CHANNEL = "alerts";
    private static final String GONE = "DeviceNotRegistered";

    private final boolean enabled;
    private final PushProperties.Expo expo;
    private final JsonMapper json;
    private final HttpClient client;

    ConfiguredPushSender(PushProperties properties, JsonMapper json) {
        String provider = properties.provider().trim().toLowerCase(Locale.ROOT);
        if (!provider.equals("none") && !provider.equals("expo")) {
            throw new IllegalStateException("meno.push.provider must be none or expo (got '" + provider + "')");
        }
        this.enabled = provider.equals("expo");
        this.expo = properties.expo();
        if (enabled && expo.accessToken().isBlank()) {
            throw new IllegalStateException("meno.push.provider=expo needs meno.push.expo.access-token");
        }
        this.json = json;
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(Math.max(1, expo.timeoutSeconds()))).build();
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public List<Result> send(List<Push> pushes) {
        List<Result> results = new ArrayList<>();
        int step = Math.max(1, expo.maxPerCall());
        for (int from = 0; enabled && from < pushes.size(); from += step) {
            List<Push> part = pushes.subList(from, Math.min(pushes.size(), from + step));
            JsonNode tickets = post("/send", part.stream().map(ConfiguredPushSender::message).toList()).path("data");
            for (int i = 0; i < part.size(); i++) {
                results.add(result(tickets.path(i)));
            }
        }
        return results;
    }

    @Override
    public Map<String, Receipt> receipts(Collection<String> tickets) {
        Map<String, Receipt> out = new HashMap<>();
        if (!enabled || tickets.isEmpty()) {
            return out;
        }
        JsonNode receipts = post("/getReceipts", Map.of("ids", List.copyOf(tickets))).path("data");
        for (String ticket : tickets) {
            JsonNode receipt = receipts.path(ticket);
            if (receipt.isObject()) {
                out.put(ticket, ok(receipt) ? Receipt.DELIVERED : gone(receipt) ? Receipt.GONE : Receipt.FAILED);
            }
        }
        return out;
    }

    private static Map<String, Object> message(Push push) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("to", push.token());
        m.put("title", push.title());
        m.put("sound", "default");
        m.put("priority", "high");
        m.put("channelId", CHANNEL);
        m.put("tag", push.group());
        m.put("collapseId", push.group());
        if (push.link() != null) {
            m.put("data", Map.of("link", push.link()));
        }
        return m;
    }

    private static Result result(JsonNode ticket) {
        if (ok(ticket)) {
            return new Result(State.ACCEPTED, ticket.path("id").asString(null));
        }
        return new Result(gone(ticket) ? State.GONE : State.FAILED, null);
    }

    private static boolean ok(JsonNode answer) {
        return "ok".equals(answer.path("status").asString(""));
    }

    /** Any other refusal is about our keys or our message, not about this phone. Only the code is logged: the message holds the token. */
    private static boolean gone(JsonNode answer) {
        String code = answer.path("details").path("error").asString("");
        if (code.equals(GONE)) {
            return true;
        }
        log.warn("push refused by the provider: {}", code.matches("[A-Za-z]{1,60}") ? code : "no code");
        return false;
    }

    private JsonNode post(String path, Object body) {
        String text = json.writeValueAsString(body);
        for (int attempt = 1;; attempt++) {
            String problem;
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(expo.url() + path)).timeout(Duration.ofSeconds(Math.max(1, expo.timeoutSeconds())))
                        .header("Content-Type", "application/json").header("Accept", "application/json").header("Authorization", "Bearer " + expo.accessToken())
                        .POST(HttpRequest.BodyPublishers.ofString(text)).build();
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                if (status / 100 == 2) {
                    return json.readTree(response.body());
                }
                problem = "The push service answered " + status + ".";
                if (status != 429 && status < 500) {
                    throw new IllegalStateException(problem);
                }
            } catch (IOException e) {
                problem = "The push service could not be reached.";
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("The push was interrupted.", e);
            }
            if (attempt >= expo.attempts()) {
                throw new IllegalStateException(problem);
            }
            try {
                Thread.sleep(expo.retryMillis() << (attempt - 1));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("The push was interrupted.", e);
            }
        }
    }
}
