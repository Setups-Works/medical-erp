package com.setupsworks.marunthagam.modules.taxation.dto.response;

/** A file to download: the body of the answer, never JSON. */
public record GstFileContent(String filename, String contentType, byte[] bytes) {
}
