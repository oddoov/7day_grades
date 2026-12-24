package top.itfswl.sevendg.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProxyDirectoryTest {
    @TempDir Path folder;
    private final HttpClient http = mock(HttpClient.class);
    private final List<String> approved = List.of("192.0.2.1:8080");
    private final ProxyDirectory.Query query = new ProxyDirectory.Query(3, "cn", 800, null, null);
    private ProxyDirectory directory;

    @BeforeEach void setup() throws Exception {
        Path file = Files.writeString(folder.resolve("test.key"), "fake-test-key\n");
        directory = new ProxyDirectory(new ObjectMapper(), file, http);
    }

    @SuppressWarnings("unchecked")
    private void reply(int status, String body) throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        when(http.send(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any())).thenReturn(response);
    }

    @Test void keyCanBeReplacedAndDeletedWithoutReturningIt() throws Exception {
        assertTrue(directory.status().configured());
        var status = directory.updateKey("replacement-key");
        assertEquals("{\"configured\":true}", new ObjectMapper().writeValueAsString(status));
        assertThrows(IllegalArgumentException.class, () -> directory.updateKey("  "));
        assertThrows(IllegalArgumentException.class, () -> directory.updateKey("x\ny"));
        assertEquals("replacement-key", Files.readString(folder.resolve("test.key")));
        assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(
                Files.getPosixFilePermissions(folder.resolve("test.key"))));
        assertFalse(directory.clearKey().configured());
        assertFalse(Files.exists(folder.resolve("test.key")));
    }

    @Test void allowedNetworkOnlyMatchesApprovedPortAndScope() throws Exception {
        var rules = List.of("192.0.2.0/28:8080");
        reply(200, """
                {"code":200,"data":{"proxies":["192.0.2.4:8080","192.0.2.16:8080","192.0.2.4:8081"]}}
                """);
        var result = directory.fetch(query, rules);
        assertEquals(List.of("192.0.2.4:8080"), result.endpoints());
        assertFalse(SevenDayRoutes.permitted("192.0.2.4.example:8080", rules));
        assertFalse(SevenDayRoutes.validNetwork("192.0.2.0/0:8080"));
        assertFalse(SevenDayRoutes.validNetwork("999.0.2.0/24:8080"));
        var settings = new SevenDayRoutes.Settings(0, "192.0.2.4:8080",
                List.of(new SevenDayRoutes.Profile("192.0.2.4:8080", "节点 192.0.2.4-8080")));
        SevenDayRoutes.validate(settings, rules);
        assertThrows(IllegalArgumentException.class, () -> SevenDayRoutes.validate(settings, List.of()));
    }

    @Test void approvedMatchesSeparatedFromPreview() throws Exception {
        reply(200, """
                {"code":200,"data":{"proxies":["192.0.2.1:8080","192.0.2.2:8080","192.0.2.1:8080"],"remaining":14}}
                """);
        assertEquals(new ProxyDirectory.Result(approved, 3, 14, List.of("192.0.2.2:8080")), directory.fetch(query, approved));
        var request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), any());
        assertEquals("https://proxy.h-acker.cc/api/get_proxy?protocol=http&distinct=0&count=3&country_code=CN&max_latency=800",
                request.getValue().uri().toString());
        assertEquals("Bearer fake-test-key", request.getValue().headers().firstValue("Authorization").orElseThrow());
    }

    @Test void missingAllowlistStillAllowsDirectoryPreview() throws Exception {
        reply(200, """
                {"code":200,"data":{"proxies":["192.0.2.1:8080"],"remaining":9}}
                """);
        assertEquals(new ProxyDirectory.Result(List.of(), 1, 9, approved), directory.fetch(query, List.of()));
        assertFalse(SevenDayRoutes.permitted(approved.get(0), List.of()));
    }

    @Test void supportsProviderHttpsFilterWithoutChangingApiSecurity() throws Exception {
        reply(200, "{\"code\":200,\"data\":{\"proxies\":[]}}");
        directory.fetch(new ProxyDirectory.Query(5, "", null, "HTTPS", true), approved);
        var request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), any());
        assertEquals("https://proxy.h-acker.cc/api/get_proxy?protocol=https&distinct=1&count=5",
                request.getValue().uri().toString());
    }

    @Test void invalidInputDoesNotSpendQuota() {
        assertThrows(IllegalArgumentException.class, () -> directory.fetch(new ProxyDirectory.Query(31, "", null, "http", false), approved));
        assertThrows(IllegalArgumentException.class, () -> directory.fetch(new ProxyDirectory.Query(2, "AA&x=1", null, "http", false), approved));
        assertThrows(IllegalArgumentException.class, () -> directory.fetch(new ProxyDirectory.Query(1, "", null, "http&x=1", true), approved));
        verifyNoInteractions(http);
    }

    @Test void quotaIsReportedWithoutRepeatingRequest() throws Exception {
        reply(429, "{\"retry_after\":17}");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> directory.fetch(query, approved)).getMessage().contains("17 秒"));
        verify(http, times(1)).send(any(), any());
    }

    @Test void noRemoteMessageOrKeyInFailure() throws Exception {
        reply(200, "{\"code\":401,\"message\":\"fake-test-key\"}");
        String message = assertThrows(IllegalArgumentException.class, () -> directory.fetch(query, approved)).getMessage();
        assertTrue(message.contains("鉴权"));
        assertFalse(message.contains("fake-test-key"));
    }

    @Test void htmlResponseIsNotAnEmptyList() throws Exception {
        reply(200, "<html>verification</html>");
        assertThrows(IllegalArgumentException.class, () -> directory.fetch(query, approved));
    }
}
