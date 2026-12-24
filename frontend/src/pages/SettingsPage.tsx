import { useEffect, useMemo, useState } from "react";
import { useScoreSync, type ScoreSyncResult } from "../lib/scoreSync";
import { BrainCircuit, Mail, Network, RefreshCw, School, ScrollText, SlidersHorizontal } from "lucide-react";
import { SevenDayRoutes } from "../components/SevenDayRoutes";
import { InlineLoading } from "../components/LoadingState";
import { SiteAssetSettings } from "../components/SiteAssetSettings";
import { SectionTitle } from "../components/SectionTitle";
import { providers } from "../lib/mock";
import { apiFetch, apiPost, apiPut } from "../lib/api";
import { DEFAULT_SITE_CONTENT, type SiteContent } from "../lib/siteContent";
import { UI_THEMES, type UiTheme } from "../lib/uiTheme";
import { hasFeature } from "../lib/permissions";
import type { StoredProfile } from "../lib/storage";

type Props = {
  profile: StoredProfile | null;
  token: string | null;
  role?: string | null;
  siteContent?: SiteContent;
  onSiteContentChange?: (content: SiteContent) => void;
  uiTheme: UiTheme;
  onThemeChange: (theme: UiTheme) => void;
};

type ProviderItem = {
  id: number;
  providerName: string;
  host: string;
  port: number;
  username: string;
  password: string;
  senderName: string;
  senderEmail: string;
  enabled: boolean;
};

type SevenDayStatus = {
  configured: boolean;
  baseUrl: string;
  userCodeMasked: string;
  schoolCode: string;
};

type SevenDaySyncResult = ScoreSyncResult;

const QUESTION_SCORE_SUBJECTS = ["语文", "数学", "英语", "物理", "化学", "生物", "历史", "政治", "地理"];

type OperationLogItem = {
  id: number;
  operatorUserId?: number | null;
  operatorUsername?: string | null;
  operatorDisplayName?: string | null;
  feature: string;
  action: string;
  status: "RUNNING" | "SUCCESS" | "FAILED" | "SKIPPED" | string;
  requestSummary?: string | null;
  resultSummary?: string | null;
  errorMessage?: string | null;
  durationMs?: number | null;
  createdAt?: string | null;
  updatedAt?: string | null;
};

type OperationLogDetail = OperationLogItem & {
  rawLog?: string | null;
};

type ClassOption = {
  id: number;
  gradeName: string;
  gradeCode: string;
  classCode: string;
  className: string;
};

type ClassGradeDraft = {
  gradeCode: string;
  gradeName: string;
};

const CLASS_GRADE_OPTIONS = [
  { code: "G1", name: "高一" },
  { code: "G2", name: "高二" },
  { code: "G3", name: "高三" },
  { code: "G4", name: "高四" },
];

type ReviewAccountItem = {
  id: number;
  ownerUserId: number;
  ownerDisplayName: string;
  providerCode: string;
  accountName: string;
  loginName: string;
  baseUrl: string;
  tenantCode?: string | null;
  tenantName?: string | null;
  enabled: boolean;
  hasPassword: boolean;
  hasCookie: boolean;
  cookiePreview?: string | null;
  notes?: string | null;
};

type ReviewAccountForm = {
  id?: number;
  ownerUserId?: number;
  providerCode: string;
  accountName: string;
  loginName: string;
  password: string;
  baseUrl: string;
  tenantCode: string;
  tenantName: string;
  cookieText: string;
  enabled: boolean;
  notes: string;
};

type AiReviewConfig = {
  id?: number;
  providerCode: string;
  providerName: string;
  apiBaseUrl: string;
  modelName: string;
  enabled: boolean;
  hasApiKey: boolean;
};

type AiProviderConfigs = {
  text: AiReviewConfig;
  vision: AiReviewConfig;
};

type AiConfigForm = {
  providerCode: string;
  providerName: string;
  apiBaseUrl: string;
  modelName: string;
  apiKey: string;
  enabled: boolean;
};

type ReviewDiscoveryIdentity = {
  code: string;
  name: string;
  globalRole: number;
  roleName?: string | null;
};

type ReviewDiscoveryResponse = {
  configured: boolean;
  message: string;
  cookieReady: boolean;
  identities: ReviewDiscoveryIdentity[];
};

const DEFAULT_REVIEW_ACCOUNT_FORM: ReviewAccountForm = {
  providerCode: "SEPTNET_REVIEW",
  accountName: "",
  loginName: "",
  password: "",
  baseUrl: "https://yj.7net.cc",
  tenantCode: "",
  tenantName: "",
  cookieText: "",
  enabled: true,
  notes: "",
};

const DEFAULT_AI_TEXT_FORM: AiConfigForm = {
  providerCode: "DEEPSEEK",
  providerName: "DeepSeek",
  apiBaseUrl: "https://api.deepseek.com",
  modelName: "deepseek-v4-flash",
  apiKey: "",
  enabled: true,
};

const DEFAULT_AI_VISION_FORM: AiConfigForm = {
  providerCode: "OPENAI_VISION",
  providerName: "OpenAI",
  apiBaseUrl: "https://api.openai.com/v1",
  modelName: "gpt-5.4",
  apiKey: "",
  enabled: true,
};

function reviewAccountToForm(account: ReviewAccountItem): ReviewAccountForm {
  return {
    id: account.id,
    ownerUserId: account.ownerUserId,
    providerCode: account.providerCode || "SEPTNET_REVIEW",
    accountName: account.accountName || "",
    loginName: account.loginName || "",
    password: "",
    baseUrl: account.baseUrl || "https://yj.7net.cc",
    tenantCode: account.tenantCode || "",
    tenantName: account.tenantName || "",
    cookieText: "",
    enabled: account.enabled,
    notes: account.notes || "",
  };
}

function aiConfigToForm(config: AiReviewConfig | null | undefined, fallback: AiConfigForm): AiConfigForm {
  return {
    providerCode: config?.providerCode || fallback.providerCode,
    providerName: config?.providerName || fallback.providerName,
    apiBaseUrl: config?.apiBaseUrl || fallback.apiBaseUrl,
    modelName: config?.modelName || fallback.modelName,
    apiKey: "",
    enabled: config?.enabled ?? fallback.enabled,
  };
}

function formatDateTime(value?: string | null) {
  if (!value) {
    return "-";
  }
  const normalized = value.includes("T") ? value : value.replace(" ", "T");
  const date = new Date(normalized);
  if (Number.isNaN(date.getTime())) {
    return value;
  }
  return date.toLocaleString("zh-CN", { hour12: false });
}

function operationStatusLabel(status: string) {
  const labels: Record<string, string> = {
    RUNNING: "运行中",
    SUCCESS: "成功",
    FAILED: "失败",
    SKIPPED: "跳过",
  };
  return labels[status] ?? status;
}

function operationStatusClass(status: string) {
  return `operation-status status-${status.toLowerCase()}`;
}

function operationFeatureLabel(feature: string) {
  const labels: Record<string, string> = {
    SEVEN_DAY_SYNC: "成绩同步",
    GRADE_NOTIFY: "成绩通知",
    GRADE_PUBLISH: "发布成绩",
  };
  return labels[feature] ?? feature;
}

export function SettingsPage({ profile, role, token, siteContent = DEFAULT_SITE_CONTENT, onSiteContentChange, uiTheme, onThemeChange }: Props) {
  const [activeSection, setActiveSection] = useState("system");
  const [items, setItems] = useState<ProviderItem[]>([]);
  const [editing, setEditing] = useState<ProviderItem | null>(null);
  const [syncStatus, setSyncStatus] = useState<SevenDayStatus | null>(null);
  const [syncForm, setSyncForm] = useState({
    classCode: "",
    recentExamCount: 5,
    includeUnpublished: true,
    includeQuestionScores: true,
    questionScoreSubjects: [...QUESTION_SCORE_SUBJECTS],
  });
  const [classOptions, setClassOptions] = useState<ClassOption[]>([]);
  const [classGradeDrafts, setClassGradeDrafts] = useState<Record<number, ClassGradeDraft>>({});
  const [savingClassId, setSavingClassId] = useState<number | null>(null);
  const [classManagementMessage, setClassManagementMessage] = useState("");
  const scoreSync = useScoreSync(token, hasFeature(profile, "SCORE_SYNC"));
  const syncing = scoreSync.busy;
  const [syncResult, setSyncResult] = useState<SevenDaySyncResult | null>(null);
  const [operationLogs, setOperationLogs] = useState<OperationLogItem[]>([]);
  const [operationLogDetail, setOperationLogDetail] = useState<OperationLogDetail | null>(null);
  const [loadingOperationLogId, setLoadingOperationLogId] = useState<number | null>(null);
  const [siteCopy, setSiteCopy] = useState<SiteContent>(siteContent);
  const [reviewAccounts, setReviewAccounts] = useState<ReviewAccountItem[]>([]);
  const [reviewAccountForm, setReviewAccountForm] = useState<ReviewAccountForm>(DEFAULT_REVIEW_ACCOUNT_FORM);
  const [reviewAccountMessage, setReviewAccountMessage] = useState("");
  const [reviewAccountDiscovering, setReviewAccountDiscovering] = useState(false);
  const [aiConfigs, setAiConfigs] = useState<AiProviderConfigs | null>(null);
  const [aiTextForm, setAiTextForm] = useState<AiConfigForm>(DEFAULT_AI_TEXT_FORM);
  const [aiVisionForm, setAiVisionForm] = useState<AiConfigForm>(DEFAULT_AI_VISION_FORM);
  const [aiConfigMessage, setAiConfigMessage] = useState("");

  useEffect(() => {
    if (!scoreSync.task || scoreSync.task.status === "RUNNING") return;
    if (scoreSync.task.result) setSyncResult(scoreSync.task.result);
    void loadOperationLogs();
  }, [scoreSync.task?.id, scoreSync.task?.status]);

  useEffect(() => {
    if (!token) {
      return;
    }
    apiFetch<ProviderItem[]>("/settings/smtp-providers", { token })
      .then(setItems)
      .catch(() => setItems([]));
    apiFetch<SevenDayStatus>("/settings/seven-day-status", { token })
      .then(setSyncStatus)
      .catch(() => setSyncStatus(null));
    apiFetch<ClassOption[]>("/users/classes", { token })
      .then((result) => {
        setClassOptions(result);
        setClassGradeDrafts(result.reduce<Record<number, ClassGradeDraft>>((drafts, item) => {
          drafts[item.id] = {
            gradeCode: item.gradeCode || "G2",
            gradeName: item.gradeName || "高二",
          };
          return drafts;
        }, {}));
      })
      .catch(() => setClassOptions([]));
    apiFetch<ReviewAccountItem[]>("/settings/review-accounts", { token })
      .then(setReviewAccounts)
      .catch(() => setReviewAccounts([]));
    apiFetch<AiProviderConfigs>("/settings/ai-provider-configs", { token })
      .then((result) => {
        setAiConfigs(result);
        setAiTextForm(aiConfigToForm(result.text, DEFAULT_AI_TEXT_FORM));
        setAiVisionForm(aiConfigToForm(result.vision, DEFAULT_AI_VISION_FORM));
      })
      .catch(() => setAiConfigs(null));
    loadOperationLogs();
  }, [token]);

  useEffect(() => {
    if (!editing && items.length) {
      setEditing(items[0]);
    }
  }, [items, editing]);

  useEffect(() => {
    setSiteCopy(siteContent);
  }, [siteContent]);

  useEffect(() => {
    document.getElementById(`settings-tab-${activeSection}`)?.scrollIntoView({
      behavior: "auto",
      block: "nearest",
      inline: "center",
    });
  }, [activeSection]);

  const data = useMemo(() => (
    items.length
      ? items.map((item) => ({
          id: item.id,
          name: item.providerName,
          status: item.enabled ? "启用中" : "备用",
          host: item.host,
          tag: item.enabled ? "当前" : "备份",
        }))
      : providers
  ), [items]);

  async function saveProvider() {
    if (!token || !editing) {
      return;
    }
    const result = await apiPost<ProviderItem[]>("/settings/smtp-providers", editing, token);
    setItems(result);
    setEditing(result.find((item) => item.id === editing.id) ?? result[0] ?? null);
  }

  async function syncSevenDayScores() {
    if (!token) {
      return;
    }
    if (syncForm.includeQuestionScores && !syncForm.questionScoreSubjects.length) {
      setSyncResult({
        configured: true,
        message: "已开启小题分同步，请至少选择一个科目",
        classCode: syncForm.classCode,
        requestedExamCount: syncForm.recentExamCount,
        syncedExamCount: 0,
        upsertedScoreCount: 0,
        examNames: [],
        includeUnpublished: syncForm.includeUnpublished,
        includeQuestionScores: true,
        questionScoreSubjects: [],
        discoveredExamCount: 0,
      });
      return;
    }
    setSyncResult(null);
    setOperationLogDetail(null);
    try {
      await scoreSync.start(syncForm);
    } catch (error) {
      setSyncResult({
        configured: true,
        message: error instanceof Error ? error.message : "同步失败，请查看操作日志",
        classCode: syncForm.classCode,
        requestedExamCount: syncForm.recentExamCount,
        syncedExamCount: 0,
        upsertedScoreCount: 0,
        examNames: [],
        includeUnpublished: syncForm.includeUnpublished,
        discoveredExamCount: 0,
      });
    } finally {
      await loadOperationLogs();
    }
  }

  async function loadOperationLogs() {
    if (!token) {
      return;
    }
    try {
      const logs = await apiFetch<OperationLogItem[]>("/settings/operation-logs?limit=80", { token });
      setOperationLogs(logs);
    } catch {
      setOperationLogs([]);
    }
  }

  async function showOperationRawLog(logId: number) {
    if (!token) {
      return;
    }
    if (operationLogDetail?.id === logId) {
      setOperationLogDetail(null);
      return;
    }
    setLoadingOperationLogId(logId);
    try {
      const detail = await apiFetch<OperationLogDetail>(`/settings/operation-logs/${logId}`, { token });
      setOperationLogDetail(detail);
    } finally {
      setLoadingOperationLogId(null);
    }
  }

  async function saveSiteContent() {
    if (!token) {
      return;
    }
    const result = await apiPost<SiteContent>("/settings/site-content", siteCopy, token);
    setSiteCopy(result);
    onSiteContentChange?.(result);
  }

  async function saveReviewAccount() {
    if (!token) {
      return;
    }
    setReviewAccountMessage("");
    try {
      const result = await apiPost<ReviewAccountItem[]>("/settings/review-accounts", reviewAccountForm, token);
      setReviewAccounts(result);
      const saved = reviewAccountForm.id
        ? result.find((item) => item.id === reviewAccountForm.id)
        : result[0];
      setReviewAccountForm(saved ? reviewAccountToForm(saved) : DEFAULT_REVIEW_ACCOUNT_FORM);
      setReviewAccountMessage("七天阅卷账号已保存。");
    } catch (error) {
      setReviewAccountMessage(error instanceof Error ? error.message : "七天阅卷账号保存失败");
    }
  }

  async function discoverReviewAccount() {
    if (!token || !reviewAccountForm.id) {
      setReviewAccountMessage("请先保存七天阅卷账号，再读取学校和身份。");
      return;
    }
    setReviewAccountDiscovering(true);
    setReviewAccountMessage("");
    try {
      const result = await apiPost<ReviewDiscoveryResponse>("/settings/ai-review/discover", {
        reviewAccountId: reviewAccountForm.id,
        tenantCode: reviewAccountForm.tenantCode,
        tenantName: reviewAccountForm.tenantName,
      }, token);
      const identity = result.identities?.find((item) => item.code === reviewAccountForm.tenantCode)
        ?? result.identities?.[0];
      if (identity) {
        setReviewAccountForm((current) => ({
          ...current,
          tenantCode: identity.code || current.tenantCode,
          tenantName: identity.name || current.tenantName,
        }));
      }
      const accounts = await apiFetch<ReviewAccountItem[]>("/settings/review-accounts", { token });
      setReviewAccounts(accounts);
      setReviewAccountMessage(result.message);
    } catch (error) {
      setReviewAccountMessage(error instanceof Error ? error.message : "读取七天身份失败");
    } finally {
      setReviewAccountDiscovering(false);
    }
  }

  async function saveAiConfig(form: AiConfigForm, type: "text" | "vision") {
    if (!token) {
      return;
    }
    setAiConfigMessage("");
    try {
      const saved = await apiPost<AiReviewConfig>("/settings/ai-review-config", form, token);
      setAiConfigs((current) => ({
        text: type === "text" ? saved : current?.text ?? saved,
        vision: type === "vision" ? saved : current?.vision ?? saved,
      }));
      if (type === "text") {
        setAiTextForm(aiConfigToForm(saved, DEFAULT_AI_TEXT_FORM));
      } else {
        setAiVisionForm(aiConfigToForm(saved, DEFAULT_AI_VISION_FORM));
      }
      setAiConfigMessage(type === "text" ? "文字分析 AI 配置已保存。" : "图片识别 AI 配置已保存。");
    } catch (error) {
      setAiConfigMessage(error instanceof Error ? error.message : "AI 配置保存失败");
    }
  }

  function changeClassGrade(classRoomId: number, gradeCode: string) {
    const option = CLASS_GRADE_OPTIONS.find((item) => item.code === gradeCode);
    setClassGradeDrafts((current) => ({
      ...current,
      [classRoomId]: {
        gradeCode,
        gradeName: option?.name || current[classRoomId]?.gradeName || gradeCode,
      },
    }));
    setClassManagementMessage("");
  }

  async function saveClassGrade(classRoom: ClassOption) {
    if (!token) {
      return;
    }
    const draft = classGradeDrafts[classRoom.id] || {
      gradeCode: classRoom.gradeCode || "G2",
      gradeName: classRoom.gradeName || "高二",
    };
    setSavingClassId(classRoom.id);
    setClassManagementMessage("");
    try {
      const result = await apiPut<ClassOption[]>(`/users/classes/${classRoom.id}`, draft, token);
      setClassOptions(result);
      setClassGradeDrafts(result.reduce<Record<number, ClassGradeDraft>>((drafts, item) => {
        drafts[item.id] = {
          gradeCode: item.gradeCode || "G2",
          gradeName: item.gradeName || "高二",
        };
        return drafts;
      }, {}));
      setClassManagementMessage(`${classRoom.className} 已归入 ${draft.gradeCode} ${draft.gradeName}。`);
    } catch (error) {
      setClassManagementMessage(error instanceof Error ? error.message : "班级年级保存失败");
    } finally {
      setSavingClassId(null);
    }
  }

  function goToSection(section: string) {
    setActiveSection(section);
  }

  const settingsSections = [
    { key: "system", label: "系统设置", description: "界面与站点文案", icon: SlidersHorizontal },
    { key: "ai", label: "AI 与阅卷", description: "模型与阅卷账号", icon: BrainCircuit },
    ...(role === "ADMIN"
      ? [{ key: "classes", label: "班级管理", description: "设置班级所属年级", icon: School }]
      : []),
    { key: "sync", label: "七天同步", description: "成绩与小题分拉取", icon: RefreshCw },
    { key: "routes", label: "代理线路", description: "七天同步的连接方式", icon: Network },
    { key: "logs", label: "操作日志", description: "运行结果与原始日志", icon: ScrollText },
    { key: "notify", label: "通知通道", description: "SMTP 发送配置", icon: Mail },
  ].filter(section => ({ system: hasFeature(profile, "SETTINGS"), ai: hasFeature(profile, "AI_REVIEW"), classes: role === "ADMIN", routes: role === "ADMIN", sync: hasFeature(profile, "SCORE_SYNC"), logs: true, notify: hasFeature(profile, "SETTINGS") }[section.key]));

  useEffect(() => {
    if (!settingsSections.some(section => section.key === activeSection)) setActiveSection(settingsSections[0]?.key || "logs");
  }, [profile, activeSection]);

  return (
    <div className="page-stack">
      <section className="glass section">
        <SectionTitle
          eyebrow="Settings"
          title="通知与系统设置"
          description="集中管理站点、AI、班级年级、七天同步、运行日志与通知通道。"
        />
        <div className="settings-workspace">
          <nav className="settings-subnav" aria-label="设置子目录" role="tablist" aria-orientation="vertical">
            {settingsSections.map(({ key, label, description, icon: Icon }) => (
              <button
                type="button"
                id={`settings-tab-${key}`}
                role="tab"
                aria-selected={activeSection === key}
                aria-controls={`settings-${key}`}
                className={activeSection === key ? "active" : ""}
                key={key}
                onClick={() => goToSection(key)}
              >
                <Icon size={18} strokeWidth={1.9} aria-hidden="true" />
                <span><strong>{label}</strong><small>{description}</small></span>
              </button>
            ))}
          </nav>
          <div className="settings-panel-host">
        <div id="settings-system" className="smtp-editor glass-subtle settings-panel" role="tabpanel" hidden={activeSection !== "system"}>
          <div className="theme-picker" aria-labelledby="theme-picker-title">
            <div className="theme-picker-copy">
              <strong id="theme-picker-title">界面风格</strong>
              <small>仅应用于当前设备</small>
            </div>
            <div className="theme-options" aria-label="界面风格选择">
              {UI_THEMES.map((theme) => (
                <button
                  type="button"
                  className={`theme-option ${uiTheme === theme.id ? "active" : ""}`}
                  aria-pressed={uiTheme === theme.id}
                  key={theme.id}
                  onClick={() => onThemeChange(theme.id)}
                >
                  <span className={`theme-swatch theme-swatch-${theme.id}`} aria-hidden="true" />
                  <span><strong>{theme.name}</strong><small>{theme.description}</small></span>
                </button>
              ))}
            </div>
          </div>
          {role === "ADMIN" ? <SiteAssetSettings token={token} content={siteContent} onChange={content => onSiteContentChange?.(content)} /> : null}
          <label>
            中文品牌名
            <input value={siteCopy.brandNameZh} onChange={(event) => setSiteCopy({ ...siteCopy, brandNameZh: event.target.value })} />
          </label>
          <label>
            英文品牌名
            <input value={siteCopy.brandNameEn} onChange={(event) => setSiteCopy({ ...siteCopy, brandNameEn: event.target.value })} />
          </label>
          <label>
            侧边栏副标题
            <input value={siteCopy.sidebarSubtitle} onChange={(event) => setSiteCopy({ ...siteCopy, sidebarSubtitle: event.target.value })} />
          </label>
          <label>
            登录页标题
            <input value={siteCopy.loginTitle} onChange={(event) => setSiteCopy({ ...siteCopy, loginTitle: event.target.value })} />
          </label>
          <label>
            登录页说明
            <input value={siteCopy.loginDescription} onChange={(event) => setSiteCopy({ ...siteCopy, loginDescription: event.target.value })} />
          </label>
          <label>
            首页标题
            <input value={siteCopy.dashboardTitle} onChange={(event) => setSiteCopy({ ...siteCopy, dashboardTitle: event.target.value })} />
          </label>
          <label>
            首页说明
            <input value={siteCopy.dashboardDescription} onChange={(event) => setSiteCopy({ ...siteCopy, dashboardDescription: event.target.value })} />
          </label>
          <label>
            小程序标题
            <input value={siteCopy.miniappTitle} onChange={(event) => setSiteCopy({ ...siteCopy, miniappTitle: event.target.value })} />
          </label>
          <label>
            小程序说明
            <input value={siteCopy.miniappDescription} onChange={(event) => setSiteCopy({ ...siteCopy, miniappDescription: event.target.value })} />
          </label>
          <button type="button" onClick={saveSiteContent}>保存站点文案</button>
        </div>
        <div id="settings-ai" className="settings-panel-stack" role="tabpanel" hidden={activeSection !== "ai"}>
        <div className="smtp-editor glass-subtle">
          <div className="settings-subhead">
            <div>
              <strong>AI 模型与密钥</strong>
              <small>文字分析和图片识别独立配置；Key 留空表示保持原密钥。</small>
            </div>
          </div>
          <label>
            文字分析供应商
            <input value={aiTextForm.providerName} onChange={(event) => setAiTextForm({ ...aiTextForm, providerName: event.target.value })} />
          </label>
          <label>
            文字分析 API 地址
            <input value={aiTextForm.apiBaseUrl} onChange={(event) => setAiTextForm({ ...aiTextForm, apiBaseUrl: event.target.value })} />
          </label>
          <label>
            文字分析模型
            <input value={aiTextForm.modelName} onChange={(event) => setAiTextForm({ ...aiTextForm, modelName: event.target.value })} />
          </label>
          <label>
            文字分析 Key
            <input type="password" value={aiTextForm.apiKey} onChange={(event) => setAiTextForm({ ...aiTextForm, apiKey: event.target.value })} placeholder={aiConfigs?.text?.hasApiKey ? "留空则保持原 Key" : "请输入 API Key"} />
          </label>
          <label className="inline-check">
            <input type="checkbox" checked={aiTextForm.enabled} onChange={(event) => setAiTextForm({ ...aiTextForm, enabled: event.target.checked })} />
            启用文字分析
          </label>
          <button type="button" disabled={!hasFeature(profile, "SETTINGS")} onClick={() => saveAiConfig(aiTextForm, "text")}>保存文字分析配置</button>
          <label>
            图片识别供应商
            <input value={aiVisionForm.providerName} onChange={(event) => setAiVisionForm({ ...aiVisionForm, providerName: event.target.value })} />
          </label>
          <label>
            图片识别 API 地址
            <input value={aiVisionForm.apiBaseUrl} onChange={(event) => setAiVisionForm({ ...aiVisionForm, apiBaseUrl: event.target.value })} />
          </label>
          <label>
            图片识别模型
            <input value={aiVisionForm.modelName} onChange={(event) => setAiVisionForm({ ...aiVisionForm, modelName: event.target.value })} />
          </label>
          <label>
            图片识别 Key
            <input type="password" value={aiVisionForm.apiKey} onChange={(event) => setAiVisionForm({ ...aiVisionForm, apiKey: event.target.value })} placeholder={aiConfigs?.vision?.hasApiKey ? "留空则保持原 Key" : "请输入 API Key"} />
          </label>
          <label className="inline-check">
            <input type="checkbox" checked={aiVisionForm.enabled} onChange={(event) => setAiVisionForm({ ...aiVisionForm, enabled: event.target.checked })} />
            启用图片识别与 AI 阅卷给分
          </label>
          <button type="button" disabled={!hasFeature(profile, "SETTINGS")} onClick={() => saveAiConfig(aiVisionForm, "vision")}>保存图片识别配置</button>
          <div className="muted">
            文字：{aiConfigs?.text?.hasApiKey ? "已配置 Key" : "未配置 Key"}；图片：{aiConfigs?.vision?.hasApiKey ? "已配置 Key" : "未配置 Key"}。
          </div>
          {aiConfigMessage ? <div className="muted">{aiConfigMessage}</div> : null}
        </div>
        <div id="settings-review" className="smtp-editor glass-subtle">
          <div className="settings-subhead">
            <div>
              <strong>七天阅卷账号</strong>
              <small>保存评卷老师的七天网络账号密码；阅卷时系统会自动登录并维护登录态。</small>
            </div>
            <button type="button" className="ghost-action" onClick={() => setReviewAccountForm(DEFAULT_REVIEW_ACCOUNT_FORM)}>新增账号</button>
          </div>
          <label>
            已保存账号
            <select
              value={reviewAccountForm.id ?? ""}
              onChange={(event) => {
                const selected = reviewAccounts.find((account) => account.id === Number(event.target.value));
                setReviewAccountForm(selected ? reviewAccountToForm(selected) : DEFAULT_REVIEW_ACCOUNT_FORM);
                setReviewAccountMessage("");
              }}
            >
              <option value="">新增七天阅卷账号</option>
              {reviewAccounts.map((account) => (
                <option key={account.id} value={account.id}>
                  {account.accountName} / {account.loginName}
                </option>
              ))}
            </select>
          </label>
          <label>
            账号名称
            <input
              value={reviewAccountForm.accountName}
              onChange={(event) => setReviewAccountForm({ ...reviewAccountForm, accountName: event.target.value })}
              placeholder="例如：高一语文阅卷账号 / 王老师七天阅卷"
            />
          </label>
          <label>
            七天网络登录地址
            <input
              value={reviewAccountForm.baseUrl}
              onChange={(event) => setReviewAccountForm({ ...reviewAccountForm, baseUrl: event.target.value })}
              placeholder="https://yj.7net.cc"
            />
          </label>
          <label>
            登录账号
            <input
              value={reviewAccountForm.loginName}
              onChange={(event) => setReviewAccountForm({ ...reviewAccountForm, loginName: event.target.value })}
              placeholder="评卷老师七天账号 / 手机号"
            />
          </label>
          <label>
            登录密码
            <input
              type="password"
              value={reviewAccountForm.password}
              onChange={(event) => setReviewAccountForm({ ...reviewAccountForm, password: event.target.value })}
              placeholder={reviewAccountForm.id ? "留空则保持原密码" : "新增账号必须填写密码"}
            />
          </label>
          <details className="review-advanced">
            <summary>高级登录态兜底</summary>
            <label>
              阅卷 Cookie
              <textarea
                value={reviewAccountForm.cookieText}
                onChange={(event) => setReviewAccountForm({ ...reviewAccountForm, cookieText: event.target.value })}
                placeholder={reviewAccountForm.id ? "留空则保持系统自动维护的登录态" : "正常不用填写；自动登录失败时再粘贴 7netticket=..."}
              />
              <small className="muted">正常只填账号密码即可。这里仅用于七天登录接口临时异常时手动兜底。</small>
            </label>
          </details>
          <label>
            学校 / 租户代码
            <input
              value={reviewAccountForm.tenantCode}
              onChange={(event) => setReviewAccountForm({ ...reviewAccountForm, tenantCode: event.target.value })}
              placeholder="抓包里如果有 tenantCode / schoolCode 可填这里"
            />
          </label>
          <label>
            学校 / 租户名称
            <input
              value={reviewAccountForm.tenantName}
              onChange={(event) => setReviewAccountForm({ ...reviewAccountForm, tenantName: event.target.value })}
              placeholder="例如：某某中学"
            />
          </label>
          <label>
            备注
            <input
              value={reviewAccountForm.notes}
              onChange={(event) => setReviewAccountForm({ ...reviewAccountForm, notes: event.target.value })}
              placeholder="可记录负责科目、年级、评卷入口说明"
            />
          </label>
          <label className="inline-check">
            <input
              type="checkbox"
              checked={reviewAccountForm.enabled}
              onChange={(event) => setReviewAccountForm({ ...reviewAccountForm, enabled: event.target.checked })}
            />
            启用这个阅卷账号
          </label>
          <div className="review-actions">
            <button type="button" onClick={saveReviewAccount}>保存七天阅卷账号</button>
            <button type="button" className="ghost-action" onClick={discoverReviewAccount} disabled={reviewAccountDiscovering || !reviewAccountForm.id}>
              {reviewAccountDiscovering ? <InlineLoading label="读取中" /> : "读取学校 / 身份"}
            </button>
          </div>
          {reviewAccountMessage ? <div className="muted">{reviewAccountMessage}</div> : null}
          <div className="provider-list">
            {reviewAccounts.length ? reviewAccounts.map((account) => (
              <article className="provider-item glass-subtle" key={account.id}>
                <div>
                  <strong>{account.accountName}</strong>
                  <p>
                    {account.loginName} / {account.tenantName || account.tenantCode || "未绑定学校"} / {account.hasPassword ? "已保存密码" : "未保存密码"} / {account.hasCookie ? "登录态已缓存" : "可自动登录"}
                  </p>
                </div>
                <button type="button" onClick={() => setReviewAccountForm(reviewAccountToForm(account))}>
                  {account.enabled ? "编辑启用账号" : "编辑停用账号"}
                </button>
              </article>
            )) : (
              <div className="muted">还没有配置七天阅卷账号。先保存账号密码，阅卷页会自动读取身份、考试和题目参数。</div>
            )}
          </div>
        </div>
        </div>
        {role === "ADMIN" ? (
          <div id="settings-classes" className="smtp-editor glass-subtle class-management-panel settings-panel" role="tabpanel" hidden={activeSection !== "classes"}>
            <div className="settings-subhead">
              <div>
                <strong>班级管理</strong>
                <small>调整班级所属年级后，七天成绩同步会按该班级生成对应的 G1 / G2 / G3 / G4 远端班级编码。</small>
              </div>
              <span className="class-management-count">{classOptions.length} 个班级</span>
            </div>
            {classManagementMessage ? <div className="class-management-message">{classManagementMessage}</div> : null}
            <div className="class-management-list">
              {classOptions.length ? classOptions.map((classRoom) => {
                const draft = classGradeDrafts[classRoom.id] || {
                  gradeCode: classRoom.gradeCode || "G2",
                  gradeName: classRoom.gradeName || "高二",
                };
                const changed = draft.gradeCode !== classRoom.gradeCode || draft.gradeName !== classRoom.gradeName;
                return (
                  <article className={`class-management-row ${changed ? "is-dirty" : ""}`} key={classRoom.id}>
                    <div className="class-management-identity">
                      <strong>{classRoom.className}</strong>
                      <span>{classRoom.classCode}</span>
                    </div>
                    <div className="class-management-current">
                      <small>当前归属</small>
                      <span>{classRoom.gradeCode || "-"} / {classRoom.gradeName || "未设置"}</span>
                    </div>
                    <label className="class-management-select-label">
                      <span>调整为</span>
                      <select value={draft.gradeCode} onChange={(event) => changeClassGrade(classRoom.id, event.target.value)}>
                        {CLASS_GRADE_OPTIONS.map((option) => (
                          <option value={option.code} key={option.code}>{option.code} / {option.name}</option>
                        ))}
                        {!CLASS_GRADE_OPTIONS.some((option) => option.code === draft.gradeCode) ? (
                          <option value={draft.gradeCode}>{draft.gradeCode} / {draft.gradeName}</option>
                        ) : null}
                      </select>
                    </label>
                    <button
                      type="button"
                      className="class-management-save"
                      disabled={!changed || savingClassId === classRoom.id}
                      onClick={() => saveClassGrade(classRoom)}
                    >
                      {savingClassId === classRoom.id ? <InlineLoading label="保存中" /> : "保存"}
                    </button>
                  </article>
                );
              }) : (
                <div className="empty-state">暂无班级数据。先在用户管理中导入班级学生名单。</div>
              )}
            </div>
          </div>
        ) : null}
        {role === "ADMIN" && activeSection === "routes" && <SevenDayRoutes token={token} />}
        <div id="settings-sync" className="smtp-editor glass-subtle settings-panel" role="tabpanel" hidden={activeSection !== "sync"}>
          <dl className="sync-config">
            <div><dt>服务器默认地址</dt><dd>{syncStatus?.baseUrl || "未配置"}</dd></div>
            <div><dt>七天账号</dt><dd>{syncStatus?.userCodeMasked || "未配置"}</dd></div>
            <div><dt>学校代码</dt><dd>{syncStatus?.schoolCode || "未配置"}</dd></div>
          </dl>
          <label>
            拉取班级
            <input
              list="sync-class-options"
              value={syncForm.classCode}
              onChange={(event) => setSyncForm({ ...syncForm, classCode: event.target.value })}
              placeholder="全部班级"
            />
            <datalist id="sync-class-options">
              <option value="标准班组">2501-2517</option>
              <option value="扩展班组">MJ2501-MJ2505</option>
              {classOptions.map((item) => (
                <option key={item.id} value={item.classCode}>
                  {item.className} / {item.gradeName}
                </option>
              ))}
            </datalist>
            <small className="muted">标准班组：2501 至 2517　扩展班组：MJ2501 至 MJ2505</small>
          </label>
          <label>
            最近考试场次（1 至 20）
            <input
              type="number"
              min={1}
              max={20}
              value={syncForm.recentExamCount}
              onChange={(event) => setSyncForm({ ...syncForm, recentExamCount: Number(event.target.value) || 1 })}
            />
          </label>
          <label className="ai-checkbox">
            <input
              type="checkbox"
              checked={syncForm.includeUnpublished}
              onChange={(event) => setSyncForm({ ...syncForm, includeUnpublished: event.target.checked })}
            />
            包含未发布但已有成绩的考试
          </label>
          <label className="ai-checkbox">
            <input
              type="checkbox"
              checked={syncForm.includeQuestionScores}
              onChange={(event) => setSyncForm({ ...syncForm, includeQuestionScores: event.target.checked })}
            />
            同步小题分（关闭后只同步总分和排名）
          </label>
          {syncForm.includeQuestionScores ? (
            <fieldset className="sync-subject-picker">
              <legend>小题分科目</legend>
              {QUESTION_SCORE_SUBJECTS.map((subject) => (
                <label key={subject}>
                  <input
                    type="checkbox"
                    checked={syncForm.questionScoreSubjects.includes(subject)}
                    onChange={(event) => setSyncForm((current) => ({
                      ...current,
                      questionScoreSubjects: event.target.checked
                        ? Array.from(new Set([...current.questionScoreSubjects, subject]))
                        : current.questionScoreSubjects.filter((item) => item !== subject),
                    }))}
                  />
                  {subject}
                </label>
              ))}
            </fieldset>
          ) : null}
          <button
            type="button"
            className="primary-action"
            onClick={syncSevenDayScores}
            disabled={syncing || !syncStatus?.configured || (syncForm.includeQuestionScores && !syncForm.questionScoreSubjects.length)}
          >
            {syncing ? <InlineLoading label="同步中" /> : <><RefreshCw size={16} />一键同步七天成绩</>}
          </button>
          {syncing || scoreSync.task ? (
            <div className="muted sync-feedback" data-status={scoreSync.task?.status} role="status" aria-live="polite">
              {scoreSync.connectionError || scoreSync.task?.message || "正在创建同步任务..."}
              {scoreSync.task ? `（日志 #${scoreSync.task.id}）` : ""}
            </div>
          ) : null}
          {syncResult ? (
            <div className="muted">
              {!scoreSync.task && syncResult.message}
              {syncResult.includeUnpublished ? ` 已尝试包含未发布考试，发现 ${syncResult.discoveredExamCount ?? syncResult.syncedExamCount} 场候选考试。` : ""}
              {syncResult.includeQuestionScores === false ? " 未拉取小题分。" : ""}
              {syncResult.includeQuestionScores !== false && syncResult.questionScoreSubjects?.length ? ` 小题分科目：${syncResult.questionScoreSubjects.join("、")}。` : ""}
              {syncResult.examNames.length ? ` 考试：${syncResult.examNames.join("、")}` : ""}
            </div>
          ) : null}
          {!syncStatus?.configured ? (
            <div className="muted">后端尚未配置七天账号，请先在服务器 `.env` 中配置 `SEVEN_DAY_USER_CODE`、`SEVEN_DAY_PASSWORD`、`SEVEN_DAY_SCHOOL_CODE`。</div>
          ) : null}
        </div>
        <div id="settings-logs" className="smtp-editor glass-subtle operation-log-panel settings-panel" role="tabpanel" hidden={activeSection !== "logs"}>
          <div className="settings-subhead">
            <div>
              <strong>操作日志</strong>
              <small>记录成绩同步、成绩通知等操作的操作者、时间、结果、耗时和原始日志。</small>
            </div>
            <button type="button" className="ghost-action" onClick={loadOperationLogs}>刷新日志</button>
          </div>
          <div className="operation-log-list">
            {operationLogs.length ? operationLogs.map((log) => (
              <article className="operation-log-item" key={log.id}>
                <div className="operation-log-main">
                  <span className={operationStatusClass(log.status)}>{operationStatusLabel(log.status)}</span>
                  <div>
                    <strong>{operationFeatureLabel(log.feature)} / {log.action}</strong>
                    <small>{formatDateTime(log.createdAt)} / {log.operatorDisplayName || log.operatorUsername || "未知用户"} / {log.durationMs ?? 0}ms</small>
                  </div>
                </div>
                <p>{log.resultSummary || log.requestSummary || log.errorMessage || "暂无摘要"}</p>
                <div className="operation-log-actions">
                  <span>{log.requestSummary}</span>
                  <button type="button" className="ghost-action" onClick={() => showOperationRawLog(log.id)}>
                    {loadingOperationLogId === log.id ? "读取中" : operationLogDetail?.id === log.id ? "收起原始日志" : "查看原始日志"}
                  </button>
                </div>
                {operationLogDetail?.id === log.id ? (
                  <pre className="operation-raw-log">{operationLogDetail.rawLog || operationLogDetail.errorMessage || "暂无原始日志"}</pre>
                ) : null}
              </article>
            )) : (
              <div className="muted">还没有操作日志。运行一次“一键同步七天成绩”或发布成绩通知后这里会记录详细过程。</div>
            )}
          </div>
        </div>
        <div id="settings-notify" className="settings-panel-stack" role="tabpanel" hidden={activeSection !== "notify"}>
        {editing ? (
          <div className="smtp-editor glass-subtle">
            <label>
              服务名称
              <select
                value={editing.id}
                onChange={(event) => {
                  const next = items.find((item) => item.id === Number(event.target.value));
                  if (next) {
                    setEditing(next);
                  }
                }}
              >
                {items.map((item) => (
                  <option key={item.id} value={item.id}>{item.providerName}</option>
                ))}
              </select>
            </label>
            <label>
              SMTP Host
              <input value={editing.host} onChange={(event) => setEditing({ ...editing, host: event.target.value })} />
            </label>
            <label>
              Port
              <input value={editing.port} onChange={(event) => setEditing({ ...editing, port: Number(event.target.value) })} />
            </label>
            <label>
              用户名
              <input value={editing.username ?? ""} onChange={(event) => setEditing({ ...editing, username: event.target.value })} />
            </label>
            <label>
              密码
              <input type="password" value={editing.password ?? ""} onChange={(event) => setEditing({ ...editing, password: event.target.value })} />
            </label>
            <label>
              发件人名称
              <input value={editing.senderName ?? ""} onChange={(event) => setEditing({ ...editing, senderName: event.target.value })} />
            </label>
            <label>
              发件人邮箱
              <input value={editing.senderEmail ?? ""} onChange={(event) => setEditing({ ...editing, senderEmail: event.target.value })} />
            </label>
            <label className="inline-check">
              <input type="checkbox" checked={editing.enabled} onChange={(event) => setEditing({ ...editing, enabled: event.target.checked })} />
              设为当前启用通道
            </label>
            <button type="button" onClick={saveProvider}>保存 SMTP 配置</button>
          </div>
        ) : null}
        <div className="provider-list">
          {data.map((provider) => (
            <article className="provider-item glass-subtle" key={provider.name}>
              <div>
                <strong>{provider.name}</strong>
                <p>{provider.host}</p>
              </div>
              <button type="button">{provider.status}</button>
            </article>
          ))}
        </div>
        </div>
          </div>
        </div>
      </section>
    </div>
  );
}
