package com.setupsworks.marunthagam.common.web;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/**
 * Where Marunthagam may post on behalf of a business: the audit stream (ADM-18) and webhooks (ADM-12). A business supplies the address, so it must not be able to point the server
 * at its own network: https only, and every address the host resolves to must be public (no loopback, private,
 * link-local, carrier-grade NAT, unique-local or multicast). Checked when saved and again before each delivery, since
 * DNS can change. {@code allowInsecure} (local development and tests only) lifts both rules.
 */
public final class PublicUrlGuard {

    private PublicUrlGuard() {
    }

    /** @return null when the address is fine, otherwise a sentence for the person who typed it */
    public static String problem(String url, boolean allowInsecure) {
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (IllegalArgumentException e) {
            return "Enter a full web address, like https://tools.example.com/hooks/meno.";
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(java.util.Locale.ROOT);
        if (uri.getHost() == null || !(scheme.equals("https") || scheme.equals("http"))) {
            return "Enter a full web address, like https://tools.example.com/hooks/meno.";
        }
        if (uri.getUserInfo() != null) {
            return "Leave the user name and password out of the address.";
        }
        if (allowInsecure) {
            return null;
        }
        if (!scheme.equals("https")) {
            return "The address must start with https://.";
        }
        try {
            for (InetAddress a : InetAddress.getAllByName(uri.getHost())) {
                if (!isPublic(a)) {
                    return "That address points inside a private network, which Marunthagam can't reach.";
                }
            }
        } catch (UnknownHostException e) {
            return "Marunthagam can't find that address. Check the spelling.";
        }
        return null;
    }

    static boolean isPublic(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress()
                || a.isMulticastAddress()) {
            return false;
        }
        byte[] b = a.getAddress();
        if (b.length == 4) {
            int first = b[0] & 0xFF;
            int second = b[1] & 0xFF;
            return !(first == 100 && second >= 64 && second <= 127) && first != 0 && first < 240;
        }
        // IPv6 unique-local fc00::/7
        return (b[0] & 0xFE) != 0xFC;
    }
}
