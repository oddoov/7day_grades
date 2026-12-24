package top.itfswl.sevendg.service.impl;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;

@Service
class SyncRouteHealth {
    private static final int MAX_BACKUPS = 4;
    private final SevenDayRoutes routes;
    private final ProxyDirectory directory;
    private final String site;

    SyncRouteHealth(SevenDayRoutes routes, ProxyDirectory directory,
                    @Value("${app.domain.public-base-url}") String site) {
        this.routes = routes;
        this.directory = directory;
        this.site = site;
    }

    SevenDayRoutes.Session beforeLogin(Consumer<String> log) throws InterruptedException {
        var selected = routes.open();
        if (selected.endpoint() == null) return selected;
        log.accept("登录前检查自有站点 HTTPS 连通性：" + selected.name());
        if (reachable(selected, log, true)) return selected;
        var view = routes.view();
        var tried = new LinkedHashSet<String>();
        tried.add(selected.endpoint());
        var available = checkAlternates(selected, view.approved(), tried, log);
        if (available != null) return available;
        if (tried.size() <= MAX_BACKUPS && view.hasNetworks() && directory.status().configured()) {
            log.accept("本地备用线路不足，查询一次已授权网段内的国内节点。");
            var result = directory.fetch(new ProxyDirectory.Query(5, "CN", 500, "http", true), routes.approved());
            available = checkAlternates(selected, result.endpoints(), tried, log);
            if (available != null) return available;
        }
        throw new IllegalStateException(tried.size() == 1 ? "没有其他已授权备用节点，未发起登录"
                : "已检查 " + (tried.size() - 1) + " 条备用线路，均未连通自有站点，未发起登录");
    }

    private SevenDayRoutes.Session checkAlternates(SevenDayRoutes.Session selected, List<String> candidates,
                                                   LinkedHashSet<String> tried, Consumer<String> log) throws InterruptedException {
        for (var endpoint : candidates) {
            if (tried.size() > MAX_BACKUPS) break;
            if (tried.contains(endpoint)) continue;
            var rules = routes.approved();
            if (!SevenDayRoutes.permitted(endpoint, rules)) continue;
            tried.add(endpoint);
            log.accept("检查已授权备用线路 " + (tried.size() - 1) + "/" + MAX_BACKUPS + "：" + endpoint);
            String name = "本次备用 " + endpoint;
            var settings = new SevenDayRoutes.Settings(0, endpoint, List.of(new SevenDayRoutes.Profile(endpoint, name)));
            var alternate = SevenDayRoutes.session(settings, selected.baseUrl(), rules);
            if (reachable(alternate, log, true)) {
                log.accept("本次同步使用备用线路，未修改全站设置。");
                return alternate;
            }
        }
        return null;
    }

    String afterLoginFailure(SevenDayRoutes.Session selected, IOException failure, Consumer<String> log)
            throws InterruptedException {
        if (selected.endpoint() == null || !SevenDayHttpTransport.temporaryConnectivityFailure(failure)) return "";
        for (int round = 1; round <= 3; round++) {
            if (round > 1) pause(round);
            try {
                if (!SevenDayRoutes.permitted(selected.endpoint(), routes.approved())) return "；线路授权已撤销";
                log.accept("登录网络异常，仅复查原线路到自有站点的连接 " + round + "/3");
                if (reachable(selected, log, false)) return "；自有站点可连通，七天登录仍未确认，请重新发起同步";
            } catch (IllegalStateException ex) {
                return "；原线路复查中止，请检查授权和站点配置";
            }
        }
        return "；原线路复查 3 次仍未连通自有站点";
    }

    void pause(int round) throws InterruptedException {
        Thread.sleep(round == 2 ? 2000 : 4000);
    }

    // Use a separate client with no application cookies, credentials or redirects.
    boolean reachable(SevenDayRoutes.Session session, Consumer<String> log, boolean preflight) throws InterruptedException {
        URI origin = URI.create(site);
        if (!"https".equalsIgnoreCase(origin.getScheme()) || origin.getHost() == null || origin.getRawUserInfo() != null) {
            throw new IllegalStateException("代理检查需要配置本站 HTTPS 地址");
        }
        var request = HttpRequest.newBuilder(origin.resolve("/login")).timeout(Duration.ofSeconds(5))
                .method("HEAD", HttpRequest.BodyPublishers.noBody()).build();
        var check = HttpClient.newBuilder().proxy(session.http().proxy().orElseThrow())
                .connectTimeout(Duration.ofSeconds(4)).followRedirects(HttpClient.Redirect.NEVER).build();
        try {
            int status = check.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status < 200 || status >= 400) {
                throw new IllegalStateException("自有站点连通性检查返回 HTTP " + status + "，已停止，未发起登录");
            }
            return true;
        } catch (IOException ex) {
            String reason = SevenDayHttpTransport.describe(ex);
            boolean skip = preflight ? SevenDayHttpTransport.failedProxyCheck(ex)
                    : SevenDayHttpTransport.temporaryConnectivityFailure(ex);
            if (!skip) {
                throw new IllegalStateException("自有站点检查：" + reason + "，未发起登录");
            }
            log.accept(session.name() + " 自有站点检查失败：" + reason);
            return false;
        }
    }
}
