package it.valori.fuelly;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/** Quel poco di MQTT 5 che serve per ascoltare BMW: entrare, iscriversi a un argomento, ricevere. Senza Android: si prova con un server finto. */
final class Mqtt implements Closeable {
    /** Il server ha detto di no; code è il motivo di MQTT 5. */
    static final class Refused extends IOException {
        final int code;

        Refused(int code) {
            super("MQTT " + code);
            this.code = code;
        }

        /** Nome, chiave o permesso non validi: riprovare uguale non serve. */
        boolean credentials() {
            return code == 0x86 || code == 0x87 || code == 0x8C;
        }
    }

    private static final int KEEP = 60, MAX = 1 << 20;
    private final Socket socket;
    private final DataInputStream in;
    private final OutputStream out;

    /** Si entra solo con TLS e con un certificato che vale per quell'indirizzo. */
    static Mqtt tls(String host, int port) throws IOException {
        Socket plain = new Socket();
        try {
            plain.connect(new InetSocketAddress(host, port), 15_000);
            plain.setSoTimeout(20_000);
            SSLSocket s = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(plain, host, port, true);
            SSLParameters p = s.getSSLParameters();
            p.setEndpointIdentificationAlgorithm("HTTPS");
            s.setSSLParameters(p);
            s.startHandshake();
            return new Mqtt(s, KEEP * 500);
        } catch (IOException | RuntimeException e) {
            plain.close();
            throw e;
        }
    }

    /** idle: dopo quanti millisecondi di silenzio si chiede al server se c'è ancora. */
    Mqtt(Socket socket, int idle) throws IOException {
        this.socket = socket;
        socket.setSoTimeout(idle);
        in = new DataInputStream(new java.io.BufferedInputStream(socket.getInputStream()));
        out = socket.getOutputStream();
    }

    void connect(String id, String user, String password) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        text(b, "MQTT");
        b.write(5);
        b.write(0xC2); // nome, chiave, sessione nuova
        b.write(KEEP >> 8);
        b.write(KEEP);
        b.write(0);
        text(b, id);
        text(b, user);
        text(b, password);
        send(0x10, b.toByteArray());
        ByteBuffer a = expect(0x20);
        a.get();
        int code = a.get() & 0xFF;
        if (code != 0) throw new Refused(code);
    }

    void subscribe(String topic) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(0);
        b.write(1);
        b.write(0);
        text(b, topic);
        b.write(1);
        send(0x82, b.toByteArray());
        ByteBuffer a = expect(0x90);
        a.getShort();
        skipProperties(a);
        int code = a.get() & 0xFF;
        if (code >= 0x80) throw new Refused(code);
    }

    /** Consegna i messaggi finché la connessione regge; esce solo con un'eccezione. */
    void listen(Consumer<String> message) throws IOException {
        boolean asked = false;
        while (true) {
            int type;
            try {
                type = in.readUnsignedByte();
            } catch (SocketTimeoutException e) {
                if (asked) throw e;
                asked = true;
                send(0xC0, new byte[0]);
                continue;
            }
            asked = false;
            ByteBuffer p = body();
            try {
                if (type >> 4 == 3) {
                    p.position(p.position() + 2 + (p.getShort(p.position()) & 0xFFFF));
                    int qos = type >> 1 & 3, id = qos > 0 ? p.getShort() & 0xFFFF : 0;
                    skipProperties(p);
                    message.accept(StandardCharsets.UTF_8.decode(p).toString());
                    if (qos == 1) send(0x40, new byte[]{(byte) (id >> 8), (byte) id});
                } else if (type >> 4 == 14) {
                    throw new Refused(p.hasRemaining() ? p.get() & 0xFF : 0);
                }
            } catch (java.nio.BufferUnderflowException | IllegalArgumentException | IndexOutOfBoundsException e) {
                throw new IOException("messaggio non valido", e);
            }
        }
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException e) {
            // già chiusa
        }
    }

    private ByteBuffer expect(int type) throws IOException {
        int t = in.readUnsignedByte();
        ByteBuffer b = body();
        if (t == 0xE0) throw new Refused(b.hasRemaining() ? b.get() & 0xFF : 0);
        if (t != type || b.remaining() < 2) throw new IOException("risposta inattesa " + t);
        return b;
    }

    private ByteBuffer body() throws IOException {
        int n = 0;
        for (int shift = 0; ; shift += 7) {
            int b = in.readUnsignedByte();
            n |= (b & 127) << shift;
            if (b < 128) break;
            if (shift == 21) throw new IOException("lunghezza non valida");
        }
        if (n > MAX) throw new IOException("messaggio troppo lungo");
        byte[] d = new byte[n];
        try {
            in.readFully(d);
        } catch (SocketTimeoutException e) {
            throw new EOFException("messaggio interrotto");
        }
        return ByteBuffer.wrap(d);
    }

    private static void skipProperties(ByteBuffer b) {
        int n = 0, shift = 0, x;
        do {
            x = b.get();
            n |= (x & 127) << shift;
            shift += 7;
        } while (x < 0 && shift < 28);
        b.position(b.position() + n);
    }

    private static void text(ByteArrayOutputStream b, String s) throws IOException {
        byte[] d = s.getBytes(StandardCharsets.UTF_8);
        if (d.length > 0xFFFF) throw new IOException("testo troppo lungo");
        b.write(d.length >> 8);
        b.write(d.length);
        b.write(d, 0, d.length);
    }

    private void send(int type, byte[] d) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(type);
        int n = d.length;
        do {
            b.write(n > 127 ? n & 127 | 128 : n);
            n >>= 7;
        } while (n > 0);
        b.write(d, 0, d.length);
        out.write(b.toByteArray());
        out.flush();
    }
}
