package com.brightforth.messenger.services;

import com.brightforth.messenger.config.CallProperties;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * S3 compatible storage (Cloudflare R2, AWS S3, MinIO) that a hosted recorder such as LiveKit Cloud writes to. The
 * finished video is fetched from there into the recordings folder on this server and then removed from the bucket.
 * Unused when CALLS_RECORDINGS_S3_BUCKET is empty.
 */
@Component
public class RecordingBucket {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");
    private static final String UNSIGNED = "UNSIGNED-PAYLOAD";

    private final CallProperties props;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    public RecordingBucket(CallProperties props) {
        this.props = props;
    }

    public boolean enabled() {
        return !blank(props.getRecordingsS3Bucket()) && !blank(props.getRecordingsS3Endpoint())
                && !blank(props.getRecordingsS3AccessKey()) && !blank(props.getRecordingsS3Secret());
    }

    /** The part of the recording request that tells the recorder where to upload. */
    public Map<String, Object> upload() {
        Map<String, Object> s3 = new LinkedHashMap<>();
        s3.put("accessKey", props.getRecordingsS3AccessKey());
        s3.put("secret", props.getRecordingsS3Secret());
        s3.put("region", region());
        s3.put("endpoint", endpoint());
        s3.put("bucket", props.getRecordingsS3Bucket());
        s3.put("forcePathStyle", true);
        return s3;
    }

    /** Fetches one video. The target only appears once it has arrived whole. */
    public void download(String key, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        Path part = target.resolveSibling(target.getFileName() + ".part");
        IOException last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                HttpResponse<Path> answer = http.send(request("GET", key), HttpResponse.BodyHandlers.ofFile(part));
                if (answer.statusCode() == 200) {
                    Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
                    return;
                }
                last = new IOException("the bucket answered " + answer.statusCode());
                Thread.sleep(attempt * 5_000L);
            } catch (IOException e) {
                last = e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted", e);
            }
        }
        Files.deleteIfExists(part);
        throw last;
    }

    public void delete(String key) throws IOException {
        try {
            int status = http.send(request("DELETE", key), HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status >= 300) throw new IOException("the bucket answered " + status);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
    }

    private HttpRequest request(String method, String key) {
        URI base = URI.create(endpoint());
        String path = "/" + encode(props.getRecordingsS3Bucket()) + "/" + encode(key);
        ZonedDateTime now = ZonedDateTime.now(ZoneOffset.UTC);
        String stamp = STAMP.format(now);
        return HttpRequest.newBuilder(URI.create(endpoint() + path))
                .timeout(Duration.ofMinutes(30))
                .header("x-amz-date", stamp)
                .header("x-amz-content-sha256", UNSIGNED)
                .header("Authorization", authorization(method, base.getRawAuthority(), path, stamp,
                        props.getRecordingsS3AccessKey(), props.getRecordingsS3Secret(), region()))
                .method(method, HttpRequest.BodyPublishers.noBody())
                .build();
    }

    /** AWS Signature Version 4, for a request with no query and an unsigned payload. */
    static String authorization(String method, String host, String path, String stamp,
                                String accessKey, String secret, String region) {
        String day = stamp.substring(0, 8);
        String signed = "host;x-amz-content-sha256;x-amz-date";
        String canonical = method + "\n" + path + "\n\n"
                + "host:" + host + "\nx-amz-content-sha256:" + UNSIGNED + "\nx-amz-date:" + stamp + "\n\n"
                + signed + "\n" + UNSIGNED;
        String scope = day + "/" + region + "/s3/aws4_request";
        try {
            String toSign = "AWS4-HMAC-SHA256\n" + stamp + "\n" + scope + "\n" + HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
            byte[] k = hmac(("AWS4" + secret).getBytes(StandardCharsets.UTF_8), day);
            k = hmac(hmac(hmac(k, region), "s3"), "aws4_request");
            return "AWS4-HMAC-SHA256 Credential=" + accessKey + "/" + scope + ", SignedHeaders=" + signed
                    + ", Signature=" + HexFormat.of().formatHex(hmac(k, toSign));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] hmac(byte[] key, String text) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(text.getBytes(StandardCharsets.UTF_8));
    }

    /** Percent encodes a key, keeping the slashes. */
    private static String encode(String key) {
        StringBuilder out = new StringBuilder();
        for (byte b : key.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (b & 0xFF);
            if (c < 128 && (Character.isLetterOrDigit(c) || "-_.~/".indexOf(c) >= 0)) out.append(c);
            else out.append(String.format("%%%02X", b & 0xFF));
        }
        return out.toString();
    }

    private String endpoint() {
        String url = props.getRecordingsS3Endpoint().trim();
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        return url;
    }

    private String region() {
        return blank(props.getRecordingsS3Region()) ? "auto" : props.getRecordingsS3Region().trim();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
