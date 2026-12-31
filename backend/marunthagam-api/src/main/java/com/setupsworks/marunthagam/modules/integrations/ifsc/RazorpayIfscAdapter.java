package com.setupsworks.marunthagam.modules.integrations.ifsc;

import java.net.http.HttpClient;
import java.util.Optional;

import com.setupsworks.marunthagam.modules.integrations.api.IfscDirectory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * ifsc.razorpay.com (ADR-0027): {@code GET /{ifsc}} answers HTTP 200 with one flat object ({@code BANK, BRANCH,
 * ADDRESS, CITY, DISTRICT, STATE, IFSC, …}) or HTTP 404 for an unknown code (empty). A timeout, any other HTTP error,
 * an unreadable body or an answer about another IFSC → {@link IfscLookupException}.
 */
class RazorpayIfscAdapter implements IfscDirectory {

    private static final Logger log = LoggerFactory.getLogger(RazorpayIfscAdapter.class);

    private final RestClient http;

    RazorpayIfscAdapter(IfscProviderProperties properties) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(properties.timeout()).build());
        factory.setReadTimeout(properties.timeout());
        this.http = RestClient.builder().baseUrl(properties.baseUrl()).requestFactory(factory).build();
    }

    @Override
    public String source() {
        return "razorpay";
    }

    @Override
    public Optional<BankBranch> branch(String ifsc) {
        Answer answer;
        try {
            answer = http.get()
                    .uri("/{ifsc}", ifsc)
                    .retrieve()
                    .onStatus(status -> status.isError() && status.value() != 404, (req, res) -> {
                        throw new IfscLookupException("Directory answered HTTP " + res.getStatusCode().value());
                    })
                    .body(Answer.class);
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (IfscLookupException e) {
            log.warn("IFSC directory failed: {}", e.getMessage());
            throw e;
        } catch (ResourceAccessException e) {
            log.warn("IFSC directory timed out or unreachable: {}", e.getMessage());
            throw new IfscLookupException("Directory unreachable");
        } catch (RestClientException e) {
            log.warn("IFSC directory returned an unreadable answer: {}", e.getMessage());
            throw new IfscLookupException("Directory answer unreadable");
        }
        if (answer == null || !ifsc.equalsIgnoreCase(answer.IFSC())) {
            log.warn("IFSC directory answered about another code");
            throw new IfscLookupException("Directory answer is not about this IFSC");
        }
        return Optional.of(new BankBranch(answer.BANK(), answer.BRANCH(), answer.ADDRESS(), answer.CITY(),
                answer.DISTRICT(), answer.STATE()));
    }

    // Provider JSON (field names as the provider sends them).
    record Answer(String IFSC, String BANK, String BRANCH, String ADDRESS, String CITY, String DISTRICT,
            String STATE) {
    }
}
