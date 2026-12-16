package it.stark.duckbomb;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/** A public, display-only session identifier. It is not a game answer or command. */
final class SessionNoticeTransport {
    static final int PORT = 8766;
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private SessionNoticeTransport() {}

    static String newIdentifier() {
        StringBuilder id = new StringBuilder(6);
        for (int i = 0; i < 6; i++) id.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return id.toString();
    }

    static boolean publish(Socket socket, String identifier) throws IOException {
        if (identifier == null || !identifier.matches("[A-Z0-9]{6}"))
            throw new IllegalArgumentException("Invalid session identifier");
        socket.setSoTimeout(2500);
        socket.getOutputStream().write(("SESSION " + identifier + "\n").getBytes(StandardCharsets.US_ASCII));
        socket.getOutputStream().flush();
        // Read only a fixed-size acknowledgement, never a remote instruction.
        return socket.getInputStream().read() == 'O'
                && socket.getInputStream().read() == 'K'
                && socket.getInputStream().read() == '\n';
    }
}
