package edu.uark.hillpark.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Asks for a password before showing the app, for the hosted demo.
 * The password comes from the HILLPARK_PASSWORD environment variable.
 * If it isn't set (running on your own computer), there is no password.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PasswordGate extends OncePerRequestFilter {

    private final String password = System.getenv("HILLPARK_PASSWORD");

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        if (password == null || password.isBlank() || passwordMatches(req.getHeader("Authorization"))) {
            chain.doFilter(req, res);
            return;
        }
        res.setHeader("WWW-Authenticate", "Basic realm=\"HillPark demo\", charset=\"UTF-8\"");
        res.sendError(HttpServletResponse.SC_UNAUTHORIZED);
    }

    private boolean passwordMatches(String header) {
        if (header == null || !header.startsWith("Basic ")) {
            return false;
        }
        String decoded;
        try {
            decoded = new String(Base64.getDecoder().decode(header.substring(6)), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return false;
        }
        String given = decoded.substring(decoded.indexOf(':') + 1); // any username works
        return MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8), password.getBytes(StandardCharsets.UTF_8));
    }
}
