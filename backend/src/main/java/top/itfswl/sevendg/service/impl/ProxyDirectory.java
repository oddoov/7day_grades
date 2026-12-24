package top.itfswl.sevendg.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

@Service
public class ProxyDirectory {
    private static final String API = "https://proxy.h-acker.cc/api/get_proxy";
    private final Path keyFile;
    private final HttpClient http;
    private final ObjectMapper json;

    @org.springframework.beans.factory.annotation.Autowired
    public ProxyDirectory(ObjectMapper json) {
        this(json, Path.of("config", "seven-day-directory.key"),
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                        .followRedirects(HttpClient.Redirect.NEVER).build());
    }

    ProxyDirectory(ObjectMapper json, Path keyFile, HttpClient http) {
        this.json = json;
        this.keyFile = keyFile;
        this.http = http;
    }

    public record Query(int count, String country, Integer maxLatency, String protocol, Boolean distinct) {}
    public record Result(List<String> endpoints, int returned, Integer remaining, List<String> previewOnly) {}
    public record KeyStatus(boolean configured) {}

    public KeyStatus status() {
        return new KeyStatus(Files.isRegularFile(keyFile) && Files.isReadable(keyFile));
    }

    public synchronized KeyStatus updateKey(String value) {
        String key = value == null ? "" : value.strip();
        if (!key.matches("[!-~]{1,4096}")) throw new IllegalArgumentException("请填写有效的 API Key 原文");
        try {
            Files.createDirectories(keyFile.getParent());
            var permissions = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"));
            Path pending = Files.createTempFile(keyFile.getParent(), ".directory-", ".tmp", permissions);
            try {
                Files.writeString(pending, key);
                Files.move(pending, keyFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(pending);
            }
            return status();
        } catch (IOException | UnsupportedOperationException ex) {
            throw new IllegalArgumentException("密钥保存失败，请检查后端对 config 目录的写入权限");
        }
    }

    public synchronized KeyStatus clearKey() {
        try {
            Files.deleteIfExists(keyFile);
            return status();
        } catch (IOException ex) {
            throw new IllegalArgumentException("密钥清除失败，请检查目录权限");
        }
    }

    public Result fetch(Query query, List<String> approved) {
        if (query == null || query.count() < 1 || query.count() > 30)
            throw new IllegalArgumentException("每次可获取 1 至 30 个节点");
        String country = query.country() == null ? "" : query.country().strip().toUpperCase(Locale.ROOT);
        if (!country.isEmpty() && !country.matches("[A-Z]{2}")) throw new IllegalArgumentException("请填写两位国家代码");
        if (query.maxLatency() != null && query.maxLatency() <= 0) throw new IllegalArgumentException("延迟上限必须大于零");
        String protocol = query.protocol() == null ? "http" : query.protocol().strip().toLowerCase(Locale.ROOT);
        if (!protocol.equals("http") && !protocol.equals("https"))
            throw new IllegalArgumentException("服务商协议筛选仅支持 HTTP 或 HTTPS");
        String url = API + "?protocol=" + protocol + "&distinct=" + (Boolean.TRUE.equals(query.distinct()) ? 1 : 0)
                + "&count=" + query.count()
                + (country.isEmpty() ? "" : "&country_code=" + country)
                + (query.maxLatency() == null ? "" : "&max_latency=" + query.maxLatency());
        String key;
        try {
            key = Files.readString(keyFile).strip();
        } catch (IOException e) {
            throw new IllegalArgumentException("未找到或无法读取 config/seven-day-directory.key");
        }
        if (!key.matches("[!-~]{1,4096}")) throw new IllegalArgumentException("代理服务密钥格式错误");
        var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(12))
                .header("Authorization", "Bearer " + key).header("Accept", "application/json").GET().build();
        try {
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status != 200 && status != 429) throw failure(status, 0);
            JsonNode root;
            try {
                root = json.readTree(response.body());
            } catch (IOException ex) {
                throw failure(status, 0);
            }
            int code = status == 200 ? root.path("code").asInt() : status;
            JsonNode data = root.path("data");
            if (code != 200) throw failure(code, root.path("retry_after").asInt(data.path("retry_after").asInt()));
            JsonNode items = data.path("proxies");
            if (!items.isArray() || items.size() > query.count()) throw failure(0, 0);
            // Discovery cannot grant trust, save a profile or change the selected route.
            var matched = new LinkedHashSet<String>();
            var preview = new LinkedHashSet<String>();
            for (var item : items) {
                String endpoint = item.textValue();
                if (!SevenDayRoutes.validEndpoint(endpoint)) throw failure(0, 0);
                if (SevenDayRoutes.permitted(endpoint, approved)) matched.add(endpoint);
                else preview.add(endpoint);
            }
            int remaining = data.path("remaining").asInt(-1);
            return new Result(List.copyOf(matched), items.size(), remaining < 0 ? null : remaining, List.copyOf(preview));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalArgumentException("代理服务请求已中断");
        } catch (IOException ex) {
            throw new IllegalArgumentException("连接代理目录失败或超时，当前线路未改变");
        }
    }

    private static IllegalArgumentException failure(int code, int seconds) {
        return new IllegalArgumentException(switch (code) {
            case 400 -> "代理服务拒绝了筛选参数";
            case 401, 403 -> "代理服务鉴权失败，请检查服务器密钥";
            case 429 -> "代理服务已限流，" + (seconds > 0 ? seconds + " 秒后重试" : "请稍后重试");
            case 500, 502, 503, 504 -> "代理服务暂不可用，当前线路未改变";
            default -> "代理服务返回格式异常，请检查接口配置";
        });
    }
}
