import { motion, useReducedMotion } from "framer-motion";
import { useEffect, useMemo, useState } from "react";
import { hasFeature } from "../lib/permissions";
import { Activity, BellRing, Database, RefreshCw, Trophy } from "lucide-react";
import { SectionTitle } from "../components/SectionTitle";
import { providers } from "../lib/mock";
import { apiFetch } from "../lib/api";
import { DEFAULT_SITE_CONTENT, type SiteContent } from "../lib/siteContent";
import type { StoredProfile } from "../lib/storage";

type Props = {
  token: string | null;
  profile: StoredProfile | null;
  siteContent?: SiteContent;
};

type Provider = {
  providerName: string;
  host: string;
  enabled: boolean;
};

type ScoreItem = {
  examName: string;
  classCode?: string;
  className: string;
  studentCode: string;
  studentName: string;
  total?: number | null;
  classRank?: number | null;
  gradeRank?: number | null;
};

type OperationLogItem = {
  id: number;
  operatorDisplayName?: string | null;
  operatorUsername?: string | null;
  feature: string;
  action: string;
  status: string;
  resultSummary?: string | null;
  durationMs?: number | null;
  createdAt?: string | null;
};

const ROLE_LABELS: Record<string, string> = {
  ADMIN: "管理员",
  DIRECTOR: "主任",
  TEACHER: "教师",
  STUDENT: "学生",
  PARENT: "家长",
};

const FEATURE_LABELS: Record<string, string> = {
  USER_MANAGE: "用户管理",
  SETTINGS: "系统设置",
  SCORE_SYNC: "成绩同步",
  QUESTION_SCORES: "小题分",
  GROUP_ANALYSIS: "小组分析",
  AI_ANALYSIS: "AI 分析",
  AI_REVIEW: "AI 阅卷",
  DISCIPLINE_MANAGE: "违纪管理",
  GRADE_NOTIFY: "成绩通知",
  GRADE_PUBLISH: "发布成绩",
  GRADE_VIEW: "查看成绩",
  DISCIPLINE_VIEW: "查看违纪",
};

const STATUS_CODE_LABELS: Record<string, string> = {
  ROLE: "身份",
  PERM: "权限",
  SCOPE: "范围",
  LAST: "最近",
  MAIL: "通知",
  SYNC: "同步",
  DATA: "考试",
  COVER: "覆盖",
};

function roleLabel(role?: string | null) {
  return role ? ROLE_LABELS[role] ?? role : "未登录";
}

function featureSummary(profile: StoredProfile | null) {
  const permissions = profile?.featurePermissions ?? [];
  if (!permissions.length) {
    return profile?.featurePermissions ? "暂无功能授权" : profile ? `${roleLabel(profile.role)}默认权限` : "等待登录";
  }
  const labels = permissions.map((permission) => FEATURE_LABELS[permission] ?? permission);
  return labels.length > 4 ? `${labels.slice(0, 4).join(" / ")} +${labels.length - 4}` : labels.join(" / ");
}

function formatClock(value?: string | null) {
  const source = value ? new Date(value.includes("T") ? value : value.replace(" ", "T")) : new Date();
  if (Number.isNaN(source.getTime())) {
    return "--:--";
  }
  return source.toLocaleTimeString("zh-CN", { hour: "2-digit", minute: "2-digit", hour12: false });
}

function statusLabel(status?: string) {
  const labels: Record<string, string> = {
    SUCCESS: "已完成",
    FAILED: "需处理",
    RUNNING: "运行中",
    SKIPPED: "已跳过",
  };
  return labels[status ?? ""] ?? "待命";
}

export function DashboardPage({ token, profile, siteContent = DEFAULT_SITE_CONTENT }: Props) {
  const [smtpProviders, setSmtpProviders] = useState<Provider[]>([]);
  const [scoreRows, setScoreRows] = useState<ScoreItem[]>([]);
  const [operationLogs, setOperationLogs] = useState<OperationLogItem[]>([]);
  const [tickerIndex, setTickerIndex] = useState(0);
  const canViewGrades = hasFeature(profile, "GRADE_VIEW");
  const canConfigure = hasFeature(profile, "SETTINGS");
  const canReadLogs = ["SETTINGS", "SCORE_SYNC", "GRADE_NOTIFY", "GRADE_PUBLISH"].some(code => hasFeature(profile, code));

  useEffect(() => {
    let active = true;
    setSmtpProviders([]);
    setScoreRows([]);
    setOperationLogs([]);
    if (token && canConfigure) apiFetch<Provider[]>("/settings/smtp-providers", { token })
      .then(rows => { if (active) setSmtpProviders(Array.isArray(rows) ? rows : []); }).catch(() => {});
    if (token && canViewGrades) apiFetch<ScoreItem[]>("/grades/scores", { token })
      .then(rows => { if (active) setScoreRows(Array.isArray(rows) ? rows : []); }).catch(() => {});
    if (token && canReadLogs) apiFetch<OperationLogItem[]>("/settings/operation-logs?limit=8", { token })
      .then(rows => { if (active) setOperationLogs(Array.isArray(rows) ? rows : []); }).catch(() => {});
    return () => { active = false; };
  }, [token, canConfigure, canViewGrades, canReadLogs]);

  useEffect(() => {
    const timer = window.setInterval(() => {
      setTickerIndex((current) => current + 1);
    }, 2600);
    return () => window.clearInterval(timer);
  }, []);

  const liveProviders = smtpProviders.length
    ? smtpProviders.map((provider) => ({
        name: provider.providerName,
        status: provider.enabled ? "启用中" : "备用",
        host: provider.host,
        tag: provider.enabled ? "当前" : "待启用",
      }))
    : providers;

  const latestLog = operationLogs[0];
  const examNames = useMemo(() => Array.from(new Set(scoreRows.map((row) => row.examName))).filter(Boolean), [scoreRows]);
  const classNames = useMemo(() => Array.from(new Set(scoreRows.map((row) => row.className || row.classCode))).filter(Boolean), [scoreRows]);
  const topScore = useMemo(() => (
    scoreRows
      .filter((row) => row.total !== null && row.total !== undefined)
      .sort((left, right) => Number(right.total ?? 0) - Number(left.total ?? 0))[0]
  ), [scoreRows]);
  const activeProvider = liveProviders.find((provider) => provider.status === "启用中" || provider.tag === "当前") ?? liveProviders[0];
  const enabledProviderCount = liveProviders.filter((provider) => provider.status === "启用中" || provider.tag === "当前").length;
  const latestOperator = latestLog?.operatorDisplayName || latestLog?.operatorUsername || "SYSTEM";
  const latestOperationText = latestLog
    ? `${latestOperator} ${latestLog.action} ${statusLabel(latestLog.status)}`
    : "等待第一条操作日志";
  const scoreCoverageText = `${examNames.length || 0} 场考试 / ${classNames.length || 0} 个班级 / ${scoreRows.length || 0} 条成绩`;
  const userScopeText = profile?.className
    ? `${profile.className}${profile.classCode ? ` / ${profile.classCode}` : ""}`
    : profile?.role === "STUDENT" || profile?.role === "PARENT"
      ? profile.studentCode || "个人成绩视图"
      : "全年级数据视图";
  const overviewDescription = latestLog
    ? `最近 ${formatClock(latestLog.createdAt)} ${latestOperationText}，当前覆盖 ${scoreCoverageText}。`
    : `当前覆盖 ${scoreCoverageText}，操作日志会在这里实时滚动。`;
  const authDescription = profile
    ? `${profile.displayName} / ${roleLabel(profile.role)}，当前可用：${featureSummary(profile)}。`
    : "登录后显示当前席位、功能权限和数据范围。";
  const notifyDescription = `${enabledProviderCount}/${liveProviders.length} 个通知通道启用，最近状态：${statusLabel(latestLog?.status)}。`;
  const flipMetrics = [
    { label: "最近考试", value: examNames[0] ?? "暂无考试", hint: `${examNames.length || 0} 场考试在库` },
    { label: "成绩行", value: String(scoreRows.length), hint: `${classNames.length || 0} 个班级有数据` },
    { label: "最高分", value: topScore?.total == null ? "--" : String(topScore.total), hint: topScore ? `${topScore.studentName} / ${topScore.className}` : "等待成绩数据" },
    { label: "同步状态", value: statusLabel(latestLog?.status), hint: latestLog ? `${latestLog.action} / ${formatClock(latestLog.createdAt)}` : "暂无操作日志" },
  ];
  const tickerItems = [
    `成绩同步 ${statusLabel(latestLog?.status)} ${latestLog ? formatClock(latestLog.createdAt) : formatClock()}`,
    `当前通道 ${activeProvider?.name ?? "未配置"} ${activeProvider?.host ?? ""}`,
    `最近考试 ${examNames[0] ?? "等待同步"} 共 ${scoreRows.length} 条成绩`,
    profile ? `登录席位 ${profile.displayName} / ${profile.role}` : "等待登录信息",
  ];
  const activeTicker = tickerItems[tickerIndex % tickerItems.length];
  const authStatusRows = [
    { code: "ROLE", value: roleLabel(profile?.role), detail: profile?.displayName ?? "等待登录" },
    { code: "PERM", value: `${profile?.featurePermissions?.length ?? 0} 项`, detail: featureSummary(profile) },
    { code: "SCOPE", value: profile?.className ? "本班" : profile ? "全局" : "待命", detail: userScopeText },
    { code: "LAST", value: statusLabel(latestLog?.status), detail: latestOperationText },
  ];
  const notifyStatusRows = [
    { code: "MAIL", value: activeProvider?.tag ?? "待配置", detail: `${activeProvider?.name ?? "未配置"} / ${activeProvider?.host ?? "无主机"}` },
    { code: "SYNC", value: statusLabel(latestLog?.status), detail: latestLog ? `${latestLog.action} / ${formatClock(latestLog.createdAt)}` : "暂无操作记录" },
    { code: "DATA", value: `${examNames.length || 0} 场`, detail: examNames[0] ?? "等待成绩同步" },
    { code: "COVER", value: `${classNames.length || 0} 班`, detail: `${scoreRows.length || 0} 条成绩可用于通知` },
  ];
  const metricIcons = [Database, Activity, Trophy, RefreshCw];
  const dashboardBoardRows = [
    {
      code: "SYNC",
      humanCode: "同步",
      status: statusLabel(latestLog?.status),
      humanStatus: latestLog ? statusLabel(latestLog.status) : "静候更新",
      detail: latestLog?.operatorDisplayName || latestLog?.operatorUsername || "SYSTEM",
      humanDetail: latestLog ? `${latestOperator} 于 ${formatClock(latestLog.createdAt)} 更新` : "有新成绩时会出现在这里",
    },
    {
      code: "SCORE",
      humanCode: "成绩",
      status: String(scoreRows.length || 0),
      humanStatus: scoreRows.length ? `${scoreRows.length} 条` : "尚无记录",
      detail: examNames[0] ?? "NO DATA",
      humanDetail: examNames[0] ?? "同步后即可查看",
    },
    {
      code: "MAIL",
      humanCode: "通知",
      status: activeProvider?.tag ?? "待启用",
      humanStatus: activeProvider?.tag ?? "待配置",
      detail: activeProvider?.name ?? "未配置",
      humanDetail: activeProvider?.name ? `${activeProvider.name} 通道` : "还没有设置通知通道",
    },
    {
      code: "AI",
      humanCode: "分析",
      status: "READY",
      humanStatus: "可以开始",
      detail: "答题卡分析",
      humanDetail: "从每一次作答中找到下一步",
    },
  ];

  return (
    <div className="page-stack dashboard-page">
      <section className="dashboard-hero">
        <motion.div
          className="dashboard-welcome"
          initial={{ opacity: 0, y: 20 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.45 }}
        >
          <span className="dashboard-context">{siteContent.dashboardTitle}</span>
          <h2>你好，{profile?.displayName || "欢迎回来"}</h2>
          <p>{overviewDescription}</p>
          <div className="departure-ticker" aria-live="polite">
            <span className="ticker-label"><Activity size={14} /><span className="theme-copy-classic">实时</span><span className="theme-copy-human">此刻</span></span>
            <FlipText key={activeTicker} value={activeTicker} />
          </div>
        </motion.div>
        <div className="departure-board" aria-label="实时信息板">
          <div className="board-header">
            <span><span className="theme-copy-classic">7DG LIVE BOARD</span><span className="theme-copy-human">今天的学习数据</span></span>
            <strong>{formatClock()}</strong>
          </div>
          <div className="board-rows">
            {dashboardBoardRows.map((row) => (
              <div className="board-row" key={row.code}>
                <span className="board-code"><span className="theme-copy-classic">{row.code}</span><span className="theme-copy-human">{row.humanCode}</span></span>
                <span className="theme-copy-classic"><FlipText key={`${row.code}-${row.status}`} value={row.status} /></span>
                <span className="theme-copy-human board-human-status">{row.humanStatus}</span>
                <small><span className="theme-copy-classic">{row.detail}</span><span className="theme-copy-human">{row.humanDetail}</span></small>
              </div>
            ))}
          </div>
        </div>
      </section>

      <section className="metric-strip" aria-label="平台数据摘要">
        {flipMetrics.map((metric, index) => {
          const MetricIcon = metricIcons[index];
          return <article className="metric-item" key={metric.label}>
            <span className="metric-icon"><MetricIcon size={18} aria-hidden="true" /></span>
            <div>
              <span>{metric.label}</span>
              <strong><FlipText key={`${metric.label}-${metric.value}`} value={metric.value} /></strong>
              <small><FlipText key={`${metric.label}-${metric.hint}`} value={metric.hint} /></small>
            </div>
          </article>;
        })}
      </section>

      <section className="dashboard-grid">
        <div className="section dashboard-activity">
          <SectionTitle
            eyebrow="最近动态"
            title="操作与同步记录"
            description={latestLog ? `最近一次由 ${latestOperator} 执行，状态为${statusLabel(latestLog.status)}。` : "成绩同步和通知发布后会在这里留下可追溯记录。"}
          />
          <div className="dashboard-log-list">
            {operationLogs.length ? operationLogs.slice(0, 6).map((log) => (
              <article className="dashboard-log-row" key={log.id}>
                <span className={`dashboard-log-dot status-${(log.status || "skipped").toLowerCase()}`} aria-hidden="true" />
                <div>
                  <strong>{log.action}</strong>
                  <p>{log.resultSummary || FEATURE_LABELS[log.feature] || log.feature}</p>
                </div>
                <div className="dashboard-log-meta">
                  <span>{statusLabel(log.status)}</span>
                  <small><span className="theme-copy-classic">{formatClock(log.createdAt)} · {log.durationMs ?? 0}ms</span><span className="theme-copy-human">{formatClock(log.createdAt)} 更新</span></small>
                </div>
              </article>
            )) : <div className="dashboard-empty">
              <Activity size={22} />
              <span>暂无操作记录</span>
            </div>}
          </div>
        </div>
        <div className="section dashboard-system">
          <SectionTitle
            eyebrow="运行状态"
            title="权限与通知通道"
            description={authDescription}
          />
          <DynamicStatusBoard rows={[authStatusRows[0], authStatusRows[2], notifyStatusRows[0], notifyStatusRows[1]]} />
          <div className="provider-heading">
            <BellRing size={17} aria-hidden="true" />
            <strong>通知服务</strong>
            <span>{notifyDescription}</span>
          </div>
          <div className="provider-list">
            {liveProviders.map((provider) => (
              <article className="provider-item" key={provider.name}>
                <div>
                  <strong>{provider.name}</strong>
                  <p><FlipText key={`${provider.name}-${provider.host}`} value={provider.host} /></p>
                </div>
                <span className={`status-tag ${provider.tag === "当前" ? "active" : ""}`}>{provider.tag}</span>
              </article>
            ))}
          </div>
        </div>
      </section>
    </div>
  );
}

function DynamicStatusBoard({ rows }: { rows: Array<{ code: string; value: string; detail: string }> }) {
  return (
    <div className="signal-board" aria-live="polite">
      {rows.map((row) => (
        <div className="signal-row" key={`${row.code}-${row.value}-${row.detail}`}>
          <span className="signal-code"><span className="theme-copy-classic">{row.code}</span><span className="theme-copy-human">{STATUS_CODE_LABELS[row.code] ?? row.code}</span></span>
          <strong><FlipText key={`${row.code}-${row.value}`} value={row.value} /></strong>
          <small><FlipText key={`${row.code}-${row.detail}`} value={row.detail} /></small>
        </div>
      ))}
    </div>
  );
}

function FlipText({ value }: { value: string }) {
  const reduced = useReducedMotion();
  if (reduced) return <span className="flip-text">{value}</span>;
  const characters = Array.from(value || "-");
  return (
    <span className="flip-text" aria-label={value} key={value}>
      {characters.map((character, index) => (
        <motion.span
          aria-hidden="true"
          className="flip-char"
          key={`${character}-${index}`}
          initial={{ opacity: 0, rotateX: -92, y: -5 }}
          animate={{ opacity: 1, rotateX: 0, y: 0 }}
          transition={{
            delay: Math.min(index * 0.026, 0.56),
            duration: 0.42,
            ease: [0.2, 0.72, 0.24, 1],
          }}
        >
          {character === " " ? "\u00a0" : character}
        </motion.span>
      ))}
    </span>
  );
}
