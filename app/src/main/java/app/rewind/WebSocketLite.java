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

    WebSocketLite(String host, String path, int readTimeoutMs) throws IOException {
        Socket s = SSLSocketFactory.getDefault().createSocket(host, 443);
        try {
            // A raw TLS socket doesn't check whose certificate it got: make sure it's the host's.
            if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, ((SSLSocket) s).getSession())) {
                throw new IOException("Unexpected certificate for " + host);
            }
            s.setSoTimeout(readTimeoutMs);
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
