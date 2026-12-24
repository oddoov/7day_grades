package top.itfswl.sevendg.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.ai-review")
public class AiReviewProperties {

    private String providerCode = "DEEPSEEK";
    private String providerName = "DeepSeek";
    private String apiBaseUrl = "https://api.deepseek.com";
    private String apiKey = "";
    private String modelName = "deepseek-v4-flash";
    private String visionProviderName = "OpenAI";
    private String visionApiBaseUrl = "https://api.openai.com/v1";
    private String visionApiKey = "";
    private String visionModelName = "gpt-5.4";
    private int visionMaxImages = 3;
}
