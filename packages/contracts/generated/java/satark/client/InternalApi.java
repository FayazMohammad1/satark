package satark.client;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
public record InternalApi(RestClient http) {
  public JsonNode normalize(Object body) {
    return http.post().uri("/internal/normalize").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode label(Object body) {
    return http.post().uri("/internal/label").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode health() {
    return http.get().uri("/internal/health").retrieve().body(JsonNode.class);
  }
  public JsonNode assessRisk(Object body) {
    return http.post().uri("/internal/assess").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
  public JsonNode transcribeClip(Object body) {
    return http.post().uri("/internal/transcribe").contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
  }
}
