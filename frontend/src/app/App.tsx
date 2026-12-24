import { SourceLinks } from "../components/SourceLinks";
import { Routes, Route, NavLink, Navigate, useNavigate, useLocation } from "react-router-dom";
import { motion } from "framer-motion";
import { BrandMark } from "../components/BrandMark";
import { lazy, Suspense, useCallback, useEffect, useRef, useState } from "react";
import {
  BarChart3,
  ChartNoAxesCombined,
  TrendingUp,
  BookOpenCheck,
  BrainCircuit,
  ClipboardCheck,
  Gauge,
  LogOut,
  LayoutGrid,
  X,
  Settings,
  ShieldAlert,
  Sparkles,
  UserRoundCog,
  UsersRound,
} from "lucide-react";
import { LoginPage } from "../pages/LoginPage";
import { LakeMark } from "../components/LakeMark";
import { LoadingState } from "../components/LoadingState";
import { clearProfile, clearToken, getProfile, getToken, setProfile, setToken, type StoredProfile } from "../lib/storage";
import { apiGet, fetchPublicSiteContent, login } from "../lib/api";
import { DEFAULT_SITE_CONTENT, type SiteContent } from "../lib/siteContent";
import { getSavedUiTheme, saveUiTheme, UI_THEME_STORAGE_KEY, type UiTheme } from "../lib/uiTheme";

import { hasFeature } from "../lib/permissions";

const DashboardPage = lazy(() => import("../pages/DashboardPage").then((module) => ({ default: module.DashboardPage })));
const GradesPage = lazy(() => import("../pages/GradesPage").then((module) => ({ default: module.GradesPage })));
const ClassComparisonPage = lazy(() => import("../pages/ClassComparisonPage").then((module) => ({ default: module.ClassComparisonPage })));
const StudentProgressPage = lazy(() => import("../pages/StudentProgressPage").then((module) => ({ default: module.StudentProgressPage })));
const GroupsPage = lazy(() => import("../pages/GroupsPage").then((module) => ({ default: module.GroupsPage })));
const QuestionScoresPage = lazy(() => import("../pages/QuestionScoresPage").then((module) => ({ default: module.QuestionScoresPage })));
const AiAnalysisPage = lazy(() => import("../pages/AiAnalysisPage").then((module) => ({ default: module.AiAnalysisPage })));
const AiReviewPage = lazy(() => import("../pages/AiReviewPage").then((module) => ({ default: module.AiReviewPage })));
const DisciplinePage = lazy(() => import("../pages/DisciplinePage").then((module) => ({ default: module.DisciplinePage })));
const SettingsPage = lazy(() => import("../pages/SettingsPage").then((module) => ({ default: module.SettingsPage })));
const UsersPage = lazy(() => import("../pages/UsersPage").then((module) => ({ default: module.UsersPage })));

export default function App() {
  const [token, setTokenState] = useState<string | null>(() => getToken());
  const [profile, setProfileState] = useState<StoredProfile | null>(() => getProfile());
  const [siteContent, setSiteContent] = useState<SiteContent>(DEFAULT_SITE_CONTENT);
  const [loginNotice, setLoginNotice] = useState("");
  const [uiTheme, setUiTheme] = useState<UiTheme>(getSavedUiTheme);
  const navigate = useNavigate();
  const location = useLocation();
  const menu = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    menu.current?.close();
    window.scrollTo(0, 0);
  }, [location.pathname]);

  useEffect(() => {
    if (!token) return;
    let cancelled = false;
    const refresh = () => apiGet<Pick<StoredProfile, "role" | "featurePermissions">>("/auth/permissions", token).then(update => {
      if (cancelled) return;
      setProfileState(current => {
        if (!current || JSON.stringify([current.role, current.featurePermissions]) === JSON.stringify([update.role, update.featurePermissions])) return current;
        const next = { ...current, ...update };
        setProfile(next);
        return next;
      });
    }).catch(() => {});
    void refresh();
    window.addEventListener("focus", refresh);
    return () => { cancelled = true; window.removeEventListener("focus", refresh); };
  }, [token, location.pathname]);

  useEffect(() => {
    fetchPublicSiteContent()
      .then(setSiteContent)
      .catch(() => setSiteContent(DEFAULT_SITE_CONTENT));
  }, []);

  useEffect(() => {
    const handleThemeStorage = (event: StorageEvent) => {
      if (event.key === UI_THEME_STORAGE_KEY) {
        setUiTheme(getSavedUiTheme());
      }
    };
    window.addEventListener("storage", handleThemeStorage);
    return () => window.removeEventListener("storage", handleThemeStorage);
  }, []);

  const clearSession = useCallback((notice = "") => {
    clearToken();
    clearProfile();
    setTokenState(null);
    setProfileState(null);
    setLoginNotice(notice);
    navigate("/login", { replace: true });
  }, [navigate]);

  useEffect(() => {
    const handleUnauthorized = () => {
      clearSession("登录已过期，请重新登录。");
    };
    window.addEventListener("seven-dg:unauthorized", handleUnauthorized);
    return () => window.removeEventListener("seven-dg:unauthorized", handleUnauthorized);
  }, [clearSession]);

  async function handleLogin(username: string, password: string) {
    const result = await login({ username, password });
    const nextProfile = {
      username: result.username,
      displayName: result.displayName,
      role: result.role,
      studentId: result.studentId,
      studentCode: result.studentCode,
      classCode: result.classCode,
      className: result.className,
      featurePermissions: result.featurePermissions,
    };
    setToken(result.accessToken);
    setProfile(nextProfile);
    setTokenState(result.accessToken);
    setProfileState(nextProfile);
    setLoginNotice("");
    navigate("/");
  }

  function handleLogout() {
    clearSession();
  }

  function handleThemeChange(theme: UiTheme) {
    setUiTheme(theme);
    saveUiTheme(theme);
  }

  const authed = Boolean(token);
  const onLoginPage = location.pathname === "/login";
  const staff = ["ADMIN", "DIRECTOR", "TEACHER"].includes(profile?.role || "");
  const canSettings = staff && (hasFeature(profile, "SETTINGS") || hasFeature(profile, "SCORE_SYNC") || hasFeature(profile, "AI_REVIEW"));
  const canDiscipline = hasFeature(profile, "DISCIPLINE_VIEW");
  const navItems = [
    { to: "/", label: "总览", icon: Gauge, visible: true },
    { to: "/grades", label: "成绩", icon: BarChart3, visible: hasFeature(profile, "GRADE_VIEW") },
    { to: "/class-comparison", label: "班级对比", icon: ChartNoAxesCombined, visible: staff && hasFeature(profile, "GROUP_ANALYSIS") },
    { to: "/student-progress", label: "进退步分析", icon: TrendingUp, visible: hasFeature(profile, "GRADE_VIEW") },
    { to: "/groups", label: "小组分析", icon: UsersRound, visible: staff && hasFeature(profile, "GROUP_ANALYSIS") },
    { to: "/question-scores", label: "小题分", icon: BookOpenCheck, visible: staff && hasFeature(profile, "QUESTION_SCORES") },
    { to: "/ai-analysis", label: "AI 分析", icon: BrainCircuit, visible: staff && hasFeature(profile, "AI_ANALYSIS") },
    { to: "/ai-review", label: "AI 阅卷", icon: ClipboardCheck, visible: staff && hasFeature(profile, "AI_REVIEW") },
    { to: "/discipline", label: "违纪", icon: ShieldAlert, visible: canDiscipline },
    { to: "/users", label: "用户管理", icon: UserRoundCog, visible: profile?.role === "ADMIN" },
    { to: "/settings", label: "设置", icon: Settings, visible: canSettings },
  ].filter((item) => item.visible);
  const activePage = navItems.find((item) => item.to === location.pathname) ?? navItems[0];
  const today = new Intl.DateTimeFormat("zh-CN", {
    month: "long",
    day: "numeric",
    weekday: "short",
  }).format(new Date());

  if (!authed && !onLoginPage) {
    return <Navigate to="/login" replace />;
  }

  return (
    <div className={`shell ${authed ? "app-shell" : "auth-shell"} theme-${uiTheme}`}>
      {authed && uiTheme === "lake" && <dialog className="lake-menu" ref={menu} aria-label="全部功能"
        onClick={event => { if (event.target === event.currentTarget) menu.current?.close(); }}>
        <div>
          <header><strong>全部功能</strong>
            <button type="button" aria-label="关闭菜单" className="icon-button" onClick={() => menu.current?.close()}><X size={20} /></button>
          </header>
          <nav aria-label="全部功能">
            {navItems.map(({ to, icon: Icon, label }) => <NavLink key={to} to={to} onClick={() => menu.current?.close()}>
              <Icon size={19} aria-hidden="true" />{label}
            </NavLink>)}
          </nav>
          <footer><span>{profile?.displayName}</span><button type="button" className="ghost-action" onClick={handleLogout}><LogOut size={16} />退出登录</button></footer>
        </div>
      </dialog>}
      {authed ? <motion.aside
        className="sidebar"
        initial={{ opacity: 0, x: -16 }}
        animate={{ opacity: 1, x: 0 }}
        transition={{ duration: 0.38 }}
      >
        <div className="sidebar-brand">
          {uiTheme === "lake" ? <LakeMark url={siteContent.logoUrl} /> : <BrandMark url={siteContent.logoUrl} />}
          <div>
            <div className="brand">{siteContent.brandNameEn}</div>
            <p>{siteContent.brandNameZh}成绩中心</p>
          </div>
        </div>
        <nav className="nav" aria-label="主要导航">
          {navItems.map((item) => {
            const Icon = item.icon;
            return <NavLink
              key={item.to}
              to={item.to}
              title={item.label}
              aria-label={item.label}
              className={({ isActive }) => `nav-link ${isActive ? "active" : ""}`}
            >
              {uiTheme === "lake" && item.to === activePage.to &&
                <motion.i aria-hidden="true" className="nav-highlight" layoutId="nav-highlight"
                  transition={{ type: "spring", stiffness: 470, damping: 43 }} />}
              <Icon size={18} strokeWidth={1.9} aria-hidden="true" />
              <span>{item.label}</span>
            </NavLink>;
          })}
          {uiTheme === "lake" && <button type="button" className={`more-nav${navItems.indexOf(activePage) >= 3 ? " selected" : ""}`}
            aria-haspopup="dialog" onClick={() => menu.current?.showModal()}>
            <LayoutGrid size={18} aria-hidden="true" />更多
          </button>}
        </nav>
        <div className="sidebar-account">
          <div className="account-avatar" aria-hidden="true">{profile?.displayName?.slice(0, 1) || "U"}</div>
          <div className="account-copy">
            <strong>{profile?.displayName}</strong>
            <span>{({ ADMIN: "系统管理员", DIRECTOR: "主任", TEACHER: "老师", STUDENT: "学生", PARENT: "家长" } as Record<string, string>)[profile?.role || ""] || profile?.role}</span>
          </div>
          <button type="button" className="icon-button inverse" onClick={handleLogout} title="退出登录" aria-label="退出登录">
            <LogOut size={17} />
          </button>
        </div>
      </motion.aside> : null}
      <main className="content">
        {authed ? <header className="app-topbar">
          <div>
            <span className="topbar-date">{today}</span>
            <h1>{activePage?.label ?? "工作台"}</h1>
          </div>
          <div className="topbar-context">
            <Sparkles size={16} aria-hidden="true" />
            <span>{profile?.className || "全年级数据视图"}</span>
          </div>
        </header> : null}
          <motion.div
            className="route-stage"
            key={location.pathname}
            initial={authed ? { opacity: 0, y: 5 } : false}
            animate={{ opacity: 1, y: 0 }}
            transition={{ type: "spring", stiffness: 420, damping: 41, opacity: { duration: 0.16 } }}
          >
          <Suspense fallback={<div className="route-loading"><LoadingState label="加载页面" /></div>}>
          <Routes location={location}>
          <Route path="/" element={<DashboardPage token={token} profile={profile} siteContent={siteContent} />} />
          <Route path="/login" element={authed ? <Navigate to="/" replace /> : <LoginPage onLogin={handleLogin} siteContent={siteContent} notice={loginNotice} lake={uiTheme === "lake"} />} />
          <Route path="/grades" element={hasFeature(profile, "GRADE_VIEW") ? <GradesPage token={token} profile={profile} /> : <div className="empty-state">当前账号未获成绩查看权限，请联系管理员。</div>} />
          <Route path="/class-comparison" element={staff && hasFeature(profile, "GROUP_ANALYSIS") ? <ClassComparisonPage token={token} /> : <Navigate to="/grades" replace />} />
          <Route path="/student-progress" element={hasFeature(profile, "GRADE_VIEW") ? <StudentProgressPage token={token} profile={profile} /> : <Navigate to="/grades" replace />} />
          <Route
            path="/groups"
            element={staff && hasFeature(profile, "GROUP_ANALYSIS")
              ? <GroupsPage token={token} profile={profile} />
              : <Navigate to="/grades" replace />}
          />
          <Route
            path="/question-scores"
            element={staff && hasFeature(profile, "QUESTION_SCORES")
              ? <QuestionScoresPage token={token} profile={profile} />
              : <Navigate to="/grades" replace />}
          />
          <Route
            path="/ai-analysis"
            element={staff && hasFeature(profile, "AI_ANALYSIS")
              ? <AiAnalysisPage token={token} profile={profile} />
              : <Navigate to="/grades" replace />}
          />
          <Route
            path="/ai-review"
            element={staff && hasFeature(profile, "AI_REVIEW")
              ? <AiReviewPage token={token} profile={profile} />
              : <Navigate to="/grades" replace />}
          />
          <Route path="/discipline" element={canDiscipline ? <DisciplinePage token={token} profile={profile} /> : <Navigate to="/grades" replace />} />
          <Route
            path="/users"
            element={profile?.role === "ADMIN" ? <UsersPage token={token} profile={profile} /> : <Navigate to="/grades" replace />}
          />
          <Route
            path="/settings"
            element={canSettings
              ? <SettingsPage profile={profile} role={profile?.role} token={token} siteContent={siteContent} onSiteContentChange={setSiteContent} uiTheme={uiTheme} onThemeChange={handleThemeChange} />
              : <Navigate to="/grades" replace />}
          />
          </Routes>
          </Suspense>
          </motion.div>
        {authed && <footer className="app-source"><SourceLinks /></footer>}
      </main>
    </div>
  );
}
