package top.itfswl.sevendg.service.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import top.itfswl.sevendg.config.SevenDayProperties;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SevenDayHttpTransportTest {
    HttpClient client;
    HttpResponse<String> ok;
    SevenDayHttpTransport transport;
    SevenDayProperties properties;

    @BeforeEach @SuppressWarnings("unchecked") void setup() {
        client = mock(HttpClient.class); ok = mock(HttpResponse.class);
        when(ok.statusCode()).thenReturn(200);
        properties = new SevenDayProperties(); transport = new SevenDayHttpTransport(properties);
    }

    @Test void transientTimeoutRetriesTheSameQueryThenSucceeds() throws Exception {
        var request = request("/fx/ComprehensiveScore/ComprehensiveScoreListV2");
        when(client.send(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenThrow(new HttpTimeoutException("request timed out")).thenReturn(ok);
        assertSame(ok, transport.send(client, request));
        verify(client, times(2)).send(eq(request), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        assertEquals(Duration.ofSeconds(90), transport.timeout());
    }

    @Test void exhaustedTimeoutNamesEndpointWithoutLeakingToken() throws Exception {
        when(client.send(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenThrow(new HttpTimeoutException("secret-token"));
        IOException error = assertThrows(IOException.class, () -> transport.send(client,
                request("/fx/ExamInfo/List?token=secret-token")));
        assertTrue(error.getMessage().contains("/fx/ExamInfo/List"));
        assertTrue(error.getMessage().contains("3"));
        assertFalse(error.getMessage().contains("secret-token"));
        verify(client, times(3)).send(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
    }

    @Test @SuppressWarnings("unchecked") void retriesGatewayButNotAuthorizationErrors() throws Exception {
        HttpResponse<String> gateway = mock(HttpResponse.class);
        when(gateway.statusCode()).thenReturn(504);
        when(client.send(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any())).thenReturn(gateway, ok);
        assertSame(ok, transport.send(client, request("/fx/ExamInfo/List")));
        reset(client);
        HttpResponse<String> forbidden = mock(HttpResponse.class);
        when(forbidden.statusCode()).thenReturn(403);
        when(client.send(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any())).thenReturn(forbidden);
        assertThrows(IllegalStateException.class, () -> transport.send(client, request("/fx/ExamInfo/List")));
        verify(client).send(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
    }

    @Test void loginIsNotRetriedAndInterruptionIsPropagated() throws Exception {
        when(client.send(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any())).thenThrow(new HttpTimeoutException("timeout"));
        assertThrows(IOException.class, () -> transport.send(client, request("/fx/User/Login")));
        verify(client).send(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        reset(client);
        when(client.send(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any())).thenThrow(new InterruptedException());
        assertThrows(InterruptedException.class, () -> transport.send(client, request("/fx/ExamInfo/List")));
        verify(client).send(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
    }

    @Test void classifiesWrappedErrorsWithoutCopyingSecrets() {
        assertTrue(SevenDayHttpTransport.describe(new IOException("secret-token",
                new java.net.UnknownHostException("private"))).contains("域名解析"));
        assertTrue(SevenDayHttpTransport.describe(new java.net.http.HttpConnectTimeoutException("timeout")).contains("建立连接超时"));
        assertTrue(SevenDayHttpTransport.describe(new IOException("TLS", new javax.net.ssl.SSLHandshakeException("secret"))).contains("握手"));
        assertTrue(SevenDayHttpTransport.describe(new IOException("TLS", new java.security.cert.CertificateException("secret"))).contains("证书"));
        assertFalse(SevenDayHttpTransport.describe(new IOException("secret-token")).contains("secret"));
        assertTrue(SevenDayHttpTransport.describe(new IOException("HTTP/1.1 header parser received no bytes")).contains("响应头"));
    }

    @Test void actualJdkTunnelFailureShowsStatusAndDoesNotExposeQuery() throws Exception {
        try (var server = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
            server.setSoTimeout(4000);
            var reply = java.util.concurrent.CompletableFuture.runAsync(() -> {
                try (var socket = server.accept()) {
                    socket.setSoTimeout(4000);
                    var input = new java.io.BufferedReader(new java.io.InputStreamReader(socket.getInputStream()));
                    assertEquals("CONNECT example.test:443 HTTP/1.1", input.readLine());
                    while (!input.readLine().isEmpty()) { }
                    socket.getOutputStream().write(("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\n"
                            + "Connection: close\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
            var local = HttpClient.newBuilder().proxy(java.net.ProxySelector.of(
                    (java.net.InetSocketAddress) server.getLocalSocketAddress())).connectTimeout(Duration.ofSeconds(4)).build();
            var error = assertThrows(IOException.class, () -> transport.send(local, request("/fx/User/Login?token=secret-token")));
            reply.get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertTrue(error.getMessage().contains("CONNECT HTTP 502"), error.getMessage());
            assertTrue(error.getMessage().contains("尝试 1 次"));
            assertFalse(error.getMessage().contains("secret-token"));
        }
    }

    private HttpRequest request(String path) {
        return HttpRequest.newBuilder(URI.create("https://example.test" + path)).timeout(transport.timeout())
                .POST(HttpRequest.BodyPublishers.ofString("{}")).build();
    }
}
