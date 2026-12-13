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
}
