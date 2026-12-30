package com.setupsworks.marunthagam.support;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.sun.net.httpserver.HttpServer;

/** A stand-in for a business's GST provider on localhost: answers what the test sets and keeps what it was sent. */
public final class FakeGsp implements AutoCloseable {

    private final HttpServer server;
    private volatile int status = 200;
    private volatile String answer = "{}";
    public final List<String> bodies = new ArrayList<>();
    public final List<String> keys = new ArrayList<>();
    public final List<java.util.Map<String, List<String>>> headers = new ArrayList<>();

    public FakeGsp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            headers.add(java.util.Map.copyOf(exchange.getRequestHeaders()));
            keys.add(exchange.getRequestHeaders().getFirst("X-Api-Key"));
            byte[] out = answer.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        server.start();
    }

    public String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    public void answer(int status, String body) {
        this.status = status;
        this.answer = body;
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
