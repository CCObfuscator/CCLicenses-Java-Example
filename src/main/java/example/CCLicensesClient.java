package example;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Client for the CCLicenses API v1. Each session creates its own Ed25519 key pair and signs every
 * request; every answer must be signed with the key of your application.
 *
 * <p>Methods are synchronized because each request uses the nonce of the previous answer.
 */
public final class CCLicensesClient {
    /** Fixed header that turns a raw 32-byte Ed25519 key into the format Java reads. */
    private static final String KEY_HEADER = "302a300506032b6570032100";

    private final HttpClient http;
    private final URI apiUrl;
    private final String appName;
    private final String ownerId;
    private final PublicKey serverKey;
    private KeyPair sessionKey;
    private String sessionPublicKey;
    private String sessionId = "";
    private String nonce = "";
    private long counter;

    public CCLicensesClient(String apiUrl, String appName, String ownerId, String publicKeyHex, Collection<String> tlsPins)
            throws GeneralSecurityException {
        this.apiUrl = URI.create(apiUrl);
        boolean local = "127.0.0.1".equals(this.apiUrl.getHost()) || "localhost".equals(this.apiUrl.getHost());
        if (!"https".equals(this.apiUrl.getScheme()) && !local) throw new IllegalArgumentException("The API address must use https.");
        if (publicKeyHex.length() != 64) throw new IllegalArgumentException("Set the 64-character public key of your application.");
        this.appName = appName;
        this.ownerId = ownerId;
        this.serverKey = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(HexFormat.of().parseHex(KEY_HEADER + publicKeyHex)));

        HttpClient.Builder builder = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(15));
        if (!tlsPins.isEmpty()) builder.sslContext(PinnedTrustManager.context(tlsPins));
        this.http = builder.build();
    }

    /** Opens a session. It does not grant access by itself: sign in afterwards. */
    public synchronized void hello(String version, String programHash) throws Exception {
        sessionKey = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        byte[] encoded = sessionKey.getPublic().getEncoded();
        sessionPublicKey = HexFormat.of().formatHex(Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length));
        counter = 0;
        sessionId = post(fields("type", "hello", "cver", version, "chash", programHash)).get("sid").getAsString();
    }

    /** Signs in with a license key. The first time, the key is activated for this computer. */
    public JsonObject license(String key, String hwid) throws Exception {
        return call("license", fields("key", key, "hwid", hwid));
    }

    /** Creates a user with a password, using a key nobody has used. */
    public JsonObject register(String username, String password, String key, String hwid) throws Exception {
        return call("register", fields("username", username, "pass", password, "key", key, "hwid", hwid));
    }

    public JsonObject login(String username, String password, String hwid) throws Exception {
        return call("login", fields("username", username, "pass", password, "hwid", hwid));
    }

    /** Asks again if the license is still valid. */
    public JsonObject check() throws Exception {
        return call("check", fields());
    }

    /** Counts this computer against "Devices per user". */
    public JsonObject registerDevice() throws Exception {
        return call("device", fields());
    }

    /** Reads a value you created in console > Variables. */
    public String variable(String id) throws Exception {
        return call("var", fields("varid", id)).get("message").getAsString();
    }

    /** Link to a file you added in console > Files. It works once and lasts 60 seconds. */
    public String fileUrl(String id) throws Exception {
        return call("file", fields("fileid", id)).get("url").getAsString();
    }

    public void logout() throws Exception {
        call("logout", fields());
    }

    private synchronized JsonObject call(String type, Map<String, String> fields) throws Exception {
        if (sessionId.isEmpty()) throw new IllegalStateException("Call hello() first.");
        String body = encode(fields);
        String count = Long.toString(++counter);
        // These six lines, in this order, are what the server verifies.
        String message = String.join("\n", "CCL1", type, sessionId, count, nonce, sha256(body.getBytes(StandardCharsets.UTF_8)));
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(sessionKey.getPrivate());
        signer.update(message.getBytes(StandardCharsets.UTF_8));
        return post(fields("type", type, "sid", sessionId, "ctr", count, "n", nonce, "sig", HexFormat.of().formatHex(signer.sign()), "p", body));
    }

    private JsonObject post(Map<String, String> form) throws Exception {
        form.putAll(fields("app", appName, "ownerid", ownerId, "cpub", sessionPublicKey));
        HttpRequest request = HttpRequest.newBuilder(apiUrl)
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("User-Agent", "CCLicenses-Java/1.0")
                .POST(HttpRequest.BodyPublishers.ofString(encode(form)))
                .build();
        HttpResponse<byte[]> response = send(request);
        String signature = response.headers().firstValue("x-signature-ed25519").orElse("");
        // An unsigned 5xx comes from a proxy or a server that is down: a connection problem, not an answer.
        if (response.statusCode() >= 500 && signature.isEmpty()) throw new IOException("The license server is not available (" + response.statusCode() + ").");
        if (new String(response.body(), StandardCharsets.UTF_8).equals("CC_INVALID_APP")) throw new LicenseException("Application not found. Check APP_NAME and OWNER_ID.");

        // Verify the exact bytes received, before reading anything from them.
        verify(response.headers().firstValue("x-signature-timestamp").orElse(""), signature, response.body());
        JsonObject data = JsonParser.parseString(new String(response.body(), StandardCharsets.UTF_8)).getAsJsonObject();
        if (!ownerId.equals(data.get("ownerid").getAsString())) throw new UntrustedServerException("The answer belongs to another application.");
        if (data.has("n")) nonce = data.get("n").getAsString();
        if (!data.get("success").getAsBoolean()) throw new LicenseException(data.get("message").getAsString());
        return data;
    }

    private HttpResponse<byte[]> send(HttpRequest request) throws Exception {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException error) {
            for (Throwable cause = error; cause != null; cause = cause.getCause()) {
                if (cause instanceof PinnedTrustManager.PinMismatchException) throw new UntrustedServerException(cause.getMessage());
            }
            throw error;
        }
    }

    private void verify(String timestamp, String signature, byte[] body) throws Exception {
        if (!timestamp.matches("\\d{10}") || !signature.matches("[0-9a-f]{128}")) throw new UntrustedServerException("The answer is not signed.");
        // An old answer could have been recorded while the license was still valid.
        if (Math.abs(System.currentTimeMillis() / 1000 - Long.parseLong(timestamp)) > 60) throw new UntrustedServerException("The answer is too old. Check the date and time of this computer.");
        Signature verifier = Signature.getInstance("Ed25519");
        verifier.initVerify(serverKey);
        verifier.update(timestamp.getBytes(StandardCharsets.US_ASCII));
        verifier.update(body);
        if (!verifier.verify(HexFormat.of().parseHex(signature))) throw new UntrustedServerException("The signature of the answer is not valid.");
    }

    static String sha256(byte[] data) throws GeneralSecurityException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }

    private static Map<String, String> fields(String... namesAndValues) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) fields.put(namesAndValues[i], namesAndValues[i + 1]);
        return fields;
    }

    private static String encode(Map<String, String> fields) {
        return fields.entrySet().stream()
                .map(field -> field.getKey() + "=" + URLEncoder.encode(field.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }
}
