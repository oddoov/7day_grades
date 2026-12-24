package top.itfswl.sevendg.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import top.itfswl.sevendg.event.GradeMiniProgramNoticeEvent;
import top.itfswl.sevendg.repository.GradeNotificationRepository;
import top.itfswl.sevendg.repository.UserRepository;
import top.itfswl.sevendg.service.WeChatMiniProgramService;

@Component
@RequiredArgsConstructor
public class GradeMiniProgramNoticeListener {

    private final UserRepository userRepository;
    private final GradeNotificationRepository gradeNotificationRepository;
    private final WeChatMiniProgramService weChatMiniProgramService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNoticeCreated(GradeMiniProgramNoticeEvent event) {
        userRepository.findById(event.recipientUserId()).ifPresent(recipient ->
                gradeNotificationRepository.findById(event.notificationId()).ifPresent(notification ->
                        weChatMiniProgramService.sendGradeNotice(recipient, notification)
                )
        );
    }
}
