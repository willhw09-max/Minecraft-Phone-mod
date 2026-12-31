package dev.pocket;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Locale;
import javax.net.ssl.*;
import static javax.net.ssl.SSLEngineResult.HandshakeStatus.*;

/** One pinned TLS stream per peer. Callers serialize flights in wire order and frame their own messages. */
final class PeerTls {
    private static final int MAX_PLAIN = 100 * 1024, MAX_FLIGHT = 128 * 1024;
    private static final ByteBuffer EMPTY = ByteBuffer.allocate(0).asReadOnlyBuffer();
    private final SSLEngine engine;
    private final String localPin, peerPin;
    private final ByteBuffer scratch;
    private boolean started, authenticated, failed;
    private byte[] received;

    PeerTls(PairIdentity local, String expectedPin, boolean client) throws Exception {
        localPin = pin(local.pin());
        peerPin = pin(expectedPin);
        if (localPin.equals(peerPin)) throw new CertificateException("Expected a different peer identity");
        X509TrustManager pinned = new X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            public void checkClientTrusted(X509Certificate[] chain, String auth) throws CertificateException {
                verify(chain);
            }
            public void checkServerTrusted(X509Certificate[] chain, String auth) throws CertificateException {
                verify(chain);
            }
            private void verify(X509Certificate[] chain) throws CertificateException {
                if (chain == null || chain.length == 0 || !peerPin.equals(Wire.fingerprint(chain[0])))
                    throw new CertificateException("Peer certificate mismatch");
                chain[0].checkValidity();
            }
        };
        // No session cache shared across parties or changes to a verified pin.
        SSLContext context = SSLContext.getInstance("TLSv1.3");
        context.init(local.keys(), new TrustManager[]{pinned}, null);
        engine = context.createSSLEngine();
        engine.setUseClientMode(client);
        engine.setEnabledProtocols(new String[]{"TLSv1.3"});
        if (!client) engine.setNeedClientAuth(true);
        SSLSession session = engine.getSession();
        scratch = ByteBuffer.allocate(Math.max(session.getPacketBufferSize(), session.getApplicationBufferSize()));
    }

    private static String pin(String value) throws CertificateException {
        if (value == null || !value.matches("(?i)([0-9a-f]{64}|(?:[0-9a-f]{2}:){31}[0-9a-f]{2})"))
            throw new CertificateException("Expected a SHA-256 certificate fingerprint");
        return value.replace(":", "").toLowerCase(Locale.ROOT);
    }

    synchronized byte[] start() throws Exception {
        if (failed || started) throw new SSLException("TLS session unavailable");
        return drive(EMPTY, EMPTY, false);
    }

    synchronized byte[] accept(byte[] record) throws Exception {
        received = null;
        if (failed || record == null || record.length > MAX_FLIGHT || (!started && engine.getUseClientMode())) {
            failed = true;
            throw new SSLException("Invalid peer TLS flight");
        }
        return drive(ByteBuffer.wrap(record), EMPTY, true);
    }

    synchronized byte[] seal(byte[] plaintext) throws Exception {
        if (!ready()) throw new SSLException("Peer has not authenticated");
        if (plaintext == null || plaintext.length == 0 || plaintext.length > MAX_PLAIN)
            throw new SSLException("Invalid peer message size");
        return drive(EMPTY, ByteBuffer.wrap(plaintext), false);
    }

    synchronized byte[] take() {
        byte[] message = received;
        received = null;
        return message;
    }

    synchronized boolean ready() {
        return authenticated && !failed && !engine.isInboundDone() && !engine.isOutboundDone()
            && engine.getHandshakeStatus() == NOT_HANDSHAKING;
    }

    private void finished() throws Exception {
        SSLSession session = engine.getSession();
        var local = session.getLocalCertificates();
        var peer = session.getPeerCertificates();
        if (!"TLSv1.3".equals(session.getProtocol()) || local == null || local.length == 0 ||
            peer.length == 0 || !localPin.equals(Wire.fingerprint(local[0])) ||
            !peerPin.equals(Wire.fingerprint(peer[0])))
            throw new SSLHandshakeException("Mutual authentication required");
        authenticated = true;
    }

    // Drain all records, including handshake replies, session tickets and TLS key updates.
    // No plaintext is published until every record in the incoming flight has passed JSSE.
    private byte[] drive(ByteBuffer wire, ByteBuffer message, boolean receive) throws Exception {
        var out = new ByteArrayOutputStream();
        var plain = new ByteArrayOutputStream();
        try {
            if (!started) {
                started = true;
                engine.beginHandshake();
            }
            while (true) {
                var state = engine.getHandshakeStatus();
                if (state == NEED_TASK) {
                    Runnable task = engine.getDelegatedTask();
                    if (task == null) throw new SSLException("Missing TLS task");
                    do { task.run(); } while ((task = engine.getDelegatedTask()) != null);
                    continue;
                }
                boolean sendData = state == NOT_HANDSHAKING && message.hasRemaining();
                boolean wrap = state == NEED_WRAP || sendData;
                if (!wrap && !wire.hasRemaining() && state != NEED_UNWRAP_AGAIN) break;
                scratch.clear();
                SSLEngineResult result = wrap
                    ? engine.wrap(sendData ? message : EMPTY, scratch)
                    : engine.unwrap(wire, scratch);
                // Each WebSocket flight must end on a TLS record boundary.
                if (result.getStatus() != SSLEngineResult.Status.OK)
                    throw new SSLException("Invalid TLS record: " + result.getStatus());
                if (result.bytesConsumed() == 0 && result.bytesProduced() == 0 &&
                    state == result.getHandshakeStatus()) throw new SSLException("TLS stalled");
                if (result.getHandshakeStatus() == FINISHED) finished();
                if (!wrap && scratch.position() != 0 && (!receive || !authenticated))
                    throw new SSLException("Unexpected peer data");
                var target = wrap ? out : plain;
                if (target.size() + scratch.position() > (wrap ? MAX_FLIGHT : MAX_PLAIN))
                    throw new SSLException("Oversized peer flight");
                target.write(scratch.array(), 0, scratch.position());
            }
            if (message.hasRemaining()) throw new SSLException("Incomplete peer message");
            if (plain.size() != 0) received = plain.toByteArray();
            return out.toByteArray();
        } catch (Exception failure) {
            failed = true;
            received = null;
            throw failure;
        }
    }
}
