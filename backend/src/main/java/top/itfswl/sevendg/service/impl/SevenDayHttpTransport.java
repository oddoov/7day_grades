package top.itfswl.sevendg.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import top.itfswl.sevendg.config.SevenDayProperties;

import java.io.EOFException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Set;
import java.util.regex.Pattern;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLHandshakeException;

@Slf4j
@Component
@RequiredArgsConstructor
public class SevenDayHttpTransport {
    private final SevenDayProperties properties;
    private static final Pattern TUNNEL_STATUS = Pattern.compile("Tunnel failed, got: ([1-5][0-9]{2})");

    // Only for the credential-free first-party check. Never use this to retry a login.
    static boolean failedProxyCheck(IOException error) {
        Throwable cause = error;
        for (int depth = 0; cause != null && depth < 12; depth++, cause = cause.getCause()) {
            var tunnel = TUNNEL_STATUS.matcher(cause.getMessage() == null ? "" : cause.getMessage());
            if (tunnel.find()) return Set.of("400", "405", "501", "502", "503", "504").contains(tunnel.group(1));
            if (cause instanceof SSLHandshakeException || cause instanceof javax.net.ssl.SSLPeerUnverifiedException
                    || cause instanceof java.security.cert.CertificateException
                    || cause instanceof java.security.cert.CertPathValidatorException) return true;
        }
        return temporaryConnectivityFailure(error);
    }

    static boolean temporaryConnectivityFailure(IOException error) {
        boolean temporary = false;
        Throwable cause = error;
        for (int depth = 0; cause != null && depth < 12; depth++, cause = cause.getCause()) {
            if (cause instanceof java.security.cert.CertificateException ||
                    cause instanceof java.security.cert.CertPathValidatorException ||
                    cause instanceof javax.net.ssl.SSLPeerUnverifiedException) return false;
            String detail = cause.getMessage() == null ? "" : cause.getMessage();
            var tunnel = TUNNEL_STATUS.matcher(detail);
            if (tunnel.find()) return Set.of("502", "503", "504").contains(tunnel.group(1));
            temporary |= cause instanceof java.net.SocketException || cause instanceof HttpTimeoutException
                    || cause instanceof UnknownHostException || cause instanceof EOFException
                    || cause instanceof java.nio.channels.UnresolvedAddressException
                    || detail.contains("HTTP/1.1 header parser received no bytes");
        }
        return temporary;
    }

    // Match known JDK errors only. Exception text can include query parameters or credentials.
    static String describe(IOException error) {
        String fallback = "网络连接中断，未收到完整的 HTTP 响应";
        Throwable cause = error;
        for (int depth = 0; cause != null && depth < 12; depth++, cause = cause.getCause()) {
            String detail = cause.getMessage() == null ? "" : cause.getMessage();
            var tunnel = TUNNEL_STATUS.matcher(detail);
            if (tunnel.find()) return "代理未能建立 HTTPS 隧道（CONNECT HTTP " + tunnel.group(1) + "）";
            if (cause instanceof HttpConnectTimeoutException) return "建立连接超时";
            if (cause instanceof HttpTimeoutException) return "等待响应超时";
            if (cause instanceof UnknownHostException || cause instanceof java.nio.channels.UnresolvedAddressException)
                return "域名解析失败";
            if (cause instanceof NoRouteToHostException) return "网络无可用路由";
            if (cause instanceof java.security.cert.CertificateException || cause instanceof java.security.cert.CertPathValidatorException
                    || cause instanceof javax.net.ssl.SSLPeerUnverifiedException) return "TLS 证书校验失败";
            if (cause instanceof SSLHandshakeException) fallback = "TLS 握手失败";
            else if (cause instanceof SSLException) fallback = "TLS 连接异常";
            else if (cause instanceof ConnectException) fallback = "无法建立 TCP 连接";
            if (detail.contains("Connection refused")) return "TCP 连接被拒绝";
            if (detail.contains("HTTP/1.1 header parser received no bytes")) return "连接在收到 HTTP 响应头前关闭";
            if (detail.contains("Connection reset")) return "连接被对端重置";
            if (cause instanceof EOFException) return fallback + "（连接提前关闭）";
        }
        return fallback;
    }

    public Duration timeout() {
        Duration timeout = properties.getRequestTimeout();
        return timeout == null || timeout.isNegative() || timeout.isZero() ? Duration.ofSeconds(90) : timeout;
    }

    public HttpResponse<String> send(HttpClient client, HttpRequest request) throws IOException, InterruptedException {
        String path = request.uri().getPath();
        // Retry queries only. Login and tenant switching may change the upstream session.
        boolean query = "GET".equals(request.method()) || Set.of("/fx/ExamInfo/List", "/fx/ExamInfo/ExamInfoRuleList",
                "/fx/ComprehensiveScore/ComprehensiveScoreListV2").contains(path);
        int attempts = query ? Math.max(1, Math.min(properties.getRequestMaxAttempts(), 3)) : 1;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            long started = System.nanoTime();
            try {
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 407) {
                    throw new IllegalStateException("七天接口 " + path + " 代理要求身份验证（HTTP 407），请检查代理授权");
                }
                if (Set.of(502, 503, 504).contains(response.statusCode()) && attempt < attempts) {
                    log.warn("Seven-day query {} returned HTTP {}, retry {}/{}", path, response.statusCode(), attempt, attempts);
                } else if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    throw new IllegalStateException("七天接口 " + path + " 返回 HTTP " + response.statusCode());
                } else {
                    return response;
                }
            } catch (IOException ex) {
                if (attempt == attempts) {
                    long elapsed = Duration.ofNanos(System.nanoTime() - started).toMillis();
                    throw new IOException("七天接口 " + path + " " + describe(ex) + "，本次耗时 " + elapsed
                            + " ms，已尝试 " + attempts + " 次", ex);
                }
                log.warn("Seven-day query {} failed with {}, retry {}/{}", path, ex.getClass().getSimpleName(), attempt, attempts);
            }
            Thread.sleep(250L * attempt);
        }
        throw new IllegalStateException("七天请求未完成");
    }
}
