package com.setupsworks.marunthagam.modules.integrations.api;

import java.util.List;

/** AIA-12: turns text into vectors for meaning search. The provider is configuration; without one, callers search by words. */
public interface EmbeddingClient {

    boolean available();

    String model();

    /** One vector per text, in order. @throws LlmClient.LlmUnavailableException when there is no provider or it fails */
    List<float[]> embed(List<String> texts);
}
