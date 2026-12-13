package satark;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

interface Notifier { void reply(long chat, String message); }

interface TelegramGateway extends Notifier {
    Upload screenshot(JsonNode file);
    boolean configured();
}

@org.springframework.stereotype.Component
class BotClient implements TelegramGateway {
    private final RestClient api, files;
    private final boolean configured;
    BotClient(@Value("${TELEGRAM_BOT_TOKEN:}") String token) {
        configured=!token.isBlank();
        api=RestClient.create("https://api.telegram.org/bot"+token);
        files=RestClient.create("https://api.telegram.org/file/bot"+token);
    }
    public void reply(long chat,String text) {
        api.post().uri("/sendMessage").body(Map.of("chat_id",chat,"text",text))
            .retrieve().toBodilessEntity();
    }
    public boolean configured() { return configured; }
    public Upload screenshot(JsonNode file) {
        var info=api.post().uri("/getFile").body(Map.of("file_id",file.required("file_id").asString()))
            .retrieve().body(JsonNode.class).required("result");
        if (info.path("file_size").asLong(9_000_000)>6_000_000) throw Intake.invalid();
        var path=info.required("file_path").asString();
        if (!path.matches("[a-zA-Z0-9_/.-]+") || path.contains("..")) throw Intake.invalid();
        var bytes=files.get().uri("/"+path).retrieve().body(byte[].class);
        return new Upload(path.endsWith(".png") ? "png" : "jpeg",Base64.getEncoder().encodeToString(bytes));
    }
}

@RestController
class Telegram {
    private final String secret, web;
    private final TelegramGateway bot;
    private final Conversations conversations;
    private final JdbcTemplate db;
    Telegram(TelegramGateway bot,@Value("${TELEGRAM_WEBHOOK_SECRET:}") String secret,
             @Value("${PUBLIC_WEB_URL:http://localhost:3000}") String web,Conversations conversations,JdbcTemplate db) {
        this.secret=secret; this.web=web; this.conversations=conversations; this.db=db;
        this.bot=bot;
    }
    @PostMapping("/webhooks/telegram")
    synchronized Map<String,String> receive(@RequestHeader(value="X-Telegram-Bot-Api-Secret-Token",defaultValue="") String header,
                                            @RequestBody JsonNode update) {
        if (!bot.configured() || secret.isBlank() || !MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8),header.getBytes(StandardCharsets.UTF_8)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var message=update.path("message");
        if (!message.has("chat") || !update.has("update_id")) return Map.of("status","ignored");
        long chat=message.required("chat").required("id").asLong(), uid=update.required("update_id").asLong();
        db.update("INSERT INTO core.telegram_updates(update_id) VALUES (?) ON CONFLICT DO NOTHING",uid);
        var receipt=db.queryForMap("SELECT conversation_id,replied FROM core.telegram_updates WHERE update_id=?",uid);
        if ((boolean)receipt.get("replied")) return Map.of("status","ok");
        try {
            UUID id=(UUID)receipt.get("conversation_id");
            if (id==null) {
                Upload upload;
                if (message.has("text")) upload=new Upload("text",message.get("text").asString());
                else if (message.has("document")) upload=bot.screenshot(message.get("document"));
                else if (message.has("photo") && !message.get("photo").isEmpty()) {
                    var photo=message.get("photo");
                    upload=bot.screenshot(photo.get(photo.size()-1));
                } else return Map.of("status","ignored");
                id=conversations.create(upload,"telegram");
                db.update("UPDATE core.telegram_updates SET conversation_id=? WHERE update_id=?",id,uid);
            }
            var verdict=conversations.analyze(id);
            bot.reply(chat,"Conversation Shield · "+verdict.score()+"/100 · "+verdict.stage()+"\n"+
                Conversations.str(verdict.frames().getLast().label(),"explanation_en")+"\n"+web+"/?conversation="+id);
        } catch (ResponseStatusException e) {
            if (e.getStatusCode().value()!=422) throw e;
            bot.reply(chat,"Please send synthetic chat text or the reviewed PNG as a file, preserving its original bytes.");
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Intake unavailable");
        }
        db.update("UPDATE core.telegram_updates SET replied=true WHERE update_id=?",uid);
        return Map.of("status","ok");
    }
}
