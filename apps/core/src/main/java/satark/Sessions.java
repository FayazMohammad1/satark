package satark;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.*;
import com.nimbusds.jwt.*;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.core.env.Environment;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class Sessions {
    record Account(String username, String role) {}
    record Credentials(String username, String password) {}
    static final String COOKIE = "satark_session";
    private final JdbcTemplate db;
    private final Environment env;
    private final byte[] key;
    private final boolean secure;

    Sessions(JdbcTemplate db, Environment env) {
        this.db = db;
        this.env = env;
        secure = env.getProperty("PUBLIC_WEB_URL", "").startsWith("https://");
        String configured = env.getProperty("SESSION_SIGNING_KEY", "");
        if (configured.isBlank()) {
            key = new byte[32];
            new SecureRandom().nextBytes(key);
        } else {
            key = configured.getBytes(StandardCharsets.UTF_8);
            if (key.length < 32) throw new IllegalArgumentException("SESSION_SIGNING_KEY requires at least 32 bytes");
        }
    }

    private Account find(String username) {
        return db.query("SELECT username,role FROM core.accounts WHERE username=?",
            (r,n) -> new Account(r.getString(1), r.getString(2)), username)
            .stream().findFirst().orElseThrow(Sessions::unauthorized);
    }
    static ResponseStatusException unauthorized() { return new ResponseStatusException(HttpStatus.UNAUTHORIZED); }
    static ResponseStatusException denied() { return new ResponseStatusException(HttpStatus.FORBIDDEN); }

    private ResponseCookie cookie(String value, int seconds) {
        return ResponseCookie.from(COOKIE, value).path("/").httpOnly(true).sameSite("Strict")
            .secure(secure).maxAge(seconds).build();
    }

    @PostMapping("/api/session/login")
    ResponseEntity<Account> login(@RequestBody Credentials input) throws JOSEException {
        var actor = find(input.username());
        String password = env.getProperty("PASSWORD_" + actor.username().toUpperCase(Locale.ROOT), "");
        if (password.isBlank() || input.password() == null || !MessageDigest.isEqual(
            password.getBytes(StandardCharsets.UTF_8), input.password().getBytes(StandardCharsets.UTF_8))) throw unauthorized();
        var now = Instant.now();
        var claims = new JWTClaimsSet.Builder().issuer("satark-core").subject(actor.username())
            .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(3600))).build();
        var token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        token.sign(new MACSigner(key));
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie(token.serialize(),3600).toString()).body(actor);
    }

    @GetMapping("/api/session")
    Account account(HttpServletRequest req) {
        if (req.getAttribute("satark.account") instanceof Account actor) return actor;
        var cookies = req.getCookies();
        if (cookies == null) throw unauthorized();
        var value = Arrays.stream(cookies).filter(c -> COOKIE.equals(c.getName())).findFirst()
            .orElseThrow(Sessions::unauthorized).getValue();
        try {
            var token = SignedJWT.parse(value);
            if (!JWSAlgorithm.HS256.equals(token.getHeader().getAlgorithm()) || !token.verify(new MACVerifier(key))) throw unauthorized();
            var claims = token.getJWTClaimsSet();
            if (!"satark-core".equals(claims.getIssuer()) || claims.getExpirationTime() == null
                || !claims.getExpirationTime().after(new Date())) throw unauthorized();
            var actor = find(claims.getSubject());
            req.setAttribute("satark.account", actor);
            return actor;
        } catch (java.text.ParseException | JOSEException e) { throw unauthorized(); }
    }

    String require(HttpServletRequest req, String role) {
        var actor = account(req);
        if (!role.equals(actor.role())) throw denied();
        return actor.username();
    }

    @PostMapping("/api/session/logout")
    ResponseEntity<Map<String,String>> logout() {
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie("",0).toString()).body(Map.of("status","ok"));
    }
}
