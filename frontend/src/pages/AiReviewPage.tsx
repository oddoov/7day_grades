import { useEffect, useMemo, useState } from "react";
import { InlineLoading } from "../components/LoadingState";
import { SectionTitle } from "../components/SectionTitle";
import { apiFetch, apiGet, apiPost } from "../lib/api";
import type { StoredProfile } from "../lib/storage";

type Props = {
  token: string | null;
  profile: StoredProfile | null;
};

type ReviewAccountItem = {
  id: number;
  accountName: string;
  loginName: string;
  baseUrl: string;
  tenantCode?: string | null;
  tenantName?: string | null;
  enabled: boolean;
  hasCookie: boolean;
  cookiePreview?: string | null;
};

type ReviewTaskMode = "MANUAL_AI" | "AUTO_AI";
type ReviewTaskStatus = "PENDING" | "RUNNING" | "COMPLETED" | "FAILED";

type ReviewContext = {
  reviewAccountId: number;
  accountName: string;
  baseUrl: string;
  reviewUrl: string;
  yjType: string;
  teacherGuid: string;
  km: string;
  th: string;
  reviewMode: number;
  direction: string;
  viewIndex: number;
};

type ReviewConfig = {
  examName?: string | null;
  userId?: string | null;
  total?: number | null;
  all?: number | null;
  fullScore?: number | null;
  minScore?: number | null;
  maxScore?: number | null;
  tags?: string[];
  questionGroups?: string[];
};

type ReviewIdentityOption = {
  code: string;
  name: string;
  globalRole: number;
  roleName?: string | null;
  source?: string | null;
  selected: boolean;
};

type ReviewTeacherOption = {
  teacherGuid: string;
  teacherName?: string | null;
  userCode?: string | null;
  source?: string | null;
  selected: boolean;
};

type ReviewExamOption = {
  examGuid: string;
  examName: string;
  examRuCode?: string | null;
  examDate?: string | null;
  ruleGuid?: string | null;
  selected: boolean;
};

type ReviewDiscoveryResponse = {
  configured: boolean;
  message: string;
  cookieReady: boolean;
  suggestedContext?: ReviewContext | null;
  identities: ReviewIdentityOption[];
  teachers: ReviewTeacherOption[];
  exams: ReviewExamOption[];
  subjects: string[];
  questionGroups: string[];
  config?: ReviewConfig | null;
};

type ReviewScript = {
  id?: number | null;
  guid: string;
  responseGuid?: string | null;
  evGuid?: string | null;
  imageUrl: string;
  imageUrl2?: string | null;
  imageWidth?: number | null;
  imageHeight?: number | null;
  className?: string | null;
  studentName?: string | null;
  marked: boolean;
  markedTime?: string | null;
};

type ReviewData = {
  all?: number | null;
  selfYj?: number | null;
  nextViewIndex?: number | null;
  scripts: ReviewScript[];
};

type ReviewInitResponse = {
  configured: boolean;
  message: string;
  context?: ReviewContext | null;
  config?: ReviewConfig | null;
  data?: ReviewData | null;
};

type ScoreSuggestionResponse = {
  configured: boolean;
  message: string;
  providerName?: string | null;
  modelName?: string | null;
  suggestedScore?: number | null;
  comment?: string | null;
  rawText?: string | null;
};

type SubmitScoreResponse = {
  success: boolean;
  message: string;
  rawText?: string | null;
};

type ReviewTaskSummary = {
  id: number;
  mode: ReviewTaskMode;
  status: ReviewTaskStatus;
  reviewAccountId: number;
  reviewAccountName: string;
  examGuid?: string | null;
  examName?: string | null;
  subjectName?: string | null;
  taskCode?: string | null;
  teacherGuid?: string | null;
  reviewUrl?: string | null;
  yjType?: string | null;
  reviewMode?: number | null;
  direction?: string | null;
  currentViewIndex?: number | null;
  maxScripts?: number | null;
  totalScripts?: number | null;
  processedScripts?: number | null;
  failedScripts?: number | null;
  totalScore?: number | null;
  lastMessage?: string | null;
};

type ReviewTaskLog = {
  id: number;
  level: string;
  message: string;
  viewIndex?: number | null;
  regionGuid?: string | null;
  score?: number | null;
  createdAt: string;
};

type ReviewTaskDetail = {
  task: ReviewTaskSummary;
  logs: ReviewTaskLog[];
};

type AutoTaskStartRequest = {
  reviewAccountId: number;
  reviewUrl: string;
  examGuid: string;
  examName: string;
  yjType: string;
  teacherGuid: string;
  km: string;
  th: string;
  reviewMode: number;
  direction: string;
  viewIndex: number;
  rubricText: string;
  maxScripts: number;
  mode: ReviewTaskMode;
};

type ReviewForm = {
  reviewAccountId: string;
  reviewUrl: string;
  tenantCode: string;
  tenantName: string;
  globalRole: number;
  examGuid: string;
  examName: string;
  yjType: string;
  teacherGuid: string;
  km: string;
  th: string;
  reviewMode: number;
  direction: string;
  viewIndex: number;
};

const DEFAULT_FORM: ReviewForm = {
  reviewAccountId: "",
  reviewUrl: "",
  tenantCode: "",
  tenantName: "",
  globalRole: 2,
  examGuid: "",
  examName: "",
  yjType: "yj",
  teacherGuid: "",
  km: "英语",
  th: "46",
  reviewMode: 0,
  direction: "1",
  viewIndex: 0,
};

function valueText(value?: number | null) {
  if (value === null || value === undefined || Number.isNaN(Number(value))) {
    return "-";
  }
  return Number(value).toFixed(2).replace(/\.00$/, "");
}

function scoreText(value?: number | null) {
  if (value === null || value === undefined || Number.isNaN(Number(value))) {
    return "";
  }
  return Number(value).toFixed(2).replace(/\.00$/, "");
}

function parseReviewUrl(reviewUrl: string) {
  if (!reviewUrl.trim()) {
    return {};
  }
  try {
    const url = new URL(reviewUrl.trim());
    return {
      yjType: url.searchParams.get("yjType") || "",
      teacherGuid: url.searchParams.get("teacherGuid") || "",
      km: url.searchParams.get("km") || "",
      th: url.searchParams.get("th") || "",
      reviewMode: Number(url.searchParams.get("reviewMode") || 0),
    };
  } catch {
    return {};
  }
}

function nextFormPayload(form: ReviewForm) {
  return {
    reviewAccountId: Number(form.reviewAccountId),
    reviewUrl: form.reviewUrl,
    tenantCode: form.tenantCode,
    tenantName: form.tenantName,
    globalRole: form.globalRole,
    examGuid: form.examGuid,
    examName: form.examName,
    yjType: form.yjType,
    teacherGuid: form.teacherGuid,
    km: form.km,
    th: form.th,
    reviewMode: form.reviewMode,
    direction: form.direction,
    viewIndex: form.viewIndex,
  };
}

function applyContextToForm(current: ReviewForm, context: ReviewContext | null | undefined): ReviewForm {
  if (!context) {
    return current;
  }
  return {
    ...current,
    reviewAccountId: String(context.reviewAccountId ?? current.reviewAccountId),
    reviewUrl: context.reviewUrl ?? current.reviewUrl,
    yjType: context.yjType ?? current.yjType,
    teacherGuid: context.teacherGuid ?? current.teacherGuid,
    km: context.km ?? current.km,
    th: context.th ?? current.th,
    reviewMode: context.reviewMode ?? current.reviewMode,
    direction: context.direction ?? current.direction,
    viewIndex: context.viewIndex ?? current.viewIndex,
  };
}

function taskStatusText(status?: ReviewTaskStatus) {
  switch (status) {
    case "RUNNING":
      return "运行中";
    case "COMPLETED":
      return "已完成";
    case "FAILED":
      return "已失败";
    default:
      return "等待中";
  }
}

function taskModeText(mode?: ReviewTaskMode) {
  return mode === "AUTO_AI" ? "AI 全自动" : "人工 + AI";
}

function scoreDisplay(value?: number | null) {
  if (value === null || value === undefined || Number.isNaN(Number(value))) {
    return "-";
  }
  return Number(value).toFixed(2).replace(/\.00$/, "");
}

export function AiReviewPage({ token, profile }: Props) {
  const [accounts, setAccounts] = useState<ReviewAccountItem[]>([]);
  const [form, setForm] = useState<ReviewForm>(DEFAULT_FORM);
  const [mode, setMode] = useState<ReviewTaskMode>("MANUAL_AI");
  const [rubricText, setRubricText] = useState("");
  const [autoMaxScripts, setAutoMaxScripts] = useState(0);
  const [scoreInput, setScoreInput] = useState("");
  const [remark, setRemark] = useState("");
  const [tag, setTag] = useState("");
  const [duration, setDuration] = useState(60);
  const [initResult, setInitResult] = useState<ReviewInitResponse | null>(null);
  const [suggestion, setSuggestion] = useState<ScoreSuggestionResponse | null>(null);
  const [submitResult, setSubmitResult] = useState<SubmitScoreResponse | null>(null);
  const [taskList, setTaskList] = useState<ReviewTaskSummary[]>([]);
  const [activeTask, setActiveTask] = useState<ReviewTaskDetail | null>(null);
  const [selectedTaskId, setSelectedTaskId] = useState<number | null>(null);
  const [taskLoading, setTaskLoading] = useState(false);
  const [taskStarting, setTaskStarting] = useState(false);
  const [taskMessage, setTaskMessage] = useState("");
  const [discovery, setDiscovery] = useState<ReviewDiscoveryResponse | null>(null);
  const [discovering, setDiscovering] = useState(false);
  const [loading, setLoading] = useState(false);
  const [suggesting, setSuggesting] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [message, setMessage] = useState("");

  useEffect(() => {
    if (!token) {
      return;
    }
    apiFetch<ReviewAccountItem[]>("/settings/review-accounts", { token })
      .then((items) => {
        setAccounts(items);
        const firstUsable = items.find((item) => item.enabled) ?? items[0];
        if (firstUsable) {
          setForm((current) => ({
            ...current,
            reviewAccountId: current.reviewAccountId || String(firstUsable.id),
          }));
        }
      })
      .catch(() => setAccounts([]));
  }, [token]);

  useEffect(() => {
    if (!token) {
      return;
    }
    loadTasks();
    const timer = window.setInterval(() => {
      void loadTasks(false);
    }, 4000);
    return () => window.clearInterval(timer);
  }, [token, selectedTaskId]);

  const currentScript = initResult?.data?.scripts?.[0] ?? null;
  const currentContext = initResult?.context ?? null;
  const currentConfig = initResult?.config ?? null;
  const currentTask = activeTask?.task ?? null;
  const canUse = profile?.role === "ADMIN" || profile?.role === "DIRECTOR" || profile?.role === "TEACHER";
  const subjectOptions = discovery?.subjects?.length ? discovery.subjects : ["语文", "数学", "英语", "物理", "化学", "生物", "政治", "历史", "地理"];
  const questionOptions = discovery?.questionGroups?.length
    ? discovery.questionGroups
    : (currentConfig?.questionGroups?.length ? currentConfig.questionGroups : []);
  const selectedExam = discovery?.exams?.find((exam) => exam.examGuid === form.examGuid);
  const selectedIdentity = discovery?.identities?.find((identity) => identity.code === form.tenantCode && identity.globalRole === form.globalRole);
  const selectedTeacher = discovery?.teachers?.find((teacher) => teacher.teacherGuid === form.teacherGuid);
  const selectedAccount = useMemo(
    () => accounts.find((account) => String(account.id) === form.reviewAccountId),
    [accounts, form.reviewAccountId],
  );

  useEffect(() => {
    if (!selectedAccount) {
      setDiscovery(null);
      return;
    }
    setForm((current) => ({
      ...current,
      tenantCode: current.tenantCode || selectedAccount.tenantCode || "",
      tenantName: current.tenantName || selectedAccount.tenantName || "",
    }));
  }, [selectedAccount]);

  async function loadTasks(showSpinner = true) {
    if (!token) {
      return;
    }
    if (showSpinner) {
      setTaskLoading(true);
    }
    try {
      const tasks = await apiGet<ReviewTaskSummary[]>("/settings/ai-review-tasks", token);
      setTaskList(tasks);
      const selected = selectedTaskId ? tasks.find((item) => item.id === selectedTaskId) : null;
      const active = activeTask?.task ? tasks.find((item) => item.id === activeTask.task.id) : null;
      const target = selected ?? tasks.find((item) => item.status === "RUNNING") ?? tasks[0] ?? null;
      const detailTarget = active?.status === "RUNNING" && !selected ? active : target;
      if (detailTarget) {
        const detail = await apiGet<ReviewTaskDetail>(`/settings/ai-review-tasks/${detailTarget.id}`, token);
        setActiveTask(detail);
        setSelectedTaskId((current) => current ?? detailTarget.id);
      }
    } catch (error) {
      setTaskMessage(error instanceof Error ? error.message : "任务列表加载失败");
    } finally {
      if (showSpinner) {
        setTaskLoading(false);
      }
    }
  }

  async function discoverReview() {
    if (!token || !form.reviewAccountId) {
      setMessage("请先选择阅卷账号。");
      return;
    }
    setDiscovering(true);
    setMessage("");
    try {
      const result = await apiPost<ReviewDiscoveryResponse>("/settings/ai-review/discover", nextFormPayload(form), token);
      setDiscovery(result);
      setForm((current) => applyContextToForm(current, result.suggestedContext));
      if (result.identities?.length) {
        const pickedIdentity = result.identities.find((item) => item.selected) ?? result.identities[0];
        setForm((current) => ({
          ...current,
          tenantCode: pickedIdentity.code || current.tenantCode,
          tenantName: pickedIdentity.name || current.tenantName,
          globalRole: pickedIdentity.globalRole ?? current.globalRole,
        }));
      }
      if (result.teachers?.length) {
        const pickedTeacher = result.teachers.find((item) => item.selected) ?? result.teachers[0];
        setForm((current) => ({
          ...current,
          teacherGuid: pickedTeacher.teacherGuid || current.teacherGuid,
        }));
      }
      if (result.exams?.length) {
        const pickedExam = result.exams.find((item) => item.selected) ?? result.exams[0];
        setForm((current) => ({
          ...current,
          examGuid: pickedExam.examGuid || current.examGuid,
          examName: pickedExam.examName || current.examName,
        }));
      }
      setMessage(result.message);
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "自动读取失败");
    } finally {
      setDiscovering(false);
    }
  }

  async function ensureReviewDiscovery() {
    if (!token || !form.reviewAccountId) {
      return null;
    }
    const needDiscovery = !discovery
      || !form.teacherGuid.trim()
      || !form.examGuid.trim()
      || !form.km.trim()
      || !form.th.trim();
    if (!needDiscovery) {
      return discovery;
    }
    const result = await apiPost<ReviewDiscoveryResponse>("/settings/ai-review/discover", nextFormPayload(form), token);
    setDiscovery(result);
    setForm((current) => {
      const next = applyContextToForm(current, result.suggestedContext);
      const pickedIdentity = result.identities?.find((item) => item.selected) ?? result.identities?.[0];
      const pickedTeacher = result.teachers?.find((item) => item.selected) ?? result.teachers?.[0];
      const pickedExam = result.exams?.find((item) => item.selected) ?? result.exams?.[0];
      return {
        ...next,
        tenantCode: pickedIdentity?.code || next.tenantCode,
        tenantName: pickedIdentity?.name || next.tenantName,
        globalRole: pickedIdentity?.globalRole ?? next.globalRole,
        teacherGuid: pickedTeacher?.teacherGuid || next.teacherGuid,
        examGuid: pickedExam?.examGuid || next.examGuid,
        examName: pickedExam?.examName || next.examName,
      };
    });
    return result;
  }

  async function startAutoTask() {
    if (!token || !form.reviewAccountId) {
      setTaskMessage("请先选择阅卷账号。");
      return;
    }
    setTaskStarting(true);
    setTaskMessage("");
    try {
      const discovered = await ensureReviewDiscovery();
      const suggested = discovered?.suggestedContext;
      const teacherGuid = suggested?.teacherGuid || form.teacherGuid;
      const km = suggested?.km || form.km;
      const th = suggested?.th || form.th;
      const reviewUrl = suggested?.reviewUrl || form.reviewUrl;
      const yjType = suggested?.yjType || form.yjType;
      const reviewMode = suggested?.reviewMode ?? form.reviewMode;
      const direction = suggested?.direction || form.direction;
      const viewIndex = suggested?.viewIndex ?? form.viewIndex;
      const examGuid = form.examGuid || (discovered?.exams?.find((item) => item.selected) ?? discovered?.exams?.[0])?.examGuid || "";
      const examName = form.examName || (discovered?.exams?.find((item) => item.selected) ?? discovered?.exams?.[0])?.examName || initResult?.config?.examName || "";
      const payload: AutoTaskStartRequest = {
        reviewAccountId: Number(form.reviewAccountId),
        reviewUrl,
        examGuid,
        examName,
        yjType,
        teacherGuid,
        km,
        th,
        reviewMode,
        direction,
        viewIndex,
        rubricText,
        maxScripts: Math.max(0, autoMaxScripts),
        mode: "AUTO_AI",
      };
      const result = await apiPost<ReviewTaskDetail>("/settings/ai-review-tasks/start", payload, token);
      setActiveTask(result);
      setSelectedTaskId(result.task.id);
      setTaskMessage("自动阅卷任务已启动，正在后台处理。");
      await loadTasks(false);
    } catch (error) {
      setTaskMessage(error instanceof Error ? error.message : "自动阅卷启动失败");
    } finally {
      setTaskStarting(false);
    }
  }

  async function selectTask(taskId: number) {
    if (!token) {
      return;
    }
    setSelectedTaskId(taskId);
    setTaskLoading(true);
    try {
      const detail = await apiGet<ReviewTaskDetail>(`/settings/ai-review-tasks/${taskId}`, token);
      setActiveTask(detail);
    } catch (error) {
      setTaskMessage(error instanceof Error ? error.message : "任务详情加载失败");
    } finally {
      setTaskLoading(false);
    }
  }

  function updateReviewUrl(reviewUrl: string) {
    const parsed = parseReviewUrl(reviewUrl);
    setForm((current) => ({
      ...current,
      reviewUrl,
      yjType: parsed.yjType || current.yjType,
      teacherGuid: parsed.teacherGuid || current.teacherGuid,
      km: parsed.km || current.km,
      th: parsed.th || current.th,
      reviewMode: Number.isFinite(parsed.reviewMode) ? parsed.reviewMode || 0 : current.reviewMode,
    }));
  }

  function selectIdentity(value: string) {
    const identity = discovery?.identities?.find((item) => `${item.code}|${item.globalRole}` === value);
    if (!identity) {
      return;
    }
    setForm((current) => ({
      ...current,
      tenantCode: identity.code,
      tenantName: identity.name || current.tenantName,
      globalRole: identity.globalRole ?? current.globalRole,
    }));
  }

  function selectExam(examGuid: string) {
    const exam = discovery?.exams?.find((item) => item.examGuid === examGuid);
    setForm((current) => ({
      ...current,
      examGuid,
      examName: exam?.examName || current.examName,
    }));
  }

  async function initReview(viewIndex = form.viewIndex) {
    if (!token || !form.reviewAccountId) {
      setMessage("请先选择阅卷账号。");
      return;
    }
    setLoading(true);
    setMessage("");
    setSubmitResult(null);
    try {
      const discovered = await ensureReviewDiscovery();
      const suggested = discovered?.suggestedContext;
      const result = await apiPost<ReviewInitResponse>("/settings/ai-review/init", {
        ...nextFormPayload({
          ...form,
          reviewUrl: suggested?.reviewUrl || form.reviewUrl,
          yjType: suggested?.yjType || form.yjType,
          teacherGuid: suggested?.teacherGuid || form.teacherGuid,
          km: suggested?.km || form.km,
          th: suggested?.th || form.th,
          reviewMode: suggested?.reviewMode ?? form.reviewMode,
          direction: suggested?.direction || form.direction,
          viewIndex,
        }),
        viewIndex,
      }, token);
      setInitResult(result);
      setSuggestion(null);
      if (result.context) {
        setForm((current) => applyContextToForm({ ...current, viewIndex }, result.context));
      }
      setMessage(result.message);
    } catch (error) {
      setInitResult(null);
      setMessage(error instanceof Error ? error.message : "阅卷初始化失败");
    } finally {
      setLoading(false);
    }
  }

  async function suggestScore() {
    if (!token || !currentScript) {
      setMessage("请先初始化并加载一份答卷。");
      return;
    }
    setSuggesting(true);
    setMessage("");
    try {
      const result = await apiPost<ScoreSuggestionResponse>("/settings/ai-review/suggest-score", {
        ...nextFormPayload(form),
        script: currentScript,
        rubricText,
      }, token);
      setSuggestion(result);
      if (result.suggestedScore !== null && result.suggestedScore !== undefined) {
        setScoreInput(scoreText(result.suggestedScore));
      }
      setRemark(result.comment || "");
      setMessage(result.message);
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "AI 建议分失败");
    } finally {
      setSuggesting(false);
    }
  }

  async function submitScore() {
    if (!token || !currentScript) {
      setMessage("请先初始化并加载一份答卷。");
      return;
    }
    if (scoreInput.trim() === "") {
      setMessage("请填写分数，0 分也要明确填 0。");
      return;
    }
    const finalScore = Number(scoreInput);
    if (!Number.isFinite(finalScore)) {
      setMessage("分数格式不正确。");
      return;
    }
    const maxScore = currentConfig?.maxScore ?? currentConfig?.fullScore;
    if (maxScore !== null && maxScore !== undefined && finalScore > Number(maxScore)) {
      setMessage(`分数不能超过 ${valueText(maxScore)}。`);
      return;
    }
    setSubmitting(true);
    setSubmitResult(null);
    setMessage("");
    try {
      const result = await apiPost<SubmitScoreResponse>("/settings/ai-review/submit-score", {
        reviewAccountId: Number(form.reviewAccountId),
        reviewUrl: form.reviewUrl,
        yjType: currentContext?.yjType ?? form.yjType,
        teacherGuid: currentContext?.teacherGuid ?? form.teacherGuid,
        km: currentContext?.km ?? form.km,
        th: currentContext?.th ?? form.th,
        direction: currentContext?.direction ?? form.direction,
        regionGuid: currentScript.guid,
        score: finalScore,
        remark,
        tag,
        duration,
      }, token);
      setSubmitResult(result);
      setMessage(result.message);
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "提交分数失败");
    } finally {
      setSubmitting(false);
    }
  }

  function goNext() {
    const nextViewIndex = initResult?.data?.nextViewIndex ?? form.viewIndex + 1;
    setForm((current) => ({ ...current, viewIndex: nextViewIndex }));
    setScoreInput("");
    setRemark("");
    setTag("");
    void initReview(nextViewIndex);
  }

  if (!canUse) {
    return (
      <div className="page-stack">
        <section className="glass section">
          <SectionTitle eyebrow="AI Review" title="AI 阅卷" description="当前角色没有阅卷权限。" />
        </section>
      </div>
    );
  }

  return (
    <div className="page-stack">
      <section className="glass section">
        <SectionTitle
          eyebrow="AI Review"
          title="AI 阅卷"
          description={mode === "AUTO_AI"
            ? "AI 全自动阅卷会在后台循环拉取答卷、图片识别给分并提交七天，页面提供进度和日志反馈。"
            : "人工 + AI 阅卷会先拉取当前答卷图片，再用 OpenAI 图片识别给建议分，最后由老师人工确认提交。"}
        />

        <div className="review-workbench">
          <aside className="review-panel glass-subtle">
            <div className="review-mode-switch" role="tablist" aria-label="AI 阅卷模式">
              <button
                type="button"
                className={mode === "MANUAL_AI" ? "active" : ""}
                onClick={() => setMode("MANUAL_AI")}
              >
                人工 + AI
              </button>
              <button
                type="button"
                className={mode === "AUTO_AI" ? "active" : ""}
                onClick={() => setMode("AUTO_AI")}
              >
                AI 全自动
              </button>
            </div>
            <label>
              阅卷账号
              <select value={form.reviewAccountId} onChange={(event) => setForm({ ...form, reviewAccountId: event.target.value })}>
                <option value="">选择七天阅卷账号</option>
                {accounts.map((account) => (
                  <option key={account.id} value={account.id}>
                    {account.accountName} / {account.loginName}
                  </option>
                ))}
              </select>
            </label>
            {selectedAccount ? (
              <div className="review-status-line">
                <span>{selectedIdentity ? `${selectedIdentity.name} / ${selectedIdentity.roleName || "老师"}` : (selectedAccount.tenantName || selectedAccount.tenantCode || selectedAccount.baseUrl)}</span>
                <strong>登录态由系统自动维护</strong>
              </div>
            ) : null}
            <div className="review-field-grid">
              <label>
                科目
                <select value={form.km} onChange={(event) => setForm({ ...form, km: event.target.value })}>
                  {subjectOptions.map((subject) => <option value={subject} key={subject}>{subject}</option>)}
                </select>
              </label>
              <label>
                题号
                {questionOptions.length ? (
                  <select value={form.th} onChange={(event) => setForm({ ...form, th: event.target.value })}>
                    {questionOptions.map((question) => <option value={question} key={question}>{question}</option>)}
                  </select>
                ) : (
                  <input value={form.th} onChange={(event) => setForm({ ...form, th: event.target.value })} />
                )}
              </label>
            </div>
            <details className="review-advanced">
              <summary>高级参数</summary>
              <label>
                身份 / 学校
                <select
                  value={form.tenantCode ? `${form.tenantCode}|${form.globalRole}` : ""}
                  onChange={(event) => selectIdentity(event.target.value)}
                  disabled={!discovery?.identities?.length}
                >
                  <option value="">{discovery?.identities?.length ? "选择身份" : "自动读取后可选择"}</option>
                  {(discovery?.identities || []).map((identity) => (
                    <option key={`${identity.code}|${identity.globalRole}`} value={`${identity.code}|${identity.globalRole}`}>
                      {identity.name || identity.code} / {identity.roleName || `身份 ${identity.globalRole}`}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                考试
                <select value={form.examGuid} onChange={(event) => selectExam(event.target.value)} disabled={!discovery?.exams?.length}>
                  <option value="">{discovery?.exams?.length ? "选择考试" : "自动读取后可选择"}</option>
                  {(discovery?.exams || []).map((exam) => (
                    <option key={exam.examGuid} value={exam.examGuid}>
                      {exam.examName || exam.examGuid}
                    </option>
                  ))}
                </select>
                {selectedExam ? <small className="muted">RuleGuid {selectedExam.ruleGuid || "-"} / {selectedExam.examRuCode || form.tenantCode || "-"}</small> : null}
              </label>
              <label>
                评卷老师
                <select value={form.teacherGuid} onChange={(event) => setForm({ ...form, teacherGuid: event.target.value })} disabled={!discovery?.teachers?.length}>
                  <option value="">{discovery?.teachers?.length ? "选择老师" : "系统会自动读取，失败时再手填"}</option>
                  {(discovery?.teachers || []).map((teacher) => (
                    <option key={teacher.teacherGuid} value={teacher.teacherGuid}>
                      {teacher.teacherName || teacher.userCode || "当前教师"} / {teacher.teacherGuid}
                    </option>
                  ))}
                </select>
                {selectedTeacher ? <small className="muted">{selectedTeacher.source || ""}</small> : null}
              </label>
              <label>
                阅卷页面链接
                <textarea
                  value={form.reviewUrl}
                  onChange={(event) => updateReviewUrl(event.target.value)}
                  placeholder="通常不用填；自动读取失败时可粘贴七天阅卷页面链接辅助识别"
                />
              </label>
              <div className="review-field-grid">
                <label>
                  yjType
                  <input value={form.yjType} onChange={(event) => setForm({ ...form, yjType: event.target.value })} />
                </label>
                <label>
                  reviewMode
                  <input type="number" value={form.reviewMode} onChange={(event) => setForm({ ...form, reviewMode: Number(event.target.value) || 0 })} />
                </label>
                <label>
                  direction
                  <input value={form.direction} onChange={(event) => setForm({ ...form, direction: event.target.value })} />
                </label>
                <label>
                  viewIndex
                  <input
                    type="number"
                    min={0}
                    value={form.viewIndex}
                    onChange={(event) => setForm({ ...form, viewIndex: Math.max(0, Number(event.target.value) || 0) })}
                  />
                </label>
              </div>
              <label>
                teacherGuid
                <input value={form.teacherGuid} onChange={(event) => setForm({ ...form, teacherGuid: event.target.value })} />
              </label>
              <small className="muted">这些参数通常会由账号登录和自动读取配置补齐，只有自动读取失败时再展开处理。</small>
            </details>
            {mode === "AUTO_AI" ? (
              <label>
                最多自动评卷
                <input
                  type="number"
                  min={0}
                  value={autoMaxScripts}
                  onChange={(event) => setAutoMaxScripts(Math.max(0, Number(event.target.value) || 0))}
                />
                <small className="muted">填 0 会按七天返回的待评数量持续跑完；试跑可以填 1。</small>
              </label>
            ) : null}
            <div className="review-actions">
              <button type="button" className="ghost-action" onClick={discoverReview} disabled={discovering || !form.reviewAccountId}>
                {discovering ? <InlineLoading label="读取中" /> : "自动读取配置"}
              </button>
              <button type="button" className="ai-primary-button" onClick={() => void initReview()} disabled={loading || !form.reviewAccountId}>
                {loading ? <InlineLoading label="初始化中" /> : "初始化并拉取答卷"}
              </button>
              {mode === "AUTO_AI" ? (
                <button type="button" className="ai-primary-button danger-button" onClick={startAutoTask} disabled={taskStarting || !form.reviewAccountId}>
                  {taskStarting ? <InlineLoading label="启动中" /> : "启动全自动阅卷"}
                </button>
              ) : null}
            </div>
            {message ? <div className="review-message">{message}</div> : null}
            {taskMessage ? <div className="review-message">{taskMessage}</div> : null}
          </aside>

          <div className="review-main">
            <section className="review-summary glass-subtle">
              <div>
                <strong>{currentConfig?.examName || "尚未初始化"}</strong>
                <span>{currentContext ? `${currentContext.km} 第 ${currentContext.th} 题 / viewIndex ${currentContext.viewIndex}` : "选择阅卷账号后即可自动读取并拉取答卷数据"}</span>
              </div>
              <div className="review-summary-tags">
                <span>满分 {valueText(currentConfig?.fullScore)}</span>
                <span>待评 {valueText(currentConfig?.total)}</span>
                <span>总量 {valueText(currentConfig?.all)}</span>
              </div>
            </section>

            {mode === "AUTO_AI" ? (
              <section className="review-task-board glass-subtle">
                <div className="review-script-head">
                  <div>
                    <strong>自动阅卷任务</strong>
                    <span>{taskLoading ? <InlineLoading label="刷新任务状态" /> : (currentTask?.lastMessage || "还没有启动自动阅卷任务")}</span>
                  </div>
                  <div className="review-actions">
                    <button type="button" className="ghost-action" onClick={() => void loadTasks()} disabled={taskLoading}>
                      {taskLoading ? <InlineLoading label="刷新中" /> : "刷新"}
                    </button>
                  </div>
                </div>
                {currentTask ? (
                  <>
                    <div className="review-task-stats">
                      <span>{taskModeText(currentTask.mode)} / {taskStatusText(currentTask.status)}</span>
                      <span>已评 {currentTask.processedScripts ?? 0} / {currentTask.totalScripts || currentTask.maxScripts || "-"}</span>
                      <span>失败 {currentTask.failedScripts ?? 0}</span>
                      <span>总分 {scoreDisplay(currentTask.totalScore)}</span>
                      <span>viewIndex {currentTask.currentViewIndex ?? 0}</span>
                    </div>
                    {taskList.length ? (
                      <div className="review-task-list">
                        {taskList.slice(0, 6).map((task) => (
                          <button
                            type="button"
                            key={task.id}
                            className={task.id === currentTask.id ? "active" : ""}
                            onClick={() => void selectTask(task.id)}
                          >
                            <strong>#{task.id} {task.subjectName || form.km} 第 {task.taskCode || form.th} 题</strong>
                            <span>{taskStatusText(task.status)} / 已评 {task.processedScripts ?? 0}</span>
                          </button>
                        ))}
                      </div>
                    ) : null}
                    <div className="review-log-list">
                      {(activeTask?.logs || []).length ? (activeTask?.logs || []).slice().reverse().map((log) => (
                        <article className={`review-log-item level-${log.level.toLowerCase()}`} key={log.id}>
                          <strong>{log.level}</strong>
                          <span>{log.createdAt?.replace("T", " ") || ""}</span>
                          <p>{log.message}</p>
                          <small>
                            viewIndex {log.viewIndex ?? "-"}{log.score !== null && log.score !== undefined ? ` / 得分 ${scoreDisplay(log.score)}` : ""}
                          </small>
                        </article>
                      )) : (
                        <div className="muted">任务日志会在后台处理时持续写入。</div>
                      )}
                    </div>
                  </>
                ) : (
                  <div className="muted">选择账号后，系统会自动读取老师身份、考试、科目和题号，再启动全自动阅卷。</div>
                )}
              </section>
            ) : null}

            {mode === "MANUAL_AI" && currentScript ? (
              <section className="review-script-card glass-subtle">
                <div className="review-script-head">
                  <div>
                    <strong>试题ID：{currentScript.id ?? "-"}</strong>
                    <span>{currentScript.guid}</span>
                  </div>
                  <div className="review-actions">
                    <button type="button" className="ghost-action" onClick={goNext} disabled={loading}>下一份</button>
                  </div>
                </div>
                <a className="review-image-link" href={currentScript.imageUrl} target="_blank" rel="noreferrer">
                  <img src={currentScript.imageUrl} alt={`第 ${currentContext?.th ?? ""} 题答卷`} />
                </a>
              </section>
            ) : mode === "MANUAL_AI" ? (
              <section className="glass-subtle empty-state">
                {initResult ? initResult.message : "还没有拉取答卷。"}
              </section>
            ) : null}

            {mode === "MANUAL_AI" ? <section className="review-score-box glass-subtle">
              <label>
                评分规则
                <textarea
                  value={rubricText}
                  onChange={(event) => setRubricText(event.target.value)}
                  placeholder="可粘贴英语作文评分细则；不填则按满分、完整度、语言表达、错误情况估分。"
                />
              </label>
              <div className="review-actions">
                <button type="button" className="ai-primary-button" onClick={suggestScore} disabled={suggesting || !currentScript}>
                  {suggesting ? <InlineLoading label="AI 识别中" /> : "AI 建议分"}
                </button>
              </div>
              {suggestion ? (
                <div className="review-ai-result">
                  <strong>{suggestion.message}</strong>
                  <span>{suggestion.providerName || "OpenAI"} / {suggestion.modelName || "gpt-5.4"}</span>
                  <p>{suggestion.comment || suggestion.rawText || "AI 未返回说明。"}</p>
                </div>
              ) : null}
              <div className="review-field-grid">
                <label>
                  最终分数
                  <input
                    type="number"
                    min={0}
                    max={currentConfig?.maxScore ?? currentConfig?.fullScore ?? undefined}
                    step={0.5}
                    value={scoreInput}
                    onChange={(event) => setScoreInput(event.target.value)}
                    placeholder="0"
                  />
                </label>
                <label>
                  duration
                  <input type="number" min={1} value={duration} onChange={(event) => setDuration(Math.max(1, Number(event.target.value) || 1))} />
                </label>
                <label>
                  标签
                  <select value={tag} onChange={(event) => setTag(event.target.value)}>
                    <option value="">不打标签</option>
                    {(currentConfig?.tags || []).map((item) => <option value={item} key={item}>{item}</option>)}
                  </select>
                </label>
              </div>
              <label>
                备注
                <textarea value={remark} onChange={(event) => setRemark(event.target.value)} placeholder="提交给七天的 remark，可留空。" />
              </label>
              <div className="review-actions">
                <button type="button" className="ai-primary-button" onClick={submitScore} disabled={submitting || !currentScript}>
                  {submitting ? <InlineLoading label="提交中" /> : "确认提交到七天"}
                </button>
                {submitResult ? <span className={submitResult.success ? "review-ok" : "error-text"}>{submitResult.message}</span> : null}
              </div>
            </section> : (
              <section className="review-score-box glass-subtle">
                <label>
                  评分规则
                  <textarea
                    value={rubricText}
                    onChange={(event) => setRubricText(event.target.value)}
                    placeholder="建议粘贴本题评分细则；全自动会用同一份规则给每份答卷估分并提交。"
                  />
                </label>
              </section>
            )}
          </div>
        </div>
      </section>
    </div>
  );
}
