import { useEffect, useMemo, useState } from "react";
import { InlineLoading, LoadingState } from "../components/LoadingState";
import { SectionTitle } from "../components/SectionTitle";
import { apiFetch, apiPost } from "../lib/api";
import type { StoredProfile } from "../lib/storage";
import { ScoreRadarChart } from "../components/ScoreRadarChart";

type Props = {
  token: string | null;
  profile: StoredProfile | null;
};

type ClassOption = {
  id: number;
  gradeName: string;
  classCode: string;
  className: string;
};

type StudentOption = {
  studentCode: string;
  studentName: string;
  classCode: string;
  className: string;
};

type SubjectStat = {
  key: string;
  label: string;
  average?: number | null;
  schoolAverage?: number | null;
  min?: number | null;
  max?: number | null;
  validCount?: number | null;
};

type SubjectEvaluation = {
  key: string;
  label: string;
  tone: "good" | "warning" | "danger" | "neutral" | string;
  level: string;
  metricLabel: string;
  metricValue: string;
  compareText: string;
  rankText: string;
  evaluation: string;
  action: string;
  focus: boolean;
};

type ScoreEvidence = {
  studentCode: string;
  studentName: string;
  className: string;
  total?: number | null;
  classRank?: number | null;
  schoolRank?: number | null;
  subjectScores?: Record<string, number | null>;
  subjectClassRanks?: Record<string, number | null>;
  subjectSchoolRanks?: Record<string, number | null>;
};

type QuestionWeakness = {
  no: number;
  type: string;
  averageScore?: number | null;
  fullScore?: number | null;
  averageRate?: number | null;
  validCount?: number | null;
};

type SmallQuestionRateItem = {
  th?: string;
  no?: number | null;
  itemType?: string;
  fullScore?: number | null;
  schoolRate?: number | null;
  classRate?: number | null;
  targetAvg?: number | null;
  targetRate?: number | null;
  rateGap?: number | null;
  level?: string;
  tone?: string;
  analysis?: string;
};

type SmallQuestionRateAnalysis = {
  message?: string;
  subject?: string;
  targetColumnTitle?: string;
  classMatched?: boolean;
  questionCount?: number | null;
  weakQuestions?: SmallQuestionRateItem[];
};

type QuestionDetail = {
  no: number;
  type: string;
  score: string;
  fullScore: string;
  answer: string;
};

type QuestionStudentEvidence = {
  studentCode: string;
  studentName: string;
  className: string;
  fullScore: string;
  objectiveScore: string;
  subjectiveScore: string;
  questions: QuestionDetail[];
};

type QuestionScoreEvidence = {
  message: string;
  subject: string;
  rowCount?: number | null;
  total?: number | null;
  rows?: QuestionStudentEvidence[];
  weakQuestions?: QuestionWeakness[];
  rateAnalysis?: SmallQuestionRateAnalysis | null;
};

type AnswerSheetEvidence = {
  subject: string;
  studentCode: string;
  studentName: string;
  imageUrls: string[];
  note: string;
  aiVisionSummary?: string | null;
  aiVisionStatus?: string | null;
};

type AnalysisEvidence = {
  scope: string;
  examName: string;
  classCode: string;
  className: string;
  studentCount: number;
  classTotalAverage?: number | null;
  schoolTotalAverage?: number | null;
  subjectStats?: SubjectStat[];
  subjectEvaluations?: SubjectEvaluation[];
  classWeakSubjects?: string[];
  scoreRows?: ScoreEvidence[];
  selectedStudent?: ScoreEvidence | null;
  selectedStudentWeakSubjects?: string[];
  questionScores?: QuestionScoreEvidence | null;
  answerSheets?: AnswerSheetEvidence[];
  answerSheetNotes?: Record<string, string>;
  teacherFocus?: string;
  dataWarnings?: string[];
};

type AnalysisResponse = {
  configured: boolean;
  message: string;
  providerName: string;
  modelName: string;
  scope: string;
  examName: string;
  classCode: string;
  className: string;
  studentCode: string;
  studentName: string;
  markdown: string;
  evidence: AnalysisEvidence;
  usage?: {
    promptTokens?: number | null;
    completionTokens?: number | null;
    totalTokens?: number | null;
  } | null;
};

type VisionAnalysisResponse = {
  configured: boolean;
  message: string;
  subject: string;
  aiVisionSummary?: string | null;
  aiVisionStatus?: string | null;
};

type AnalysisOptions = {
  classes: ClassOption[];
  examNames: string[];
  students: StudentOption[];
  subjects: string[];
};

type Scope = "CLASS" | "STUDENT";

const SUBJECTS = ["语文", "数学", "英语", "物理", "化学", "生物", "历史", "政治", "地理"];

const SUBJECT_MAX_SCORES: Record<string, number> = {
  语文: 150,
  数学: 150,
  英语: 150,
  物理: 100,
  化学: 100,
  生物: 100,
  历史: 100,
  政治: 100,
  地理: 100,
};

function classLabel(item: ClassOption) {
  return `${item.className} (${item.classCode})`;
}

function valueText(value?: number | null) {
  return value === null || value === undefined ? "-" : Number(value).toFixed(2).replace(/\.00$/, "");
}

function signedPercentText(value?: number | null) {
  if (value === null || value === undefined) {
    return "-";
  }
  const prefix = value > 0 ? "+" : "";
  return `${prefix}${valueText(value)}%`;
}

function markdownBlocks(markdown: string) {
  return markdown
    .split(/\n(?=##\s+)/)
    .map((block) => block.trim())
    .filter(Boolean);
}

function renderMarkdownLite(markdown: string) {
  return markdownBlocks(markdown).map((block, index) => {
    const lines = block.split("\n");
    const title = lines[0].replace(/^##\s*/, "");
    const content = lines.slice(1).filter(Boolean);
    return (
      <section className="ai-markdown-section glass-subtle" key={`${title}-${index}`}>
        <h3>{title}</h3>
        {content.map((line, lineIndex) => {
          const cleaned = line.replace(/^[-*]\s*/, "");
          return line.startsWith("-") || line.startsWith("*")
            ? <p className="ai-bullet" key={lineIndex}>{cleaned}</p>
            : <p key={lineIndex}>{cleaned}</p>;
        })}
      </section>
    );
  });
}

export function AiAnalysisPage({ token, profile }: Props) {
  const [options, setOptions] = useState<AnalysisOptions>({ classes: [], examNames: [], students: [], subjects: SUBJECTS });
  const [scope, setScope] = useState<Scope>("CLASS");
  const [classCode, setClassCode] = useState(profile?.role === "TEACHER" ? profile.classCode ?? "" : "");
  const [examName, setExamName] = useState("");
  const [studentCode, setStudentCode] = useState("");
  const [studentName, setStudentName] = useState("");
  const [questionSubject, setQuestionSubject] = useState("语文");
  const [includeQuestionScores, setIncludeQuestionScores] = useState(true);
  const [teacherFocus, setTeacherFocus] = useState("");
  const [answerSheetNotes, setAnswerSheetNotes] = useState<Record<string, string>>({});
  const [activeAnswerSheetSubject, setActiveAnswerSheetSubject] = useState<string | null>(null);
  const [loadingOptions, setLoadingOptions] = useState(false);
  const [analyzing, setAnalyzing] = useState(false);
  const [visionAnalyzingSubject, setVisionAnalyzingSubject] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState("");
  const [result, setResult] = useState<AnalysisResponse | null>(null);

  const availableStudents = useMemo(() => options.students, [options.students]);
  const canAnalyze = Boolean(token && classCode && examName && (scope === "CLASS" || studentCode || studentName));

  useEffect(() => {
    if (!token) {
      return;
    }
    setLoadingOptions(true);
    setErrorMessage("");
    const params = classCode ? `?classCode=${encodeURIComponent(classCode)}` : "";
    apiFetch<AnalysisOptions>(`/ai-analysis/options${params}`, { token })
      .then((data) => {
        setOptions({ ...data, subjects: data.subjects?.length ? data.subjects : SUBJECTS });
        if (!classCode && profile?.role !== "TEACHER" && data.classes?.[0]) {
          setClassCode(data.classes[0].classCode);
        }
        if (!examName && data.examNames?.[0]) {
          setExamName(data.examNames[0]);
        }
        if (!data.students?.some((item) => item.studentCode === studentCode)) {
          setStudentCode("");
          if (!data.students?.some((item) => item.studentName === studentName)) {
            setStudentName("");
          }
        }
      })
      .catch((error) => setErrorMessage(error instanceof Error ? error.message : "AI 分析选项加载失败"))
      .finally(() => setLoadingOptions(false));
  }, [token, classCode, examName, profile?.role, studentCode, studentName]);

  useEffect(() => {
    if (profile?.role === "TEACHER" && profile.classCode) {
      setClassCode(profile.classCode);
    }
  }, [profile?.role, profile?.classCode]);

  function updateAnswerSheetNote(subject: string, note: string) {
    setAnswerSheetNotes((current) => ({ ...current, [subject]: note }));
  }

  function updateAnswerSheetVision(subject: string, patch: Partial<AnswerSheetEvidence>) {
    setResult((current) => {
      if (!current?.evidence?.answerSheets) {
        return current;
      }
      return {
        ...current,
        evidence: {
          ...current.evidence,
          answerSheets: current.evidence.answerSheets.map((sheet) => (
            sheet.subject === subject ? { ...sheet, ...patch } : sheet
          )),
        },
      };
    });
  }

  async function analyze() {
    if (!token || !canAnalyze) {
      return;
    }
    setAnalyzing(true);
    setErrorMessage("");
    setResult(null);
    try {
      const response = await apiPost<AnalysisResponse>("/ai-analysis", {
        scope,
        examName,
        classCode,
        studentCode,
        studentName,
        questionSubject,
        includeQuestionScores,
        answerSheetNotes,
        teacherFocus,
      }, token);
      setResult(response);
      if (!response.configured || response.message.includes("失败")) {
        setErrorMessage(response.message);
      }
    } catch (error) {
      setErrorMessage(error instanceof Error ? error.message : "AI 分析失败");
    } finally {
      setAnalyzing(false);
    }
  }

  async function analyzeAnswerSheetVision(sheet: AnswerSheetEvidence) {
    if (!token || visionAnalyzingSubject) {
      return;
    }
    const note = answerSheetNotes[sheet.subject] ?? sheet.note ?? "";
    setVisionAnalyzingSubject(sheet.subject);
    setErrorMessage("");
    updateAnswerSheetVision(sheet.subject, {
      note,
      aiVisionSummary: "",
      aiVisionStatus: "图片识别中...",
    });
    try {
      const response = await apiPost<VisionAnalysisResponse>("/ai-analysis/vision", {
        subject: sheet.subject,
        studentCode: sheet.studentCode,
        studentName: sheet.studentName,
        imageUrls: sheet.imageUrls,
        note,
      }, token);
      updateAnswerSheetVision(sheet.subject, {
        note,
        aiVisionSummary: response.aiVisionSummary ?? "",
        aiVisionStatus: response.aiVisionStatus || response.message || (response.configured ? "图片识别完成" : "未配置 OpenAI 图片识别 Key"),
      });
      if (!response.configured || response.message.includes("失败")) {
        setErrorMessage(response.message);
      }
    } catch (error) {
      const message = error instanceof Error ? error.message : "图片识别失败";
      updateAnswerSheetVision(sheet.subject, {
        note,
        aiVisionSummary: "",
        aiVisionStatus: `图片识别失败: ${message}`,
      });
      setErrorMessage(`图片识别失败: ${message}`);
    } finally {
      setVisionAnalyzingSubject(null);
    }
  }

  const selectedStudent = result?.evidence?.selectedStudent;
  const weakQuestions = result?.evidence?.questionScores?.weakQuestions ?? [];
  const rateAnalysis = result?.evidence?.questionScores?.rateAnalysis ?? null;
  const weakRateQuestions = rateAnalysis?.weakQuestions ?? [];
  const answerSheets = result?.evidence?.answerSheets ?? [];
  const subjectEvaluations = result?.evidence?.subjectEvaluations ?? [];
  const studentRadarSubjects = selectedStudent
    ? SUBJECTS
      .filter((subject) => Object.prototype.hasOwnProperty.call(selectedStudent.subjectScores ?? {}, subject))
      .map((subject) => ({
        key: subject,
        label: subject,
        score: selectedStudent.subjectScores?.[subject],
        maxScore: SUBJECT_MAX_SCORES[subject] ?? 100,
      }))
    : [];
  const activeAnswerSheet = activeAnswerSheetSubject
    ? answerSheets.find((sheet) => sheet.subject === activeAnswerSheetSubject) ?? null
    : null;

  return (
    <div className="page-stack">
      <section className="glass section">
        <SectionTitle
          eyebrow="AI Analysis"
          title="AI 成绩分析"
          description="成绩和小题分由 DeepSeek 生成教学分析；答题卡、作文等图片先由 OpenAI 视觉模型识别。"
        />
        <div className="toolbar">
          <div className="glass-subtle filter-chip">{loadingOptions ? <InlineLoading label="加载筛选项" /> : `${options.examNames.length} 场考试`}</div>
          {result && <div className="glass-subtle filter-chip">{result.providerName} / {result.modelName}</div>}
        </div>

        <div className="ai-workbench">
          <aside className="ai-control-panel glass-subtle">
            <div className="ai-segmented">
              <button type="button" className={scope === "CLASS" ? "active" : ""} onClick={() => setScope("CLASS")}>班级分析</button>
              <button type="button" className={scope === "STUDENT" ? "active" : ""} onClick={() => setScope("STUDENT")}>学生分析</button>
            </div>
            <label>
              班级
              <select value={classCode} onChange={(event) => setClassCode(event.target.value)} disabled={profile?.role === "TEACHER"}>
                <option value="">请选择班级</option>
                {options.classes.map((item) => (
                  <option key={item.id} value={item.classCode}>{classLabel(item)}</option>
                ))}
              </select>
            </label>
            <label>
              考试
              <select value={examName} onChange={(event) => setExamName(event.target.value)}>
                <option value="">请选择考试</option>
                {options.examNames.map((exam) => (
                  <option key={exam} value={exam}>{exam}</option>
                ))}
              </select>
            </label>
            {scope === "STUDENT" ? (
              <label>
                学生
                <select
                  value={studentCode}
                  onChange={(event) => {
                    const selected = availableStudents.find((item) => item.studentCode === event.target.value);
                    setStudentCode(event.target.value);
                    setStudentName(selected?.studentName ?? "");
                  }}
                >
                  <option value="">按姓名手动输入</option>
                  {availableStudents.map((student) => (
                    <option key={student.studentCode} value={student.studentCode}>
                      {student.studentName} / {student.studentCode}
                    </option>
                  ))}
                </select>
              </label>
            ) : null}
            {scope === "STUDENT" ? (
              <label>
                姓名
                <input
                  value={studentName}
                  onChange={(event) => {
                    setStudentName(event.target.value);
                    setStudentCode("");
                  }}
                  placeholder="下拉未找到时可手动输入"
                />
              </label>
            ) : null}
            <label>
              小题分科目
              <select value={questionSubject} onChange={(event) => setQuestionSubject(event.target.value)}>
                {options.subjects.map((subject) => (
                  <option key={subject} value={subject}>{subject}</option>
                ))}
              </select>
            </label>
            <label className="ai-checkbox">
              <input type="checkbox" checked={includeQuestionScores} onChange={(event) => setIncludeQuestionScores(event.target.checked)} />
              纳入七天小题分
            </label>
            <label>
              老师关注点
              <textarea value={teacherFocus} onChange={(event) => setTeacherFocus(event.target.value)} placeholder="例如：想重点看语文作文、数学压轴题、临界生提分策略" />
            </label>
            {scope === "STUDENT" ? (
              <details className="ai-answer-notes">
                <summary>每科答题卡备注</summary>
                <div className="ai-answer-note-grid">
                  {SUBJECTS.map((subject) => (
                    <label key={subject}>
                      {subject}
                      <input value={answerSheetNotes[subject] ?? ""} onChange={(event) => updateAnswerSheetNote(subject, event.target.value)} placeholder="可填答题卡肉眼观察" />
                    </label>
                  ))}
                </div>
              </details>
            ) : null}
            <button type="button" className="ai-primary-button" onClick={analyze} disabled={!canAnalyze || analyzing}>
              {analyzing ? <InlineLoading label="AI 分析中" /> : "生成 AI 分析"}
            </button>
            {errorMessage ? <div className="error-text">{errorMessage}</div> : null}
          </aside>

          <main className="ai-result-panel">
            {result ? (
              <>
                <div className="ai-summary-grid">
                  <div className="glass-subtle ai-summary-card">
                    <span>分析对象</span>
                    <strong>{result.scope === "STUDENT" ? `${result.studentName || selectedStudent?.studentName}` : result.className}</strong>
                  </div>
                  <div className="glass-subtle ai-summary-card">
                    <span>班级均分</span>
                    <strong>{valueText(result.evidence.classTotalAverage)}</strong>
                  </div>
                  <div className="glass-subtle ai-summary-card">
                    <span>学校均分</span>
                    <strong>{valueText(result.evidence.schoolTotalAverage)}</strong>
                  </div>
                  <div className="glass-subtle ai-summary-card">
                    <span>样本人数</span>
                    <strong>{result.evidence.studentCount}</strong>
                  </div>
                </div>

                <div className="ai-markdown">
                  {renderMarkdownLite(result.markdown)}
                </div>

                {subjectEvaluations.length ? (
                  <section className="glass-subtle ai-evidence-section">
                    <h3>学科评价</h3>
                    <div className="ai-subject-eval-grid">
                      {subjectEvaluations.map((item) => (
                        <button
                          type="button"
                          className={`ai-subject-eval-card tone-${item.tone || "neutral"} ${item.focus ? "focus" : ""}`}
                          key={item.key}
                        >
                          <span className="ai-subject-eval-head">
                            <strong>{item.label}</strong>
                            <em>{item.level}</em>
                          </span>
                          <span className="ai-subject-eval-score">
                            <small>{item.metricLabel}</small>
                            <b>{item.metricValue}</b>
                          </span>
                          <span className="ai-subject-eval-meta">{item.compareText}</span>
                          <span className="ai-subject-eval-meta">{item.rankText}</span>
                          <span className="ai-subject-eval-text">{item.evaluation}</span>
                          <span className="ai-subject-eval-action">{item.action}</span>
                        </button>
                      ))}
                    </div>
                  </section>
                ) : (
                  <section className="glass-subtle ai-evidence-section">
                    <h3>学科证据</h3>
                    <div className="ai-subject-grid">
                      {(result.evidence.subjectStats ?? []).map((item) => (
                        <div className="ai-subject-card" key={item.key}>
                          <strong>{item.label}</strong>
                          <span>班均 {valueText(item.average)} / 校均 {valueText(item.schoolAverage)}</span>
                          <small>最高 {valueText(item.max)} / 最低 {valueText(item.min)} / 有效 {item.validCount ?? 0} 人</small>
                        </div>
                      ))}
                    </div>
                  </section>
                )}

                {selectedStudent ? (
                  <section className="glass-subtle ai-evidence-section">
                    <h3>学生画像</h3>
                    <div className="ai-student-profile">
                      <strong>{selectedStudent.studentName}</strong>
                      <span>{selectedStudent.className} / {selectedStudent.studentCode}</span>
                      <span>总分 {valueText(selectedStudent.total)} / 班排 {selectedStudent.classRank ?? "-"} / 校排 {selectedStudent.schoolRank ?? "-"}</span>
                    </div>
                    <ScoreRadarChart subjects={studentRadarSubjects} title="各学科成绩画像" />
                    <div className="ai-subject-grid">
                      {Object.entries(selectedStudent.subjectScores ?? {}).map(([subject, score]) => (
                        <div className="ai-subject-card" key={subject}>
                          <strong>{subject}</strong>
                          <span>{valueText(score)}</span>
                          <small>班排 {selectedStudent.subjectClassRanks?.[subject] ?? "-"} / 校排 {selectedStudent.subjectSchoolRanks?.[subject] ?? "-"}</small>
                        </div>
                      ))}
                    </div>
                    {result.evidence.selectedStudentWeakSubjects?.length ? (
                      <div className="ai-inline-summary">
                        <strong>当前薄弱科目</strong>
                        <span>{result.evidence.selectedStudentWeakSubjects.join("、")}</span>
                      </div>
                    ) : null}
                  </section>
                ) : result.evidence.classWeakSubjects?.length ? (
                  <section className="glass-subtle ai-evidence-section">
                    <h3>班级薄弱科目</h3>
                    <div className="ai-inline-summary">
                      <strong>优先补强</strong>
                      <span>{result.evidence.classWeakSubjects.join("、")}</span>
                    </div>
                  </section>
                ) : null}

                {weakQuestions.length ? (
                  <section className="glass-subtle ai-evidence-section">
                    <h3>{weakRateQuestions.length ? "得分率薄弱小题" : "薄弱小题"}</h3>
                    {rateAnalysis ? <p className="ai-rate-note">{rateAnalysis.message}</p> : null}
                    <div className="ai-question-grid">
                      {weakRateQuestions.length
                        ? weakRateQuestions.map((item, index) => (
                            <div className={`ai-question-card tone-${item.tone || "neutral"}`} key={(item.no ?? item.th ?? index) + "-" + index}>
                              <strong>第 {item.no ?? item.th ?? index + 1} 题</strong>
                              <span>{valueText(item.targetRate)}%</span>
                              <small>
                                均分 {valueText(item.targetAvg)} / {valueText(item.fullScore)}
                                {rateAnalysis?.classMatched ? ` / 较全校 ${signedPercentText(item.rateGap)}` : ""}
                              </small>
                              <small>{item.analysis || item.level || "-"}</small>
                            </div>
                          ))
                        : weakQuestions.map((item, index) => (
                            <div className="ai-question-card tone-neutral" key={(item.no ?? index) + "-" + index}>
                              <strong>第 {item.no} 题</strong>
                              <span>{valueText(item.averageScore)} / {valueText(item.fullScore)}</span>
                              <small>{item.type} / 得分率 {item.averageRate ? `${Math.round(item.averageRate * 100)}%` : "-"}</small>
                            </div>
                          ))}
                    </div>
                  </section>
                ) : null}

                {answerSheets.length ? (
                  <section className="glass-subtle ai-evidence-section">
                    <h3>答题卡证据</h3>
                    <div className="ai-answer-sheet-list">
                      {answerSheets.map((sheet) => (
                        <div className="ai-answer-sheet" key={sheet.subject}>
                          <div>
                            <strong>{sheet.subject}</strong>
                            <span>{answerSheetNotes[sheet.subject] || sheet.note || "未填写人工备注"}</span>
                            {sheet.aiVisionStatus ? (
                              <small className="ai-vision-status">{sheet.aiVisionStatus}</small>
                            ) : null}
                            {sheet.aiVisionSummary ? (
                              <p className="ai-vision-summary">{sheet.aiVisionSummary}</p>
                            ) : null}
                          </div>
                          {sheet.imageUrls.length ? (
                            <div className="ai-paper-links">
                              <button type="button" onClick={() => setActiveAnswerSheetSubject(sheet.subject)}>
                                查看图片并备注
                              </button>
                            </div>
                          ) : (
                            <small>七天未返回该科答题卡图片。</small>
                          )}
                        </div>
                      ))}
                    </div>
                  </section>
                ) : null}

                {activeAnswerSheet ? (
                  <div className="ai-answer-modal-backdrop" role="presentation" onMouseDown={() => setActiveAnswerSheetSubject(null)}>
                    <section
                      className="ai-answer-modal glass"
                      role="dialog"
                      aria-modal="true"
                      aria-label={`${activeAnswerSheet.subject}答题卡预览`}
                      onMouseDown={(event) => event.stopPropagation()}
                    >
                      <div className="ai-answer-modal-head">
                        <div>
                          <strong>{activeAnswerSheet.subject}答题卡</strong>
                          <span>图片识别和文字分析独立运行；这里重跑只会更新当前科目的图片观察。</span>
                        </div>
                        <button type="button" onClick={() => setActiveAnswerSheetSubject(null)}>关闭</button>
                      </div>
                      <div className="ai-answer-modal-body">
                        <div className="ai-answer-image-grid">
                          {activeAnswerSheet.imageUrls.map((url, index) => (
                            <a href={url} target="_blank" rel="noreferrer" className="ai-answer-image-link" key={url}>
                              <img src={url} alt={`${activeAnswerSheet.subject}答题卡 ${index + 1}`} loading="lazy" />
                              <span>原图 {index + 1}</span>
                            </a>
                          ))}
                        </div>
                        <label className="ai-answer-modal-note">
                          {activeAnswerSheet.aiVisionSummary || activeAnswerSheet.aiVisionStatus ? (
                            <div className="ai-modal-vision">
                              <strong>AI 图片识别</strong>
                              {activeAnswerSheet.aiVisionStatus ? (
                                <small className="ai-modal-vision-status">{activeAnswerSheet.aiVisionStatus}</small>
                              ) : null}
                              {activeAnswerSheet.aiVisionSummary ? (
                                <p>{activeAnswerSheet.aiVisionSummary}</p>
                              ) : null}
                            </div>
                          ) : null}
                          图片观察备注
                          <textarea
                            value={answerSheetNotes[activeAnswerSheet.subject] ?? activeAnswerSheet.note ?? ""}
                            onChange={(event) => updateAnswerSheetNote(activeAnswerSheet.subject, event.target.value)}
                            placeholder="例如：作文中心明确但论据单薄；第 17 题步骤缺少受力分析；书写涂改多影响阅卷。"
                          />
                        </label>
                      </div>
                      <div className="ai-answer-modal-actions">
                        <button type="button" className="ghost-action" onClick={() => setActiveAnswerSheetSubject(null)}>保存备注</button>
                        <button
                          type="button"
                          onClick={() => void analyzeAnswerSheetVision(activeAnswerSheet)}
                          disabled={!token || !activeAnswerSheet.imageUrls.length || Boolean(visionAnalyzingSubject)}
                        >
                          {visionAnalyzingSubject === activeAnswerSheet.subject ? <InlineLoading label="图片识别中" /> : "重新识别图片"}
                        </button>
                      </div>
                    </section>
                  </div>
                ) : null}

                {result.evidence.dataWarnings?.length ? (
                  <section className="glass-subtle ai-evidence-section">
                    <h3>数据提醒</h3>
                    {result.evidence.dataWarnings.map((warning) => (
                      <p className="ai-bullet" key={warning}>{warning}</p>
                    ))}
                  </section>
                ) : null}
              </>
            ) : (
              <div className="glass-subtle empty-state">
                {analyzing ? <LoadingState label="AI 正在识别图片并生成分析" /> : "选择班级和考试后生成 AI 分析。"}
              </div>
            )}
          </main>
        </div>
      </section>
    </div>
  );
}
