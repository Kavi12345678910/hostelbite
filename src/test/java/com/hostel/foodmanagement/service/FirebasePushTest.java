package com.hostel.foodmanagement.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.hostel.foodmanagement.repository.DeviceRepository;
import com.hostel.foodmanagement.repository.NotificationRepository.Delivery;
import java.io.IOException;
import java.net.http.*;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FirebasePushTest {
    @Test
    @SuppressWarnings("unchecked")
    void continuesAfterNetworkFailureAndRemovesOnlyUnregisteredDevices() throws Exception {
        var devices=mock(DeviceRepository.class);
        var http=mock(HttpClient.class);
        var credentials=mock(GoogleCredentials.class);
        when(credentials.getAccessToken()).thenReturn(new AccessToken("test-access",null));
        var event=new Delivery(42,LocalDateTime.now());
        when(devices.devices(event)).thenReturn(List.of(new DeviceRepository.Device(1,"offline"),
                new DeviceRepository.Device(2,"gone"),new DeviceRepository.Device(3,"valid")));
        HttpResponse<String> missing=mock(HttpResponse.class);
        when(missing.statusCode()).thenReturn(404);
        when(missing.body()).thenReturn("{\"errorCode\":\"UNREGISTERED\"}");
        HttpResponse<String> success=mock(HttpResponse.class);
        when(success.statusCode()).thenReturn(200);
        when(http.send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class)))
                .thenThrow(new IOException("offline")).thenReturn(missing).thenReturn(success);
        var push=new FirebasePush("test-app",devices,new ObjectMapper(),credentials,http);
        try {
            push.send(event);
            verify(devices).remove(2,"gone");
            verify(devices,never()).remove(eq(1L),anyString());
            verify(devices,never()).remove(eq(3L),anyString());
            var requests=ArgumentCaptor.forClass(HttpRequest.class);
            verify(http,times(3)).send(requests.capture(),any(HttpResponse.BodyHandler.class));
            assertThat(requests.getValue().uri().toString()).isEqualTo("https://fcm.googleapis.com/v1/projects/test-app/messages:send");
            assertThat(requests.getValue().method()).isEqualTo("POST");
        } finally { push.close(); }
    }
}
