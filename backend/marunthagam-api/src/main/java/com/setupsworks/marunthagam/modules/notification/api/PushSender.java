package com.setupsworks.marunthagam.modules.notification.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Sends a push to phones through a provider. What it says shows on a locked phone and passes through the provider's servers: the caller
 * gives a kind of thing ("An approval is waiting"), never a person, medicine, bill or amount.
 */
public interface PushSender {

    /** False while no provider is set up: nothing is sent, and the app says so. */
    boolean enabled();

    /**
     * @param token   the phone's address at the provider; never logged
     * @param title   the whole text
     * @param group   a newer push of the same group takes the place of the older one on the phone
     * @param link    in-app path, as on the web, that a tap opens; may be null
     */
    record Push(String token, String title, String group, String link) {
    }

    /** ACCEPTED: the provider took it, {@code ticket} asks for its receipt later. GONE: the app is no longer on that phone. */
    enum State { ACCEPTED, GONE, FAILED }

    record Result(State state, String ticket) {
    }

    /** One result per push, in order. Throws when the provider can't be reached or refuses the whole call. */
    List<Result> send(List<Push> pushes);

    /** The receipts that are ready: DELIVERED means handed to Apple or Google. A ticket without one is left out. */
    Map<String, Receipt> receipts(Collection<String> tickets);

    enum Receipt { DELIVERED, GONE, FAILED }
}
