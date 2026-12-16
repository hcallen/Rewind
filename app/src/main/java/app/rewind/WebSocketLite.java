package app.rewind;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Just enough of a WebSocket client (RFC 6455) for a text chat: TLS with the server's certificate checked,
 * text frames out (masked), text frames in. Used for Vaughn's chat server, Twitch raids and Kick's support feed.
 */
final class WebSocketLite implements AutoCloseable {
    private final Socket sock;
    private final DataInputStream in;
    private final OutputStream out;
    private final SecureRandom rnd = new SecureRandom();

    /** A server that doesn't answer while connecting or greeting is given up on after this long. */
    static final int CONNECT_MS = 10_000;

    /**
     * A TLS connection to {@code host}, its certificate checked to be the host's (a raw TLS socket doesn't check whose
     * it got). Connecting and the TLS greeting each give up after {@link #CONNECT_MS}; reads after that wait
     * {@code readTimeoutMs}. For every chat socket (this one's, and Twitch's IRC).
     */
    static Socket tls(String host, int port, int readTimeoutMs) throws IOException {
        return tls(host, port, CONNECT_MS, readTimeoutMs);
    }

    static Socket tls(String host, int port, int connectMs, int readTimeoutMs) throws IOException {
        Socket plain = new Socket();
        try {
            plain.connect(new java.net.InetSocketAddress(host, port), connectMs);
            plain.setSoTimeout(connectMs); // the greeting can't hang either
            SSLSocket s = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(plain, host, port, true);
            s.startHandshake();
            if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, s.getSession())) {
                throw new IOException("Unexpected certificate for " + host);
            }
            s.setSoTimeout(readTimeoutMs);
            return s;
        } catch (IOException | RuntimeException e) {
            try {
                plain.close();
            } catch (IOException ignored) {
            }
            throw e;
        }
    }

    /**
     * A connection gone quiet: the first silence asks the server whether it's still there, and only a second one in a
     * row, with nothing heard in between, gives up on it. So a quiet chat isn't connected anew every time nobody speaks.
     */
    static final class Quiet {
        private boolean asked;

        /** Nothing came for the read timeout: true to ask the server (once), false when it was already asked. */
        boolean ask() {
            if (asked) return false;
            asked = true;
            return true;
        }

        /** Something came: it's there. */
        void heard() {
            asked = false;
        }
    }

    private final Quiet quiet = new Quiet();

    /**
     * Lines of text off a connection with a read timeout. A timeout part-way through a line keeps what was read of
     * it, and the next read finishes it (BufferedReader would drop that part and hand on the rest as a line of its own).
     */
    static final class Lines {
        private static final int LONGEST = 1 << 20;
        private final java.io.Reader in;
        private final StringBuilder partial = new StringBuilder();
        private final char[] buf = new char[8192];
        private int pos, end;

        Lines(java.io.Reader in) {
            this.in = in;
        }

        /** The next line without its line end, or null at the end of the connection. */
        String readLine() throws IOException {
            while (true) {
                while (pos < end) {
                    char c = buf[pos++];
                    if (c == '\n') {
                        int n = partial.length();
                        if (n > 0 && partial.charAt(n - 1) == '\r') partial.setLength(n - 1);
                        String line = partial.toString();
                        partial.setLength(0);
                        return line;
                    }
                    if (partial.length() >= LONGEST) throw new IOException("Line too long");
                    partial.append(c);
                }
                int n = in.read(buf, 0, buf.length); // a timeout here keeps the line so far
                if (n < 0) {
                    if (partial.length() == 0) return null;
                    String line = partial.toString();
                    partial.setLength(0);
                    return line;
                }
                pos = 0;
                end = n;
            }
        }
    }

    /**
     * After {@link #receiveOrQuiet} returned null: asks the server whether it's there, with {@code text} (a chat
     * server's own ping) or, null, a WebSocket ping. False when it was asked already and nothing has come since:
     * time to connect anew.
     */
    boolean ask(String text) throws IOException {
        if (!quiet.ask()) return false;
        if (text == null) sendFrame(0x9, new byte[0]);
        else send(text);
        return true;
    }

    WebSocketLite(String host, String path, int readTimeoutMs) throws IOException {
        Socket s = tls(host, 443, readTimeoutMs);
        try {
            byte[] key = new byte[16];
            rnd.nextBytes(key);
            String req = "GET " + path + " HTTP/1.1\r\nHost: " + host + "\r\nUser-Agent: " + Http.UA
                    + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: "
                    + android.util.Base64.encodeToString(key, android.util.Base64.NO_WRAP) + "\r\nSec-WebSocket-Version: 13\r\n\r\n";
            OutputStream o = s.getOutputStream();
            o.write(req.getBytes(StandardCharsets.US_ASCII));
            o.flush();
            DataInputStream i = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            String status = line(i);
            if (!status.contains(" 101")) throw new IOException("Chat server said: " + status);
            while (!line(i).isEmpty()) {
                // the rest of the reply's headers
            }
            sock = s;
            in = i;
            out = o;
        } catch (IOException e) {
            s.close();
            throw e;
        }
    }

    private static String line(InputStream i) throws IOException {
        StringBuilder b = new StringBuilder();
        int c;
        while ((c = i.read()) != -1 && c != '\n') {
            if (c != '\r') b.append((char) c);
            if (b.length() > 8192) throw new IOException("Header too long");
        }
        if (c == -1 && b.length() == 0) throw new IOException("Closed");
        return b.toString();
    }

    synchronized void send(String text) throws IOException {
        sendFrame(0x1, text.getBytes(StandardCharsets.UTF_8));
    }

    private synchronized void sendFrame(int opcode, byte[] p) throws IOException {
        ByteArrayOutputStream f = new ByteArrayOutputStream(p.length + 14);
        f.write(0x80 | opcode);
        if (p.length < 126) {
            f.write(0x80 | p.length);
        } else if (p.length < 65536) {
            f.write(0x80 | 126);
            f.write(p.length >> 8);
            f.write(p.length);
        } else {
            throw new IOException("Message too long");
        }
        byte[] mask = new byte[4];
        rnd.nextBytes(mask);
        f.write(mask, 0, 4);
        for (int k = 0; k < p.length; k++) f.write(p[k] ^ mask[k & 3]);
        out.write(f.toByteArray());
        out.flush();
    }

    /** The next text message; answers pings itself. Throws when the server closes. */
    String receive() throws IOException {
        return receive(false);
    }

    /** Like {@link #receive}, but null when nothing came for the read timeout (the connection stays usable). */
    String receiveOrQuiet() throws IOException {
        return receive(true);
    }

    private String receive(boolean quietOk) throws IOException {
        Fragments fragments = new Fragments();
        while (true) {
            int b0;
            try {
                b0 = in.readUnsignedByte();
            } catch (java.net.SocketTimeoutException e) {
                if (quietOk && !fragments.pending()) return null; // between messages: nothing was cut short
                throw e;
            }
            quiet.heard(); // anything at all, a pong too: the server is there
            int b1 = in.readUnsignedByte();
            int opcode = b0 & 0x0F;
            long len = b1 & 0x7F;
            if (len == 126) len = in.readUnsignedShort();
            else if (len == 127) len = in.readLong();
            if (len < 0 || len > 1 << 20) throw new IOException("Frame too large");
            byte[] mask = null;
            if ((b1 & 0x80) != 0) {
                mask = new byte[4];
                in.readFully(mask);
            }
            byte[] p = new byte[(int) len];
            in.readFully(p);
            Stats.chatBytes(p.length + 2); // only chat uses this socket
            if (mask != null) for (int k = 0; k < p.length; k++) p[k] ^= mask[k & 3];
            if (opcode == 0x8) throw new IOException("Closed by server");
            if (opcode == 0x9) {
                sendFrame(0xA, p);
                continue;
            }
            if (opcode == 10) continue;
            String text = fragments.add(opcode, (b0 & 128) != 0, p);
            if (text != null) return text;
        }
    }

    static final class Fragments {
        private java.io.ByteArrayOutputStream data;
        private boolean text;

        boolean pending() { return data != null; }

        String add(int opcode, boolean last, byte[] p) throws IOException {
            if (opcode > 2 || (opcode == 0) != pending()) throw new IOException("Unexpected continuation");
            if (!pending()) {
                text = opcode == 1;
                if (last) return text ? new String(p, StandardCharsets.UTF_8) : null;
                data = new java.io.ByteArrayOutputStream();
            }
            if (p.length > (1 << 20) - data.size()) throw new IOException("Message too large");
            data.write(p);
            if (!last) return null;
            String result = text ? data.toString("UTF-8") : null;
            data = null;
            return result;
        }
    }

    @Override
    public void close() {
        // Closing TLS sends a goodbye to the server: never on the main thread (Android stops the app for that).
        Runnable shut = () -> {
            try {
                sock.close();
            } catch (IOException ignored) {
            }
        };
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) new Thread(shut, "ws-close").start();
        else shut.run();
    }
}
