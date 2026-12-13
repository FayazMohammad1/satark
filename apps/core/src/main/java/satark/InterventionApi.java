package satark;

import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
class InterventionApi {
    record Invite(String username) {}
    record Conversation(UUID id) {}
    record PaymentInput(UUID conversationId, String payee, boolean startCooldown) {}
    final Sessions sessions;
    final Interventions service;
    InterventionApi(Sessions sessions, Interventions service) { this.sessions=sessions; this.service=service; }
    static final Map<String,String> OK = Map.of("status","ok");

    @GetMapping("/api/contacts") List<Interventions.Contact> contacts(HttpServletRequest req) {
        return service.contacts(sessions.account(req).username());
    }
    @PostMapping("/api/contacts") Map<String,String> invite(HttpServletRequest req,@RequestBody Invite input) {
        service.invite(sessions.require(req,"citizen"),input.username()); return OK;
    }
    @PostMapping("/api/contacts/{id}/accept") Map<String,String> accept(HttpServletRequest req,@PathVariable UUID id) {
        service.consent(sessions.require(req,"family"),id,true); return OK;
    }
    @PostMapping("/api/contacts/{id}/revoke") Map<String,String> revoke(HttpServletRequest req,@PathVariable UUID id) {
        service.consent(sessions.account(req).username(),id,false); return OK;
    }
    @GetMapping("/api/alerts/family") List<Interventions.Alert> inbox(HttpServletRequest req) {
        return service.alerts(sessions.require(req,"family"));
    }
    @PostMapping("/api/alerts/family") Map<String,String> notify(HttpServletRequest req,@RequestBody Conversation input) {
        service.request(sessions.require(req,"citizen"),input.id()); return OK;
    }
    @PostMapping("/api/alerts/{id}/ack") Map<String,String> ack(HttpServletRequest req,@PathVariable UUID id) {
        service.acknowledge(sessions.require(req,"family"),id); return OK;
    }
    @PostMapping("/api/risk/check-payment") Interventions.Payment check(HttpServletRequest req,@RequestBody PaymentInput input) {
        return service.check(sessions.require(req,"citizen"),input.conversationId(),input.payee(),input.startCooldown());
    }
}
