package com.iooi.dash.auth;

import com.iooi.dash.store.Repo;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;

@Service
public class AuthService {

    private static final long SESSION_TTL_MS = 90L * 24 * 3600 * 1000;
    public static final String COOKIE = "dash_sid";

    private final Repo repo;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom random = new SecureRandom();

    public AuthService(Repo repo) {
        this.repo = repo;
    }

    public boolean initialized() {
        return repo.get("auth.password_hash") != null;
    }

    public void setup(String password) {
        repo.put("auth.password_hash", encoder.encode(password));
        secret();
    }

    public boolean checkPassword(String password) {
        String hash = repo.get("auth.password_hash");
        return hash != null && password != null && encoder.matches(password, hash);
    }

    private String secret() {
        String s = repo.get("auth.secret");
        if (s == null || s.isBlank()) {
            byte[] bytes = new byte[32];
            random.nextBytes(bytes);
            s = HexFormat.of().formatHex(bytes);
            repo.put("auth.secret", s);
        }
        return s;
    }

    public String issueToken() {
        long exp = System.currentTimeMillis() + SESSION_TTL_MS;
        String payload = String.valueOf(exp);
        return payload + "." + sign(payload);
    }

    public boolean verifyToken(String token) {
        if (token == null) {
            return false;
        }
        int dot = token.indexOf('.');
        if (dot <= 0 || dot >= token.length() - 1) {
            return false;
        }
        String payload = token.substring(0, dot);
        String sig = token.substring(dot + 1);
        byte[] expected = sign(payload).getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, sig.getBytes(StandardCharsets.UTF_8))) {
            return false;
        }
        try {
            return Long.parseLong(payload) > System.currentTimeMillis();
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("签名失败", e);
        }
    }
}