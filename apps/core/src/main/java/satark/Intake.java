package satark;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

record Upload(String kind, String content) {}

@Component
class Intake {
    // Keep only export timestamps in known positions. Digits elsewhere never leave core.
    private static final Pattern TIME = Pattern.compile("^\\[?\\d{1,4}[/.-]\\d{1,2}[/.-]\\d{1,4},?\\s+\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[APap][Mm])?\\]?\\s*(?:-\\s*)?(?=[^:]{1,80}:)");
    private final JsonNode media;
    Intake(ObjectMapper json) throws IOException {
        var file = new ClassPathResource("media-manifest.json");
        media = file.exists() ? json.readTree(file.getInputStream()) : json.createObjectNode();
    }
    static String scrub(String input) {
        return input.lines().map(line -> {
            var time = TIME.matcher(line);
            int pos = time.find() ? time.end() : 0;
            return line.substring(0,pos) + line.substring(pos).replaceAll("(?U)\\d(?:[\\s.\\-]*\\d)*", "[redacted]");
        }).collect(java.util.stream.Collectors.joining("\n"));
    }
    Upload validate(Upload upload) {
        if (upload.kind() == null || upload.content() == null || upload.content().isBlank())
            throw invalid();
        if (Set.of("text","whatsapp").contains(upload.kind())) {
            if (upload.content().length() > 64000) throw invalid();
            return new Upload(upload.kind(), scrub(upload.content()));
        }
        if (upload.content().length() > 8_000_000) throw invalid();
        byte[] data;
        try { data = Base64.getDecoder().decode(upload.content()); }
        catch (IllegalArgumentException e) { throw invalid(); }
        String digest;
        try { digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        if (!upload.kind().equals(media.path(digest).asString(""))) throw invalid();
        return upload;
    }
    static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Invalid synthetic input");
    }
    static byte[] bytes(Upload upload) {
        return switch (upload.kind()) {
            case "text","whatsapp" -> upload.content().getBytes(StandardCharsets.UTF_8);
            default -> Base64.getDecoder().decode(upload.content());
        };
    }
}
