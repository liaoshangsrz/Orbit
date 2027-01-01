package com.iooi.dash.auth;

import com.iooi.dash.error.ApiException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    public record PwReq(String password) {
    }

    @GetMapping("/state")
    public Map<String, Object> state(HttpServletRequest req) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("setup", auth.initialized());
        m.put("authed", isAuthed(req));
        return m;
    }

    @PostMapping("/setup")
    public Map<String, Object> setup(@RequestBody PwReq req, HttpServletRequest http, HttpServletResponse res) {
        if (auth.initialized()) {
            throw new ApiException(409, "已经设置过访问密码");
        }
        String pw = req.password() == null ? "" : req.password().trim();
        if (pw.length() < 6) {
            throw new ApiException(400, "访问密码至少 6 位");
        }
        auth.setup(pw);
        setCookie(http, res, auth.issueToken());
        return Map.of("setup", true, "authed", true);
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody PwReq req, HttpServletRequest http, HttpServletResponse res) {
        if (!auth.initialized()) {
            throw new ApiException(400, "尚未设置访问密码");
        }
        if (!auth.checkPassword(req.password())) {
            throw new ApiException(401, "访问密码不正确");
        }
        setCookie(http, res, auth.issueToken());
        return Map.of("setup", true, "authed", true);
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(HttpServletRequest http, HttpServletResponse res) {
        ResponseCookie cookie = ResponseCookie.from(AuthService.COOKIE, "")
                .httpOnly(true).secure(isHttps(http)).sameSite("Lax").path("/").maxAge(0).build();
        res.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return Map.of("ok", true);
    }

    private boolean isAuthed(HttpServletRequest req) {
        Cookie[] cookies = req.getCookies();
        if (cookies == null) {
            return false;
        }
        for (Cookie c : cookies) {
            if (AuthService.COOKIE.equals(c.getName()) && auth.verifyToken(c.getValue())) {
                return true;
            }
        }
        return false;
    }

    private void setCookie(HttpServletRequest req, HttpServletResponse res, String token) {
        ResponseCookie cookie = ResponseCookie.from(AuthService.COOKIE, token)
                .httpOnly(true)
                .secure(isHttps(req))
                .sameSite("Lax")
                .path("/")
                .maxAge(Duration.ofDays(90))
                .build();
        res.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private boolean isHttps(HttpServletRequest req) {
        String proto = req.getHeader("X-Forwarded-Proto");
        return "https".equalsIgnoreCase(proto) || req.isSecure();
    }
}