package example;

import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.Collection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;

/** Normal certificate checks and, on top of them, one of the pinned public keys must be in the chain. */
final class PinnedTrustManager extends X509ExtendedTrustManager {
    /** Tells a pin mismatch apart from any other connection problem. */
    static final class PinMismatchException extends CertificateException {
        PinMismatchException() {
            super("The certificate of the server does not match the pinned keys.");
        }
    }

    private final X509ExtendedTrustManager normal;
    private final Collection<String> pins;

    private PinnedTrustManager(X509ExtendedTrustManager normal, Collection<String> pins) {
        this.normal = normal;
        this.pins = pins;
    }

    static SSLContext context(Collection<String> pins) throws GeneralSecurityException {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        for (TrustManager manager : factory.getTrustManagers()) {
            if (manager instanceof X509ExtendedTrustManager normal) {
                SSLContext context = SSLContext.getInstance("TLS");
                context.init(null, new TrustManager[] {new PinnedTrustManager(normal, pins)}, null);
                return context;
            }
        }
        throw new GeneralSecurityException("No certificate checks are available.");
    }

    /** Same value as: openssl x509 -pubkey | openssl pkey -pubin -outform der | openssl dgst -sha256 -binary | base64 */
    static String pinOf(X509Certificate certificate) throws CertificateException {
        try {
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(certificate.getPublicKey().getEncoded()));
        } catch (GeneralSecurityException error) {
            throw new CertificateException(error);
        }
    }

    private void checkPins(X509Certificate[] chain) throws CertificateException {
        for (X509Certificate certificate : chain) if (pins.contains(pinOf(certificate))) return;
        throw new PinMismatchException();
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String type, SSLEngine engine) throws CertificateException {
        normal.checkServerTrusted(chain, type, engine);
        checkPins(chain);
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String type, Socket socket) throws CertificateException {
        normal.checkServerTrusted(chain, type, socket);
        checkPins(chain);
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
        normal.checkServerTrusted(chain, type);
        checkPins(chain);
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String type, SSLEngine engine) throws CertificateException {
        normal.checkClientTrusted(chain, type, engine);
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String type, Socket socket) throws CertificateException {
        normal.checkClientTrusted(chain, type, socket);
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
        normal.checkClientTrusted(chain, type);
    }

    @Override
    public X509Certificate[] getAcceptedIssuers() {
        return normal.getAcceptedIssuers();
    }
}
