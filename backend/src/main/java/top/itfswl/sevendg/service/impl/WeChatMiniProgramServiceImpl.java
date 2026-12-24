package top.itfswl.sevendg.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import top.itfswl.sevendg.config.WeChatMiniProgramProperties;
import top.itfswl.sevendg.dto.AuthDtos;
import top.itfswl.sevendg.entity.DisciplineNotificationEntity;
import top.itfswl.sevendg.entity.DisciplineRecordEntity;
import top.itfswl.sevendg.entity.GradeNotificationEntity;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.repository.DisciplineNotificationRepository;
import top.itfswl.sevendg.repository.GradeNotificationRepository;
import top.itfswl.sevendg.repository.UserRepository;
import top.itfswl.sevendg.service.WeChatMiniProgramService;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class WeChatMiniProgramServiceImpl implements WeChatMiniProgramService {

    private static final String API_BASE = "https://api.weixin.qq.com";
    private static final DateTimeFormatter NOTICE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final WeChatMiniProgramProperties properties;
    private final UserRepository userRepository;
    private final DisciplineNotificationRepository disciplineNotificationRepository;
    private final GradeNotificationRepository gradeNotificationRepository;
    private final top.itfswl.sevendg.repository.GradePublicationRepository gradePublicationRepository;
    private final ObjectMapper objectMapper;

    private String cachedAccessToken = "";
    private Instant accessTokenExpiresAt = Instant.EPOCH;

    @Override
    public boolean isConfigured() {
        return !blank(properties.getAppId()) && !blank(properties.getAppSecret());
    }

    @Override
    public String disciplineTemplateId() {
        return normalize(properties.getDisciplineTemplateId());
    }

    @Override
    public String gradeTemplateId() {
        return normalize(properties.getGradeTemplateId());
    }

    @Override
    public AuthDtos.WeChatSession exchangeLoginCode(String loginCode) {
        if (!isConfigured()) {
            throw new IllegalStateException("微信小程序配置未完成");
        }
        String code = requireText(loginCode, "缺少微信登录凭证");
        String url = API_BASE + "/sns/jscode2session"
                + "?appid=" + encode(properties.getAppId())
                + "&secret=" + encode(properties.getAppSecret())
                + "&js_code=" + encode(code)
                + "&grant_type=authorization_code";
        JsonNode response = getJson(url);
        assertWeChatSuccess(response, "微信登录失败");
        return AuthDtos.WeChatSession.builder()
                .openid(requireText(text(response, "openid"), "微信登录未返回用户标识"))
                .unionid(text(response, "unionid"))
                .sessionKey(text(response, "session_key"))
                .build();
    }

    @Override
    public AuthDtos.WeChatPhoneInfo exchangePhoneCode(String phoneCode) {
        String code = requireText(phoneCode, "缺少微信手机号凭证");
        String accessToken = accessToken();
        JsonNode response = postJson(API_BASE + "/wxa/business/getuserphonenumber?access_token=" + encode(accessToken),
                Map.of("code", code));
        assertWeChatSuccess(response, "微信手机号获取失败");
        JsonNode phoneInfo = response.path("phone_info");
        String purePhoneNumber = text(phoneInfo, "purePhoneNumber");
        String phoneNumber = text(phoneInfo, "phoneNumber");
        return AuthDtos.WeChatPhoneInfo.builder()
                .phoneNumber(blank(phoneNumber) ? purePhoneNumber : phoneNumber)
                .purePhoneNumber(purePhoneNumber)
                .countryCode(text(phoneInfo, "countryCode"))
                .build();
    }

    @Override
    public String normalizePhone(String phone) {
        StringBuilder digitsBuilder = new StringBuilder();
        for (char current : normalize(phone).toCharArray()) {
            int digit = Character.digit(current, 10);
            if (digit >= 0) {
                digitsBuilder.append(digit);
            }
        }
        String digits = digitsBuilder.toString();
        if (digits.startsWith("0086") && digits.length() > 11) {
            digits = digits.substring(4);
        }
        if (digits.startsWith("86") && digits.length() > 11) {
            digits = digits.substring(2);
        }
        return digits;
    }

    @Override
    public List<UserEntity> findUsersByPhone(String phone) {
        String normalized = normalizePhone(phone);
        if (normalized.isBlank()) {
            return List.of();
        }
        return userRepository.findAll().stream()
                .filter(user -> normalizePhone(user.getPhone()).equals(normalized))
                .toList();
    }

    @Override
    @Async
    public void sendDisciplineNotice(UserEntity recipient,
                                     DisciplineRecordEntity record,
                                     DisciplineNotificationEntity notification) {
        DisciplineNotificationEntity latest = disciplineNotificationRepository.findById(notification.getId()).orElse(null);
        if (latest == null || recipient == null || record == null) {
            return;
        }
        String templateId = disciplineTemplateId();
        if (!isConfigured() || templateId.isBlank()) {
            markNotice(latest, "SKIPPED", templateId, "微信小程序通知未配置");
            return;
        }
        if (blank(recipient.getWechatOpenid())) {
            markNotice(latest, "SKIPPED", templateId, "接收人未绑定微信 openid");
            return;
        }
        if (!recipient.isWechatDisciplineNoticeEnabled()) {
            markNotice(latest, "SKIPPED", templateId, "接收人未授权订阅违纪通知");
            return;
        }

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("touser", recipient.getWechatOpenid());
            payload.put("template_id", templateId);
            payload.put("page", properties.getDisciplinePage());
            payload.put("data", noticeData(record, latest));
            JsonNode response = postJson(API_BASE + "/cgi-bin/message/subscribe/send?access_token=" + encode(accessToken()), payload);
            assertWeChatSuccess(response, "微信服务通知发送失败");
            markNotice(latest, "SENT", templateId, null);
        } catch (Exception ex) {
            markNotice(latest, "FAILED", templateId, ex.getMessage());
        }
    }

    @Override
    @Async
    public void sendGradeNotice(UserEntity recipient, GradeNotificationEntity notification) {
        GradeNotificationEntity latest = gradeNotificationRepository.findById(notification.getId()).orElse(null);
        if (latest == null || recipient == null) {
            return;
        }
        String templateId = gradeTemplateId();
        if (latest.getExamId() == null || !gradePublicationRepository.existsByExam_Id(latest.getExamId())) {
            markGradeNotice(latest, "SKIPPED", templateId, "成绩未发布或已撤回");
            return;
        }
        if (!isConfigured() || templateId.isBlank()) {
            markGradeNotice(latest, "SKIPPED", templateId, "微信小程序通知未配置");
            return;
        }
        if (blank(recipient.getWechatOpenid())) {
            markGradeNotice(latest, "SKIPPED", templateId, "接收人未绑定微信 openid");
            return;
        }
        if (!recipient.isWechatGradeNoticeEnabled()) {
            markGradeNotice(latest, "SKIPPED", templateId, "接收人未授权订阅成绩通知");
            return;
        }

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("touser", recipient.getWechatOpenid());
            payload.put("template_id", templateId);
            payload.put("page", normalize(properties.getGradePage()));
            payload.put("data", gradeNoticeData(latest));
            JsonNode response = postJson(API_BASE + "/cgi-bin/message/subscribe/send?access_token=" + encode(accessToken()), payload);
            assertWeChatSuccess(response, "微信成绩服务通知发送失败");
            markGradeNotice(latest, "SENT", templateId, null);
        } catch (Exception ex) {
            markGradeNotice(latest, "FAILED", templateId, ex.getMessage());
        }
    }

    private Map<String, Object> noticeData(DisciplineRecordEntity record, DisciplineNotificationEntity notification) {
        Map<String, Object> data = new LinkedHashMap<>();
        putValue(data, properties.getThingKey(), trimForTemplate(notification.getTitle(), 20));
        putValue(data, properties.getStudentKey(), trimForTemplate(record.getStudent().getStudentName(), 20));
        putValue(data, properties.getTimeKey(), record.getOccurredAt() == null ? "" : record.getOccurredAt().format(NOTICE_TIME_FORMATTER));
        putValue(data, properties.getRemarkKey(), trimForTemplate(notification.getMessage(), 20));
        return data;
    }

    private Map<String, Object> gradeNoticeData(GradeNotificationEntity notification) {
        Map<String, Object> data = new LinkedHashMap<>();
        putValue(data, properties.getGradeInfoTypeKey(), "成绩公布");
        putValue(data, properties.getGradeSourceKey(), "FUTSU 成绩中心");
        putValue(data, properties.getGradeAuthorKey(), trimForTemplate(notification.getCreatedByName(), 20));
        putValue(data, properties.getGradeCategoryKey(), trimForTemplate(notification.getSubjectLabel(), 20));
        putValue(data, properties.getGradeTitleKey(), trimForTemplate(notification.getTitle(), 20));
        return data;
    }

    private void putValue(Map<String, Object> data, String key, String value) {
        String normalizedKey = normalize(key);
        if (!normalizedKey.isBlank()) {
            data.put(normalizedKey, Map.of("value", value == null ? "" : value));
        }
    }

    private String trimForTemplate(String value, int maxLength) {
        String normalized = normalize(value);
        return normalized.length() <= maxLength ? normalized : normalized.substring(0, maxLength);
    }

    private void markNotice(DisciplineNotificationEntity notification, String status, String templateId, String error) {
        notification.setMiniProgramStatus(status);
        notification.setMiniProgramTemplateId(blank(templateId) ? null : templateId);
        notification.setMiniProgramError(error == null ? null : trimForDatabase(error, 512));
        if ("SENT".equals(status)) {
            notification.setMiniProgramSentAt(LocalDateTime.now());
        }
        disciplineNotificationRepository.save(notification);
    }

    private void markGradeNotice(GradeNotificationEntity notification, String status, String templateId, String error) {
        notification.setMiniProgramStatus(status);
        notification.setMiniProgramTemplateId(blank(templateId) ? null : templateId);
        notification.setMiniProgramError(error == null ? null : trimForDatabase(error, 512));
        if ("SENT".equals(status)) {
            notification.setMiniProgramSentAt(LocalDateTime.now());
        }
        gradeNotificationRepository.save(notification);
    }

    private String trimForDatabase(String value, int maxLength) {
        String normalized = normalize(value);
        return normalized.length() <= maxLength ? normalized : normalized.substring(0, maxLength);
    }

    private synchronized String accessToken() {
        if (!cachedAccessToken.isBlank() && Instant.now().isBefore(accessTokenExpiresAt.minusSeconds(60))) {
            return cachedAccessToken;
        }
        if (!isConfigured()) {
            throw new IllegalStateException("微信小程序配置未完成");
        }
        String url = API_BASE + "/cgi-bin/token"
                + "?grant_type=client_credential"
                + "&appid=" + encode(properties.getAppId())
                + "&secret=" + encode(properties.getAppSecret());
        JsonNode response = getJson(url);
        assertWeChatSuccess(response, "微信 access_token 获取失败");
        cachedAccessToken = text(response, "access_token");
        int expiresIn = response.path("expires_in").asInt(7200);
        accessTokenExpiresAt = Instant.now().plusSeconds(Math.max(expiresIn, 300));
        if (cachedAccessToken.isBlank()) {
            throw new IllegalStateException("微信 access_token 获取失败");
        }
        return cachedAccessToken;
    }

    private JsonNode getJson(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(java.time.Duration.ofSeconds(20))
                    .GET()
                    .build();
            HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            return parseResponse(response);
        } catch (IOException ex) {
            throw new IllegalStateException("微信接口请求失败: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("微信接口请求被中断");
        }
    }

    private JsonNode postJson(String url, Object payload) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(java.time.Duration.ofSeconds(20))
                    .header("Content-Type", "application/json;charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();
            HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            return parseResponse(response);
        } catch (IOException ex) {
            throw new IllegalStateException("微信接口请求失败: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("微信接口请求被中断");
        }
    }

    private JsonNode parseResponse(HttpResponse<String> response) throws IOException {
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("微信接口请求失败: " + response.statusCode());
        }
        return objectMapper.readTree(response.body());
    }

    private void assertWeChatSuccess(JsonNode response, String message) {
        int errCode = response.path("errcode").asInt(0);
        if (errCode != 0) {
            String errMsg = text(response, "errmsg");
            throw new IllegalStateException(message + ": " + errCode + (errMsg.isBlank() ? "" : " " + errMsg));
        }
    }

    private String requireText(String value, String message) {
        String normalized = normalize(value);
        if (normalized.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return normalized;
    }

    private String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private String text(JsonNode node, String field) {
        return normalize(node.path(field).asText(""));
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
