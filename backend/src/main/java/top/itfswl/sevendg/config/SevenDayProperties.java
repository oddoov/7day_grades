package top.itfswl.sevendg.config;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.seven-day")
public class SevenDayProperties {

    private String baseUrl = "https://fx.7net.cc";
    private String userCode = "";
    private String password = "";
    private String schoolCode = "";
    private String grade = "G2";
    private String examType = "周测";
    private java.time.Duration requestTimeout = java.time.Duration.ofSeconds(90);
    private int requestMaxAttempts = 3;

    /**
     * 展示班级名 -> 七天网络接口班级标识。留空时按当前 grade 自动推导，
     * 标准班组 2501~2519 映射为 {grade}01~{grade}19，扩展班组 MJ2501~MJ2505 映射为 {grade}21~{grade}25。
     * 升年级只需要改 grade，不必逐条改映射。
     */
    private Map<String, String> classCodeMap = new LinkedHashMap<>();

    /**
     * 小题分 / 原卷查询默认使用的班级标识。留空时按当前 grade 推导为
     * {grade}18、{grade}19、{grade}21~{grade}25，升年级只需要改 grade。
     */
    private List<String> questionScoreOrgCodes = new ArrayList<>();

    /**
     * 绑定完成后再填默认值：此时 yml / 环境变量里的显式配置已经写入 classCodeMap，
     * 只有完全没配时才按 grade 推导，避免覆盖手工配置。
     */
    @PostConstruct
    void applyDefaultClassCodeMap() {
        String gradePrefix = gradePrefix();
        grade = gradePrefix;
        applyDefaultQuestionScoreOrgCodes(gradePrefix);

        // These are the standard class identifiers used by the current school.
        // Always regenerate them so an old G1 mapping left in the server env
        // cannot silently override the selected grade after promotion.
        classCodeMap.put("2051", gradePrefix + "01");
        for (int index = 1; index <= 19; index++) {
            classCodeMap.put(String.format("25%02d", index), String.format("%s%02d", gradePrefix, index));
        }
        for (int index = 1; index <= 5; index++) {
            classCodeMap.put(String.format("MJ25%02d", index), gradePrefix + (20 + index));
        }
    }

    private void applyDefaultQuestionScoreOrgCodes(String gradePrefix) {
        if (!questionScoreOrgCodes.isEmpty()) {
            return;
        }
        for (int index : new int[]{18, 19, 21, 22, 23, 24, 25}) {
            questionScoreOrgCodes.add(String.format("%s%02d", gradePrefix, index));
        }
    }

    private String gradePrefix() {
        return grade == null || grade.isBlank()
                ? "G2"
                : grade.trim().toUpperCase(Locale.ROOT);
    }
}
