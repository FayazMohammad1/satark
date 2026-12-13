package satark;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SessionsTest {
    @Test void rejectsAbsentForgedAndExpiredSessionsBeforeAccountLookup() throws Exception {
        String key="01234567890123456789012345678901";
        var db=mock(JdbcTemplate.class);
        var auth=new Sessions(db,new MockEnvironment().withProperty("SESSION_SIGNING_KEY",key));
        var req=new MockHttpServletRequest();
        assertEquals(401,assertThrows(ResponseStatusException.class,()->auth.account(req)).getStatusCode().value());
        for (boolean expired : new boolean[]{false,true}) {
            var claims=new JWTClaimsSet.Builder().issuer("satark-core").subject("citizen")
                .expirationTime(new Date(System.currentTimeMillis()+(expired?-60000:60000))).build();
            var token=new SignedJWT(new JWSHeader(JWSAlgorithm.HS256),claims);
            token.sign(new MACSigner((expired?key:key+"other").getBytes(StandardCharsets.UTF_8)));
            req.setCookies(new Cookie(Sessions.COOKIE,token.serialize()));
            assertEquals(401,assertThrows(ResponseStatusException.class,()->auth.account(req)).getStatusCode().value());
        }
        verifyNoInteractions(db);
    }
}
