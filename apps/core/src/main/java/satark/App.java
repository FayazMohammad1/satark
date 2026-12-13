package satark;

import java.net.http.HttpClient;
import java.time.Duration;
import org.slf4j.MDC;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import satark.client.InternalApi;

@org.springframework.scheduling.annotation.EnableScheduling
@SpringBootApplication
public class App {
    public static void main(String[] args) { SpringApplication.run(App.class, args); }

    @Bean InternalApi ai(@Value("${AI_URL}") String url) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(120));
        return new InternalApi(RestClient.builder().baseUrl(url).requestFactory(factory)
            .requestInterceptor((request, body, next) -> {
                String id = MDC.get("request_id");
                if (id != null) request.getHeaders().set("X-Request-Id", id);
                return next.execute(request, body);
            }).build());
    }
}
