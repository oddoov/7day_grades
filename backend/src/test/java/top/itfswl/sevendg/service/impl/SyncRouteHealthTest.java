package top.itfswl.sevendg.service.impl;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ConnectException;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SyncRouteHealthTest {
    final SevenDayRoutes routes = mock(SevenDayRoutes.class);
    final ProxyDirectory directory = mock(ProxyDirectory.class);
    final SyncRouteHealth health = spy(new SyncRouteHealth(routes, directory, "https://school.example"));
    final List<String> allowed = List.of("192.0.2.0/24:3128");
    final String primary = "192.0.2.1:3128";
    final String backup = "192.0.2.2:3128";
    final Consumer<String> log = line -> {};

    private SevenDayRoutes.Session setup() {
        var session = SevenDayRoutes.session(new SevenDayRoutes.Settings(1, primary,
                List.of(new SevenDayRoutes.Profile(primary, "school"))), "", allowed);
        when(routes.open()).thenReturn(session);
        when(routes.view()).thenReturn(new SevenDayRoutes.View(null, List.of(primary), "", true, allowed));
        when(routes.approved()).thenReturn(allowed);
        when(directory.status()).thenReturn(new ProxyDirectory.KeyStatus(true));
        when(directory.fetch(new ProxyDirectory.Query(5, "CN", 500, "http", true), allowed))
                .thenReturn(new ProxyDirectory.Result(List.of(primary, backup, backup, "192.0.2.3:3128", "192.0.2.4:3128"),
                        5, 20, List.of("192.0.2.5:3128")));
        return session;
    }

    @Test void defaultAndDirectNeverQueryTheDirectory() throws Exception {
        for (var id : List.of("direct", "default")) {
            var session = SevenDayRoutes.session(new SevenDayRoutes.Settings(0, id, List.of()), "https://school.example", List.of());
            when(routes.open()).thenReturn(session);
            assertSame(session, health.beforeLogin(log));
        }
        verifyNoInteractions(directory);
    }

    @Test void healthyPrimaryDoesNotSpendQuota() throws Exception {
        var primarySession = setup();
        doReturn(true).when(health).reachable(any(), any(), anyBoolean());
        assertSame(primarySession, health.beforeLogin(log));
        verify(directory, never()).fetch(any(), any());
    }

    @Test void offlinePrimaryUsesOneAuthorizedAlternativeForThisTaskOnly() throws Exception {
        var primarySession = setup();
        doReturn(false, true).when(health).reachable(any(), any(), anyBoolean());
        var selected = health.beforeLogin(log);
        assertEquals(backup, selected.endpoint());
        assertNotSame(primarySession.http().cookieHandler().orElseThrow(), selected.http().cookieHandler().orElseThrow());
        verify(directory, times(1)).fetch(any(), any());
        verify(routes, never()).save(any());
    }

    @Test void failuresAreBoundedAndCancellationPropagates() throws Exception {
        setup();
        doReturn(false).when(health).reachable(any(), any(), anyBoolean());
        assertThrows(IllegalStateException.class, () -> health.beforeLogin(log));
        verify(health, times(4)).reachable(any(), any(), anyBoolean());
        doThrow(new InterruptedException()).when(health).reachable(any(), any(), anyBoolean());
        assertThrows(InterruptedException.class, () -> health.beforeLogin(log));
        verify(directory, times(1)).fetch(any(), any());
    }

    @Test void jdkConnect400FallsBackBeforeLogin() throws Exception {
        setup();
        try (var server = new java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(4000);
            String local = "127.0.0.1:" + server.getLocalPort();
            var session = SevenDayRoutes.session(new SevenDayRoutes.Settings(1, local,
                    List.of(new SevenDayRoutes.Profile(local, "local"))), "", List.of(local));
            when(routes.open()).thenReturn(session);
            when(routes.view()).thenReturn(new SevenDayRoutes.View(null, List.of(local, backup), "", false, allowed));
            doReturn(true).when(health).reachable(argThat(s -> backup.equals(s.endpoint())), any(), anyBoolean());
            var reply = java.util.concurrent.CompletableFuture.runAsync(() -> {
                try (var socket = server.accept()) {
                    socket.setSoTimeout(4000);
                    var reader = new java.io.BufferedReader(new java.io.InputStreamReader(socket.getInputStream()));
                    assertEquals("CONNECT school.example:443 HTTP/1.1", reader.readLine());
                    while (!reader.readLine().isEmpty()) { }
                    socket.getOutputStream().write(("HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\n"
                            + "Connection: close\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                } catch (IOException ex) {
                    throw new java.io.UncheckedIOException(ex);
                }
            });
            var lines = new java.util.ArrayList<String>();
            assertEquals(backup, health.beforeLogin(lines::add).endpoint());
            reply.get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertTrue(lines.stream().anyMatch(line -> line.contains("CONNECT HTTP 400")));
            verifyNoInteractions(directory);
        }
    }

    @Test void localAuthorizedBackupPrecedesDirectoryAndRepeatsAreSkipped() throws Exception {
        setup();
        when(routes.view()).thenReturn(new SevenDayRoutes.View(null,
                List.of(primary, primary, "192.0.3.1:3128", backup), "", false, allowed));
        doReturn(false, true).when(health).reachable(any(), any(), anyBoolean());
        assertEquals(backup, health.beforeLogin(log).endpoint());
        verify(health, times(2)).reachable(any(), any(), anyBoolean());
        verifyNoInteractions(directory);
    }

    @Test void diagnosisOnlyRechecksCurrentSessionUntilRecovered() throws Exception {
        var current = setup();
        doNothing().when(health).pause(anyInt());
        doReturn(false, true).when(health).reachable(eq(current), any(), anyBoolean());
        String status = health.afterLoginFailure(current, new IOException(new ConnectException()), log);
        assertTrue(status.contains("自有站点可连通"));
        verify(health, times(2)).reachable(eq(current), any(), anyBoolean());
        verifyNoInteractions(directory);
    }

    @Test void diagnosisStopsAtThreeAndNeverRunsOnDenial() throws Exception {
        var current = setup();
        doNothing().when(health).pause(anyInt());
        doReturn(false).when(health).reachable(any(), any(), anyBoolean());
        assertEquals("", health.afterLoginFailure(current, new IOException("Tunnel failed, got: 403"), log));
        verify(health, never()).reachable(any(), any(), anyBoolean());
        assertTrue(health.afterLoginFailure(current, new ConnectException(), log).contains("3 次"));
        verify(health, times(3)).reachable(eq(current), any(), anyBoolean());
        verifyNoInteractions(directory);
    }

    @Test void lastAllowedLocalBackupCanRecover() throws Exception {
        setup();
        when(routes.view()).thenReturn(new SevenDayRoutes.View(null, List.of(primary, backup,
                "192.0.2.3:3128", "192.0.2.4:3128", "192.0.2.5:3128", "192.0.2.6:3128"), "", false, allowed));
        doReturn(false, false, false, false, true).when(health).reachable(any(), any(), eq(true));
        assertEquals("192.0.2.5:3128", health.beforeLogin(log).endpoint());
        verify(health, times(5)).reachable(any(), any(), eq(true));
        verifyNoInteractions(directory);
    }

    @Test void badTlsAndUnsupportedTunnelDiscardOnlyThePreLoginCandidate() {
        var tls = new javax.net.ssl.SSLHandshakeException("certificate invalid");
        tls.initCause(new java.security.cert.CertificateException("invalid"));
        assertTrue(SevenDayHttpTransport.failedProxyCheck(tls));
        assertFalse(SevenDayHttpTransport.temporaryConnectivityFailure(tls));
        for (int status : List.of(400, 405, 501)) {
            var ex = new IOException("Tunnel failed, got: " + status);
            assertTrue(SevenDayHttpTransport.failedProxyCheck(ex));
            assertFalse(SevenDayHttpTransport.temporaryConnectivityFailure(ex));
        }
    }

    @Test void deniedAndUntrustedConnectionsAreNotRetried() {
        assertTrue(SevenDayHttpTransport.failedProxyCheck(new IOException("Tunnel failed, got: 400")));
        assertFalse(SevenDayHttpTransport.temporaryConnectivityFailure(new IOException("HTTP 400")));
        for (int status : List.of(401, 403, 407, 429)) {
            assertFalse(SevenDayHttpTransport.failedProxyCheck(new IOException("Tunnel failed, got: " + status)));
            assertFalse(SevenDayHttpTransport.temporaryConnectivityFailure(new IOException("Tunnel failed, got: " + status)));
        }
        assertFalse(SevenDayHttpTransport.temporaryConnectivityFailure(
                new IOException(new java.security.cert.CertificateException("invalid"))));
        assertFalse(SevenDayHttpTransport.temporaryConnectivityFailure(new IOException("unknown")));
        assertTrue(SevenDayHttpTransport.temporaryConnectivityFailure(new IOException(new ConnectException())));
        assertTrue(SevenDayHttpTransport.temporaryConnectivityFailure(new IOException("Tunnel failed, got: 502")));
    }
}
