package top.itfswl.sevendg.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import top.itfswl.sevendg.config.SevenDayProperties;

import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class SevenDayRoutes {
    private static final String OFFICIAL = "https://fx.7net.cc";
    private static final Path APPROVED = Path.of("config", "seven-day-proxies.txt");
    private final SevenDayProperties properties;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public record Profile(String endpoint, String name) {}
    public record Settings(long revision, String active, List<Profile> profiles) {}
    public record View(Settings settings, List<String> approved, String defaultUrl, boolean hasNetworks, List<String> webRules) {}
    public record RulesUpdate(long revision, List<String> rules) {}
    private record Stored(Settings settings, List<String> webRules) {}
    record Session(String baseUrl, String name, HttpClient http, String endpoint) {}

    private Stored read() {
        return db.queryForObject("SELECT revision, active_route, profiles, web_rules FROM seven_day_routes WHERE id=1",
                (rs, row) -> {
                    try {
                        var settings = new Settings(rs.getLong(1), rs.getString(2),
                                List.of(json.readValue(rs.getString(3), Profile[].class)));
                        String rules = rs.getString(4);
                        return new Stored(settings, rules == null ? List.of() : rules.lines().toList());
                    } catch (JsonProcessingException e) {
                        throw new IllegalStateException("七天线路配置读取失败", e);
                    }
                });
    }

    static boolean validEndpoint(String value) {
        if (value == null || value.length() > 260 || !value.matches("[a-zA-Z0-9.-]+:[0-9]{1,5}")) return false;
        URI uri = URI.create("http://" + value);
        return uri.getHost() != null && uri.getPort() > 0 && uri.getPort() <= 65535;
    }

    static boolean validNetwork(String rule) {
        if (!rule.matches("[0-9.]+/(2[4-9]|3[0-2]):[1-9][0-9]{0,4}")) return false;
        return ipv4(rule.substring(0, rule.indexOf('/'))) && Integer.parseInt(rule.substring(rule.indexOf(':') + 1)) <= 65535;
    }

    private static boolean ipv4(String address) {
        String[] parts = address.split("\\.", -1);
        if (parts.length != 4) return false;
        for (String part : parts) {
            if (!part.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(part) > 255) return false;
        }
        return true;
    }

    static boolean permitted(String endpoint, List<String> rules) {
        if (!validEndpoint(endpoint)) return false;
        if (rules.contains(endpoint)) return true;
        int colon = endpoint.indexOf(':');
        String address = endpoint.substring(0, colon);
        if (!ipv4(address)) return false;
        for (String rule : rules) {
            if (validNetwork(rule) && rule.endsWith(endpoint.substring(colon))
                    && new IpAddressMatcher(rule.substring(0, rule.indexOf(':'))).matches(address)) return true;
        }
        return false;
    }

    private List<String> serverRules() {
        if (Files.notExists(APPROVED)) return List.of();
        try {
            return Files.readAllLines(APPROVED).stream().map(String::trim)
                    .filter(rule -> validEndpoint(rule) || validNetwork(rule)).distinct().toList();
        } catch (IOException e) {
            throw new IllegalStateException("无法读取服务器代理清单", e);
        }
    }

    private List<String> combined(List<String> webRules) {
        return java.util.stream.Stream.concat(serverRules().stream(), webRules.stream()).distinct().toList();
    }

    public List<String> approved() {
        return combined(read().webRules());
    }

    public View view() {
        Stored stored = read();
        return view(stored.settings(), stored.webRules());
    }

    private View view(Settings settings, List<String> webRules) {
        List<String> rules = combined(webRules);
        var endpoints = new java.util.LinkedHashSet<String>();
        rules.stream().filter(SevenDayRoutes::validEndpoint).forEach(endpoints::add);
        settings.profiles().stream().map(Profile::endpoint).filter(p -> permitted(p, rules)).forEach(endpoints::add);
        return new View(settings, List.copyOf(endpoints), properties.getBaseUrl(),
                rules.stream().anyMatch(SevenDayRoutes::validNetwork), webRules);
    }

    // Web-managed proxies are restricted to public IPv4 addresses; private infrastructure stays server-managed.
    static boolean validWebRule(String rule) {
        if (rule == null || rule.length() > 25 || !rule.matches("[0-9.]+(/[0-9]{2})?:[1-9][0-9]{0,4}")) return false;
        int split = rule.contains("/") ? rule.indexOf('/') : rule.indexOf(':');
        String ip = rule.substring(0, split);
        if (!ipv4(ip) || !(validEndpoint(rule) || validNetwork(rule))) return false;
        String[] parts = ip.split("\\.");
        int a = Integer.parseInt(parts[0]), b = Integer.parseInt(parts[1]), c = Integer.parseInt(parts[2]);
        if (a == 0 || a == 10 || a == 127 || a >= 224 || (a == 100 && b >= 64 && b <= 127)
                || (a == 169 && b == 254) || (a == 172 && b >= 16 && b <= 31)
                || (a == 192 && (b == 168 || (b == 0 && (c == 0 || c == 2)) || (b == 88 && c == 99)))
                || (a == 198 && (b == 18 || b == 19 || (b == 51 && c == 100)))
                || (a == 203 && b == 0 && c == 113)) return false;
        if (!rule.contains("/")) return true;
        int prefix = Integer.parseInt(rule.substring(split + 1, rule.indexOf(':')));
        return Integer.parseInt(parts[3]) % (1 << (32 - prefix)) == 0;
    }

    public View saveRules(RulesUpdate update) {
        if (update == null || update.rules() == null || update.rules().size() > 64)
            throw new IllegalArgumentException("最多登记 64 条授权规则");
        for (int i = 0; i < update.rules().size(); i++) {
            if (!validWebRule(update.rules().get(i)))
                throw new IllegalArgumentException("第 " + (i + 1) + " 行无效，请填自有公网 IPv4:端口或规范网段（/24 至 /32）:端口");
        }
        List<String> rules = update.rules().stream().distinct().toList();
        Settings current = read().settings();
        if (!Set.of("default","direct").contains(current.active()) && !permitted(current.active(), combined(rules)))
            throw new IllegalArgumentException("当前线路仍在使用该授权，请先切换至其他线路");
        int changed = db.update("UPDATE seven_day_routes SET revision=revision+1, web_rules=? WHERE id=1 AND revision=?",
                String.join("\n", rules), update.revision());
        if (changed != 1) throw new IllegalArgumentException("线路已更新，请刷新后重试");
        return view(new Settings(update.revision()+1, current.active(), current.profiles()), rules);
    }

    static void validate(Settings settings, List<String> approved) {
        if (settings == null || settings.profiles() == null || settings.profiles().size() > 32) {
            throw new IllegalArgumentException("最多保存 32 条代理线路");
        }
        Set<String> keys = new HashSet<>(Set.of("default", "direct"));
        Set<String> names = new HashSet<>(Set.of("服务器默认", "七天直连"));
        for (Profile p : settings.profiles()) {
            if (p == null || !permitted(p.endpoint(), approved) || !keys.add(p.endpoint())) {
                throw new IllegalArgumentException("线路重复或不在服务器许可清单内");
            }
            if (p.name() == null || !p.name().matches("[\\p{L}\\p{N} _.-]{1,32}")
                    || !p.name().equals(p.name().strip()) || !names.add(p.name())) {
                throw new IllegalArgumentException("线路名称不能重复，仅支持文字、数字、空格、点、下划线和短横线");
            }
        }
        if (!keys.contains(settings.active())) throw new IllegalArgumentException("请选择有效线路");
    }

    public View save(Settings settings) {
        Stored stored = read();
        List<String> allowed = combined(stored.webRules());
        Settings previous = stored.settings();
        // Revoked profiles may remain visible until deleted, but can never be activated.
        if (settings != null && !"default".equals(settings.active()) && !"direct".equals(settings.active())
                && !permitted(settings.active(), allowed)) {
            throw new IllegalArgumentException("该线路已停用，请选择其他线路");
        }
        var known = new java.util.ArrayList<>(allowed);
        previous.profiles().forEach(profile -> known.add(profile.endpoint()));
        validate(settings, known);
        try {
            int changed = db.update("UPDATE seven_day_routes SET revision=revision+1, active_route=?, profiles=? WHERE id=1 AND revision=?",
                    settings.active(), json.writeValueAsString(settings.profiles()), settings.revision());
            if (changed != 1) throw new IllegalArgumentException("线路已被其他管理员更新，请刷新后重试");
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("保存线路失败", ex);
        }
        return view(new Settings(settings.revision() + 1, settings.active(), settings.profiles()), stored.webRules());
    }

    Session open() {
        Stored stored = read();
        Settings settings = stored.settings();
        return session(settings, properties.getBaseUrl(),
                Set.of("default", "direct").contains(settings.active()) ? List.of() : combined(stored.webRules()));
    }

    static Session session(Settings settings, String defaultUrl, List<String> approved) {
        var builder = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER))
                .connectTimeout(Duration.ofSeconds(20));
        if ("default".equals(settings.active())) return new Session(defaultUrl, "服务器默认", builder.build(), null);
        if ("direct".equals(settings.active())) {
            return new Session(OFFICIAL, "七天直连", builder.proxy(HttpClient.Builder.NO_PROXY).build(), null);
        }
        Profile profile = settings.profiles().stream().filter(p -> p.endpoint().equals(settings.active()))
                .findFirst().orElseThrow(() -> new IllegalStateException("当前代理线路不存在"));
        if (!permitted(profile.endpoint(), approved)) {
            throw new IllegalStateException("当前线路已不在服务器许可清单，请管理员切换七天线路");
        }
        URI proxy = URI.create("http://" + profile.endpoint());
        builder.proxy(ProxySelector.of(InetSocketAddress.createUnresolved(proxy.getHost(), proxy.getPort())));
        return new Session(OFFICIAL, profile.name(), builder.build(), profile.endpoint());
    }
}
