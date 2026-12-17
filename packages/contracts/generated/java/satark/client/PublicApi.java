package satark.client;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
public record PublicApi(RestClient http) {
  public JsonNode importChat(Object body) {
    return http.post().uri("/api/conversations/import").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode analyze(String id) {
    return http.post().uri("/api/conversations/{id}/analyze", id).retrieve().body(JsonNode.class);
  }
  public void stream(String id, java.util.function.Consumer<String> onData) {
    http.get().uri("/api/conversations/{id}/stream", id).exchange((request, response) -> {
      if (!response.getStatusCode().is2xxSuccessful()) throw new java.io.IOException("Stream unavailable");
      var reader = new java.io.BufferedReader(new java.io.InputStreamReader(response.getBody(), java.nio.charset.StandardCharsets.UTF_8));
      reader.lines().filter(line -> line.startsWith("data:")).forEach(line -> onData.accept(line.substring(5).stripLeading()));
      return null;
    });
  }
  public JsonNode health() {
    return http.get().uri("/api/health").retrieve().body(JsonNode.class);
  }
  public JsonNode telegram(Object body) {
    return http.post().uri("/webhooks/telegram").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode signIn(Object body) {
    return http.post().uri("/api/session/login").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode account() {
    return http.get().uri("/api/session").retrieve().body(JsonNode.class);
  }
  public JsonNode signOut() {
    return http.post().uri("/api/session/logout").retrieve().body(JsonNode.class);
  }
  public JsonNode contacts() {
    return http.get().uri("/api/contacts").retrieve().body(JsonNode.class);
  }
  public JsonNode inviteContact(Object body) {
    return http.post().uri("/api/contacts").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode acceptContact(String id) {
    return http.post().uri("/api/contacts/{id}/accept", id).retrieve().body(JsonNode.class);
  }
  public JsonNode revokeContact(String id) {
    return http.post().uri("/api/contacts/{id}/revoke", id).retrieve().body(JsonNode.class);
  }
  public JsonNode familyAlerts() {
    return http.get().uri("/api/alerts/family").retrieve().body(JsonNode.class);
  }
  public JsonNode requestFamilyAlert(Object body) {
    return http.post().uri("/api/alerts/family").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode acknowledge(String id) {
    return http.post().uri("/api/alerts/{id}/ack", id).retrieve().body(JsonNode.class);
  }
  public JsonNode checkPayment(Object body) {
    return http.post().uri("/api/risk/check-payment").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode pairMobileDevice(Object body) {
    return http.post().uri("/api/mobile/devices/pair").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode revokeMobileDevice(String id) {
    return http.post().uri("/api/mobile/devices/{id}/revoke", id).retrieve().body(JsonNode.class);
  }
  public JsonNode mobileFeedback(Object body) {
    return http.post().uri("/api/mobile/feedback").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode ingestMobileSignal(Object body) {
    return http.post().uri("/api/mobile/signals").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode assessRisk(Object body) {
    return http.post().uri("/api/mobile/assess").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode transcribeClip(Object body) {
    return http.post().uri("/api/mobile/transcribe").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode reviewCall(Object body) {
    return http.post().uri("/api/mobile/review-call").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode analyseCallClip(Object body) {
    return http.post().uri("/api/mobile/call-clip").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode reviewRecording(Object body) {
    return http.post().uri("/api/mobile/recording-review").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode recentCalls(String id) {
    return http.get().uri("/api/mobile/devices/{id}/calls", id).retrieve().body(JsonNode.class);
  }
}
