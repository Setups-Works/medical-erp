package com.setupsworks.marunthagam.modules.accounting.service;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

/** The few Zoho Books v3 calls the sync needs. The data centre addresses are configuration (India by default). */
@Component
class ZohoBooksClient {

    record Line(String accountId, String side, String amount) {
    }

    private final RestClient accounts;
    private final RestClient api;

    ZohoBooksClient(@Value("${meno.zoho.accounts-url:https://accounts.zoho.in}") String accountsUrl,
            @Value("${meno.zoho.api-url:https://www.zohoapis.in/books/v3}") String apiUrl) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(20));
        this.accounts = RestClient.builder().baseUrl(accountsUrl).requestFactory(factory).build();
        this.api = RestClient.builder().baseUrl(apiUrl).requestFactory(factory).build();
    }

    String accessToken(String clientId, String clientSecret, String refreshToken) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "refresh_token");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("refresh_token", refreshToken);
        Map<?, ?> body = accounts.post().uri("/oauth/v2/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(Map.class);
        Object token = body == null ? null : body.get("access_token");
        if (token == null) {
            throw new IllegalStateException("Zoho did not accept the sign-in details.");
        }
        return token.toString();
    }

    /** Account name (lower case) to id. */
    Map<String, String> chart(String token, String organisation) {
        Map<String, String> out = new HashMap<>();
        for (int page = 1; page <= 25; page++) {
            int at = page;
            Map<?, ?> body = api.get().uri(u -> u.path("/chartofaccounts").queryParam("organization_id", organisation)
                    .queryParam("page", at).build()).header("Authorization", "Zoho-oauthtoken " + token).retrieve()
                    .body(Map.class);
            if (body == null || !(body.get("chartofaccounts") instanceof List<?> rows)) {
                break;
            }
            rows.forEach(r -> {
                Map<?, ?> row = (Map<?, ?>) r;
                out.put(String.valueOf(row.get("account_name")).toLowerCase(java.util.Locale.ROOT),
                        String.valueOf(row.get("account_id")));
            });
            if (!(body.get("page_context") instanceof Map<?, ?> context)
                    || !Boolean.TRUE.equals(context.get("has_more_page"))) {
                break;
            }
        }
        return out;
    }

    String createAccount(String token, String organisation, String name, String type) {
        Map<?, ?> body = post(token, organisation, "/chartofaccounts",
                Map.of("account_name", name, "account_type", type));
        return String.valueOf(((Map<?, ?>) body.get("chart_of_account")).get("account_id"));
    }

    String createJournal(String token, String organisation, String date, String reference, String notes,
            List<Line> lines) {
        Map<?, ?> body = post(token, organisation, "/journals",
                Map.of("journal_date", date, "reference_number", reference, "notes", notes, "line_items",
                        lines.stream().map(l -> Map.of("account_id", l.accountId(), "debit_or_credit", l.side(),
                                "amount", l.amount())).toList()));
        return String.valueOf(((Map<?, ?>) body.get("journal")).get("journal_id"));
    }

    private Map<?, ?> post(String token, String organisation, String path, Map<String, Object> payload) {
        Map<?, ?> body = api.post().uri(u -> u.path(path).queryParam("organization_id", organisation).build())
                .header("Authorization", "Zoho-oauthtoken " + token).contentType(MediaType.APPLICATION_JSON)
                .body(payload).retrieve().body(Map.class);
        if (body == null) {
            throw new IllegalStateException("Zoho sent no answer.");
        }
        return body;
    }
}
