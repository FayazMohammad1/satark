package satark;

import com.google.auth.oauth2.ServiceAccountCredentials;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
class FamilyChannels {
    private final Environment env;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    FamilyChannels(Environment env,ObjectMapper json) { this.env=env; this.json=json; }

    private String get(String key) { return env.getProperty(key,""); }
    private String target(String family,String key) { return get(family.toUpperCase(Locale.ROOT)+"_"+key); }
    String phone(String family) { return target(family,"PHONE"); }
    List<String> enabled(String family) {
        var channels = new ArrayList<String>();
        if (!target(family,"TELEGRAM_CHAT").isBlank() && !get("TELEGRAM_BOT_TOKEN").isBlank()) channels.add("telegram");
        if (!target(family,"FCM_TOKEN").isBlank() && !get("FCM_CREDENTIALS").isBlank() && !get("FCM_PROJECT_ID").isBlank())
            channels.add("fcm");
        if (!phone(family).isBlank() && !get("TWILIO_FROM").isBlank() && !get("TWILIO_ACCOUNT_SID").isBlank()
            && !get("TWILIO_AUTH_TOKEN").isBlank()) channels.add("voice");
        return channels;
    }

    void deliver(String channel,String family,String summary) throws IOException,InterruptedException {
        HttpRequest.Builder req = HttpRequest.newBuilder().timeout(Duration.ofSeconds(10));
        switch (channel) {
            case "telegram" -> jsonPost(req,"https://api.telegram.org/bot"+get("TELEGRAM_BOT_TOKEN")+"/sendMessage",
                Map.of("chat_id",target(family,"TELEGRAM_CHAT"),"text",summary));
            case "fcm" -> {
                var credential = ServiceAccountCredentials.fromStream(new ByteArrayInputStream(
                    get("FCM_CREDENTIALS").getBytes(StandardCharsets.UTF_8))).createScoped(List.of("https://www.googleapis.com/auth/firebase.messaging"));
                req.header("Authorization","Bearer "+credential.refreshAccessToken().getTokenValue());
                jsonPost(req,"https://fcm.googleapis.com/v1/projects/"+get("FCM_PROJECT_ID")+"/messages:send",
                    Map.of("message",Map.of("token",target(family,"FCM_TOKEN"),"notification",Map.of("title","Satark family alert","body",summary))));
            }
            case "voice" -> {
                String sid=get("TWILIO_ACCOUNT_SID");
                String auth=Base64.getEncoder().encodeToString((sid+":"+get("TWILIO_AUTH_TOKEN")).getBytes(StandardCharsets.UTF_8));
                // Summary contains only server-selected stages, account names and numeric scores.
                String xml="<Response><Say>"+summary.replace("&","&amp;").replace("<","&lt;")+"</Say></Response>";
                String body="To="+encode(phone(family))+"&From="+encode(get("TWILIO_FROM"))+"&Twiml="+encode(xml);
                req.uri(URI.create("https://api.twilio.com/2010-04-01/Accounts/"+sid+"/Calls.json"))
                    .header("Authorization","Basic "+auth).header("Content-Type","application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            }
            default -> throw new IllegalArgumentException("Unknown delivery channel");
        }
        var response=http.send(req.build(),HttpResponse.BodyHandlers.discarding());
        if (response.statusCode()/100 != 2) throw new IOException("Provider declined delivery");
    }

    private String encode(String value) { return java.net.URLEncoder.encode(value,StandardCharsets.UTF_8); }
    private void jsonPost(HttpRequest.Builder req,String url,Object body) {
        req.uri(URI.create(url)).header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
    }
}
