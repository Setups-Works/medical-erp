package com.setupsworks.marunthagam.modules.files.service;

import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Asks a ClamAV daemon (clamd, INSTREAM) whether a file is clean. Off unless {@code meno.files.clamav.host} is set; the
 * answer "FOUND" refuses the file, and any failure to ask also refuses it (a file that could not be checked is not
 * accepted while a scanner is configured).
 */
public class VirusScanner {

    private static final int CHUNK = 8192;

    private final String host;
    private final int port;
    private final int timeoutMs;

    public VirusScanner(String host, int port, int timeoutMs) {
        this.host = host;
        this.port = port;
        this.timeoutMs = timeoutMs;
    }

    public enum Verdict { CLEAN, INFECTED, UNAVAILABLE }

    public Verdict scan(byte[] bytes) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), timeoutMs);
            s.setSoTimeout(timeoutMs);
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            out.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));
            for (int at = 0; at < bytes.length; at += CHUNK) {
                int n = Math.min(CHUNK, bytes.length - at);
                out.write(ByteBuffer.allocate(4).putInt(n).array());
                out.write(bytes, at, n);
            }
            out.write(new byte[4]);
            out.flush();
            String reply = new String(s.getInputStream().readAllBytes(), StandardCharsets.US_ASCII).trim();
            if (reply.endsWith("OK")) {
                return Verdict.CLEAN;
            }
            return reply.contains("FOUND") ? Verdict.INFECTED : Verdict.UNAVAILABLE;
        } catch (IOException e) {
            return Verdict.UNAVAILABLE;
        }
    }
}
