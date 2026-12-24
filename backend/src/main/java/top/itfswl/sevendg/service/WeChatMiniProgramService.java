package top.itfswl.sevendg.service;

import top.itfswl.sevendg.dto.AuthDtos;
import top.itfswl.sevendg.entity.DisciplineNotificationEntity;
import top.itfswl.sevendg.entity.DisciplineRecordEntity;
import top.itfswl.sevendg.entity.GradeNotificationEntity;
import top.itfswl.sevendg.entity.UserEntity;

import java.util.List;

public interface WeChatMiniProgramService {

    boolean isConfigured();

    String disciplineTemplateId();

    String gradeTemplateId();

    AuthDtos.WeChatSession exchangeLoginCode(String loginCode);

    AuthDtos.WeChatPhoneInfo exchangePhoneCode(String phoneCode);

    String normalizePhone(String phone);

    List<UserEntity> findUsersByPhone(String phone);

    void sendDisciplineNotice(UserEntity recipient,
                              DisciplineRecordEntity record,
                              DisciplineNotificationEntity notification);

    void sendGradeNotice(UserEntity recipient, GradeNotificationEntity notification);
}
