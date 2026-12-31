package com.setupsworks.marunthagam.modules.catalog.dto.response;

/** One photo's bytes: the body of the answer, never JSON. */
public record ItemImageContent(String contentType, byte[] bytes) {
}
