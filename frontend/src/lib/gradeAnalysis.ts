export const ANALYSIS_SUBJECTS = [
  ["total", "总分"], ["chinese", "语文"], ["math", "数学"], ["english", "英语"],
  ["physics", "物理"], ["chemistry", "化学"], ["biology", "生物"], ["history", "历史"], ["politics", "政治"], ["geography", "地理"],
] as const;
export type AnalysisSubject = typeof ANALYSIS_SUBJECTS[number][0];
export type ExamOption = { id: number; examName: string; examDate: string; gradeName: string };
export type Metric = { count: number; average: number | null; highest: number | null; lowest: number | null };
export type ClassSummary = { classCode: string; className: string; studentCount: number; subjects: Record<AnalysisSubject, Metric> };
export type Comparison = { exam: ExamOption; classes: ClassSummary[]; overall: Record<AnalysisSubject, Metric> };
export type ProgressScore = Partial<Record<AnalysisSubject | "classRank" | "gradeRank", number | null>> & {
  examName: string; examDate: string; className: string; gradeName: string;
};
export type Progress = {
  studentCode: string; studentName: string; scores: ProgressScore[];
  subjects: { key: AnalysisSubject; label: string; first: number | null; latest: number | null; change: number | null; previousChange: number | null; validCount: number }[];
  classRankChange: number | null; gradeRankChange: number | null; comparableTotals: boolean; observations: string[];
};
export function numberText(value: number | null | undefined) {
  return value == null ? "—" : Number(value.toFixed(2)).toString();
}
export function changeText(value: number | null | undefined, rank = false) {
  if (value == null) return "暂无可比数据";
  if (value === 0) return "持平";
  return rank ? `${value > 0 ? "上升" : "下降"} ${Math.abs(value)} 名` : `${value > 0 ? "+" : ""}${numberText(value)} 分`;
}
