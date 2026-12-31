package com.setupsworks.marunthagam.modules.files.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

/** The clamd INSTREAM exchange against a stand-in daemon. */
class VirusScannerTest {

    private static int daemon(String reply, boolean[] sawEnd) throws IOException {
        ServerSocket server = new ServerSocket(0);
        Thread t = new Thread(() -> {
            try (var s = server.accept(); server) {
                var in = new DataInputStream(s.getInputStream());
                in.readNBytes("zINSTREAM\0".length());
                int n;
                while ((n = in.readInt()) > 0) {
                    in.readNBytes(n);
                }
                sawEnd[0] = true;
                s.getOutputStream().write(reply.getBytes(StandardCharsets.US_ASCII));
            } catch (IOException ignored) {
                // the test sees the verdict
            }
        });
        t.setDaemon(true);
        t.start();
        return server.getLocalPort();
    }

    @Test
    void cleanInfectedAndUnreachable() throws IOException {
        boolean[] end = new boolean[1];
        int clean = daemon("stream: OK\0", end);
        assertThat(new VirusScanner("127.0.0.1", clean, 2000).scan(new byte[20000])).isEqualTo(VirusScanner.Verdict.CLEAN);
        assertThat(end[0]).isTrue();
        int bad = daemon("stream: Eicar-Test-Signature FOUND\0", new boolean[1]);
        assertThat(new VirusScanner("127.0.0.1", bad, 2000).scan(new byte[10])).isEqualTo(VirusScanner.Verdict.INFECTED);
        ServerSocket closed = new ServerSocket(0);
        int port = closed.getLocalPort();
        closed.close();
        assertThat(new VirusScanner("127.0.0.1", port, 500).scan(new byte[10])).isEqualTo(VirusScanner.Verdict.UNAVAILABLE);
    }
}
