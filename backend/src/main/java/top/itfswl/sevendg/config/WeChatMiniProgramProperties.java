package top.itfswl.sevendg.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.wechat.mini-program")
public class WeChatMiniProgramProperties {

    private String appId = "";
    private String appSecret = "";
    private String disciplineTemplateId = "";
    private String disciplinePage = "pages/discipline/index";
    private String thingKey = "thing1";
    private String studentKey = "thing2";
    private String timeKey = "time3";
    private String remarkKey = "thing4";
    private String gradeTemplateId = "";
    private String gradePage = "pages/grades/index";
    private String gradeInfoTypeKey = "thing3";
    private String gradeSourceKey = "thing4";
    private String gradeAuthorKey = "thing6";
    private String gradeCategoryKey = "short_thing13";
    private String gradeTitleKey = "thing12";
}
