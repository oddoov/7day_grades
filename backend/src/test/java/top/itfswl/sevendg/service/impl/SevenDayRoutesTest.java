package top.itfswl.sevendg.service.impl;

import org.junit.jupiter.api.Test;
import java.net.Proxy;
import java.net.URI;
import java.util.List;
import top.itfswl.sevendg.service.impl.SevenDayRoutes.Profile;
import top.itfswl.sevendg.service.impl.SevenDayRoutes.Settings;
import static org.junit.jupiter.api.Assertions.*;

class SevenDayRoutesTest {
    private static final String DEFAULT = "https://school.example";
    private static final String ENDPOINT = "egress.example:3128";
    private static final List<String> APPROVED = List.of(ENDPOINT);
    private static final List<Profile> PROFILES = List.of(new Profile(ENDPOINT, "机房 A"));
    private static final URI TARGET = URI.create("https://fx.7net.cc");

    @Test void defaultPreservesDeploymentAndDirectUsesOfficialHost() {
        var original = SevenDayRoutes.session(new Settings(0, "default", List.of()), DEFAULT, List.of());
        assertEquals(DEFAULT, original.baseUrl());
        var direct = SevenDayRoutes.session(new Settings(1, "direct", List.of()), DEFAULT, List.of());
        assertEquals(TARGET.toString(), direct.baseUrl());
        assertEquals(List.of(Proxy.NO_PROXY), direct.http().proxy().orElseThrow().select(TARGET));
    }

    @Test void approvedRouteUsesTunnelAndSeparateCookies() {
        var settings = new Settings(1, ENDPOINT, PROFILES);
        SevenDayRoutes.validate(settings, APPROVED);
        var session = SevenDayRoutes.session(settings, DEFAULT, APPROVED);
        assertEquals(TARGET.toString(), session.baseUrl());
        var proxy = session.http().proxy().orElseThrow().select(TARGET).get(0);
        assertEquals(Proxy.Type.HTTP, proxy.type());
        assertTrue(proxy.address().toString().contains("egress.example"));
        assertNotSame(session.http().cookieHandler().orElseThrow(),
                SevenDayRoutes.session(settings, DEFAULT, APPROVED).http().cookieHandler().orElseThrow());
        assertThrows(IllegalStateException.class, () -> SevenDayRoutes.session(settings, DEFAULT, List.of()));
        assertEquals("机房 A", session.name());
    }

    @Test void rejectInvalidOrDuplicateProfiles() {
        for (String invalid : List.of("https://foo.example", "user:secret@host:80", "example:0", "example:65536",
                "a:1234/path", "a:80?key=x", "host:3128\n")) assertFalse(SevenDayRoutes.validEndpoint(invalid));
        assertThrows(IllegalArgumentException.class, () -> SevenDayRoutes.validate(new Settings(0, ENDPOINT, PROFILES), List.of()));
        assertThrows(IllegalArgumentException.class, () -> SevenDayRoutes.validate(new Settings(0, ENDPOINT, List.of()), APPROVED));
        assertThrows(IllegalArgumentException.class, () -> SevenDayRoutes.validate(
                new Settings(0, ENDPOINT, List.of(PROFILES.get(0), PROFILES.get(0))), APPROVED));
    }
}
