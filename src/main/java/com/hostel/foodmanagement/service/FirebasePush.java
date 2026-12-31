package com.hostel.foodmanagement.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import com.hostel.foodmanagement.repository.DeviceRepository;
import com.hostel.foodmanagement.repository.NotificationRepository.Delivery;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@ConditionalOnProperty(name="hostel.push.enabled",havingValue="true")
public class FirebasePush {
    private static final Logger log=LoggerFactory.getLogger(FirebasePush.class);
    private final DeviceRepository devices;
    private final ObjectMapper json;
    private final GoogleCredentials credentials;
    private final URI endpoint;
    private final HttpClient http;
    private final ExecutorService worker=new ThreadPoolExecutor(1,2,30,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(100),Thread.ofPlatform().daemon().name("hostel-push-",0).factory());

    @Autowired
    public FirebasePush(PushSettings config,DeviceRepository devices,ObjectMapper json) throws IOException {
        this(config.projectId(),devices,json,credentials(config),
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
    }

    FirebasePush(String project,DeviceRepository devices,ObjectMapper json,GoogleCredentials credentials,HttpClient http) {
        this.devices=devices;
        this.json=json;
        this.credentials=credentials;
        this.http=http;
        endpoint=URI.create("https://fcm.googleapis.com/v1/projects/"+project+"/messages:send");
    }

    private static GoogleCredentials credentials(PushSettings config) throws IOException {
        if (config.web().values().stream().anyMatch(String::isBlank) || config.credentials().isBlank()
                || !config.projectId().matches("[a-z0-9-]+"))
            throw new IllegalStateException("Complete the Firebase Web and service account settings before enabling push.");
        try (var stream=Files.newInputStream(Path.of(config.credentials()))) {
            return ServiceAccountCredentials.fromStream(stream)
                    .createScoped(List.of("https://www.googleapis.com/auth/firebase.messaging"));
        }
    }

    // Push is a best-effort hint. Only committed inbox records can trigger it.
    @TransactionalEventListener
    public void delivered(Delivery event) {
        try {
            worker.execute(()->send(event));
        } catch (RejectedExecutionException e) {
            log.warn("Push queue full; notification {} remains in the inbox",event.id());
        }
    }

    void send(Delivery event) {
        for (var device:devices.devices(event)) {
            try {
                credentials.refreshIfExpired();
                var payload=Map.of("message",Map.of("token",device.token(),"data",Map.of("event",Long.toString(event.id())),
                        "webpush",Map.of("headers",Map.of("TTL","300"))));
                var request=HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(10))
                        .header("Authorization","Bearer "+credentials.getAccessToken().getTokenValue())
                        .header("Content-Type","application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload))).build();
                var response=http.send(request,HttpResponse.BodyHandlers.ofString());
                if (response.statusCode()==404 && response.body().contains("\"UNREGISTERED\""))
                    devices.remove(device.user(),device.token());
                else if (response.statusCode()!=200)
                    log.warn("Firebase returned HTTP {} for notification {}",response.statusCode(),event.id());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (IOException | RuntimeException e) {
                log.warn("Push delivery unavailable for notification {} ({})",event.id(),e.getClass().getSimpleName());
            }
        }
    }

    @PreDestroy
    void close() {
        worker.shutdownNow();
        http.shutdownNow();
    }
}
