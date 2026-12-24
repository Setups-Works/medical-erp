package com.setupsworks.marunthagam.modules.channels.service;

/** Who ordered and what they wrote. Sealed at rest; never logged. */
public record Details(String name, String phone, String address, String note) {
}
