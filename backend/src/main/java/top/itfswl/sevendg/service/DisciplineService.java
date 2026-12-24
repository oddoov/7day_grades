package top.itfswl.sevendg.service;

import top.itfswl.sevendg.dto.DisciplineDtos;

import java.util.List;

public interface DisciplineService {

    DisciplineDtos.OverviewResponse overview(Long currentUserId, String classCode, Long studentId);

    List<DisciplineDtos.RecordResponse> records(Long currentUserId, String classCode, Long studentId);

    List<DisciplineDtos.RankingItem> rankings(Long currentUserId, String classCode);

    DisciplineDtos.RecordResponse createRecord(Long currentUserId, DisciplineDtos.CreateRecordRequest request);

    DisciplineDtos.RecordResponse updateRecord(Long currentUserId, Long recordId, DisciplineDtos.UpdateRecordRequest request);

    void deleteRecord(Long currentUserId, Long recordId);

    List<DisciplineDtos.NotificationResponse> notifications(Long currentUserId);
}
