package top.itfswl.sevendg.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import top.itfswl.sevendg.event.DisciplineMiniProgramNoticeEvent;
import top.itfswl.sevendg.repository.DisciplineNotificationRepository;
import top.itfswl.sevendg.repository.DisciplineRecordRepository;
import top.itfswl.sevendg.repository.UserRepository;
import top.itfswl.sevendg.service.WeChatMiniProgramService;

@Component
@RequiredArgsConstructor
public class DisciplineMiniProgramNoticeListener {

    private final UserRepository userRepository;
    private final DisciplineRecordRepository disciplineRecordRepository;
    private final DisciplineNotificationRepository disciplineNotificationRepository;
    private final WeChatMiniProgramService weChatMiniProgramService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNoticeCreated(DisciplineMiniProgramNoticeEvent event) {
        userRepository.findById(event.recipientUserId()).ifPresent(recipient ->
                disciplineRecordRepository.findWithStudentAndClassRoomById(event.recordId()).ifPresent(record ->
                        disciplineNotificationRepository.findById(event.notificationId()).ifPresent(notification ->
                                weChatMiniProgramService.sendDisciplineNotice(recipient, record, notification)
                        )
                )
        );
    }
}
