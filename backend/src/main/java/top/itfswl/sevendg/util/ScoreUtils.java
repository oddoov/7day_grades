package top.itfswl.sevendg.util;

import top.itfswl.sevendg.entity.ExamScoreEntity;

import java.math.BigDecimal;

public final class ScoreUtils {

    private ScoreUtils() {
    }

    public static BigDecimal calculateTotalScore(ExamScoreEntity score) {
        if (score == null) {
            return null;
        }
        return sumSubjects(new BigDecimal[]{
                score.getChineseScore(),
                score.getMathScore(),
                score.getEnglishScore(),
                score.getPhysicsScore(),
                score.getChemistryScore(),
                score.getBiologyScore(),
                score.getHistoryScore(),
                score.getPoliticsScore(),
                score.getGeographyScore()
        });
    }

    public static BigDecimal sumSubjects(BigDecimal[] subjectScores) {
        BigDecimal total = BigDecimal.ZERO;
        boolean hasScore = false;
        for (BigDecimal subjectScore : subjectScores) {
            if (subjectScore == null) {
                continue;
            }
            total = total.add(subjectScore);
            hasScore = true;
        }
        return hasScore ? total : null;
    }
}
