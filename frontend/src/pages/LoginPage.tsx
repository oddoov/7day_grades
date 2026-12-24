import { SourceLinks } from "../components/SourceLinks";
import { motion } from "framer-motion";
import { useEffect, useState } from "react";
import { ArrowRight, Clock3, Eye, EyeOff, GraduationCap, LockKeyhole, Moon, ShieldCheck, Sun, UserRound } from "lucide-react";
import { LakeMark } from "../components/LakeMark";
import { InlineLoading } from "../components/LoadingState";
import { BrandMark } from "../components/BrandMark";
import { DEFAULT_SITE_CONTENT, type SiteContent } from "../lib/siteContent";

type Props = {
  onLogin: (username: string, password: string) => Promise<void>;
  siteContent?: SiteContent;
  notice?: string;
  lake?: boolean;
};

const rememberedKey = "seven-dg-remembered-user";

export function LoginPage({ onLogin, siteContent = DEFAULT_SITE_CONTENT, notice = "", lake }: Props) {
  const [username, setUsername] = useState(() => lake ? localStorage.getItem(rememberedKey) || "" : "");
  const [remember, setRemember] = useState(Boolean(username));
  const [night, setNight] = useState(() => {
    const saved = localStorage.getItem("seven-dg-login-appearance");
    return saved ? saved === "night" : window.matchMedia("(prefers-color-scheme: dark)").matches;
  });
  const [help, setHelp] = useState(false);
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);
  const [noticeDismissed, setNoticeDismissed] = useState(false);
  const [passwordVisible, setPasswordVisible] = useState(false);
  const [now, setNow] = useState(() => new Date());

  useEffect(() => {
    setNoticeDismissed(false);
  }, [notice]);

  useEffect(() => {
    const timer = window.setInterval(() => setNow(new Date()), 1000);
    return () => window.clearInterval(timer);
  }, []);

  function clearFeedback() {
    setError("");
    setNoticeDismissed(true);
  }

  async function submit() {
    if (loading) {
      return;
    }
    clearFeedback();
    setLoading(true);
    try {
      await onLogin(username, password);
      if (lake && remember) localStorage.setItem(rememberedKey, username);
    } catch (err) {
      setError(err instanceof Error ? err.message : "登录失败");
    } finally {
      setLoading(false);
    }
  }

  if (lake) {
    const appearanceLabel = night ? "切换到日间模式" : "切换到夜间模式";
    const customTitle = siteContent.loginTitle && siteContent.loginTitle !== DEFAULT_SITE_CONTENT.loginTitle;
    return <section className={`lake-login${night ? " night" : ""}`}>
      <header className="lake-mast">
        <div className="lake-wordmark">
          <GraduationCap size={31} strokeWidth={2} aria-hidden="true" />
          <strong>{siteContent.brandNameEn}</strong><span>{siteContent.brandNameZh}</span>
        </div>
        <div className="lake-clock">
          <time dateTime={now.toISOString()}>
            <span>{now.toLocaleDateString("zh-CN", { month: "long", day: "numeric", weekday: "short" })}</span>
            {now.toLocaleTimeString("zh-CN", { hour: "2-digit", minute: "2-digit", hour12: false })}
          </time>
          <button type="button" title={appearanceLabel} aria-label={appearanceLabel} onClick={() => {
            localStorage.setItem("seven-dg-login-appearance", night ? "day" : "night");
            setNight(!night);
          }}>{night ? <Sun size={19} /> : <Moon size={18} />}</button>
        </div>
      </header>
      <motion.div className="lake-access" initial={{ opacity: 0, scale: 0.97, y: 10 }}
        animate={{ opacity: 1, scale: 1, y: 0 }}
        transition={{ type: "spring", stiffness: 360, damping: 38, opacity: { duration: 0.22 } }}>
        <LakeMark url={siteContent.logoUrl} />
        <h1>{customTitle ? siteContent.loginTitle : "成绩分析中心"}</h1>
        <p>{siteContent.loginDescription && siteContent.loginDescription !== DEFAULT_SITE_CONTENT.loginDescription
          && siteContent.loginDescription !== "围绕成绩、分组、通知与家校触达打造统一入口，支持管理员、老师、学生、家长四类角色。"
          ? siteContent.loginDescription : `使用你的 ${siteContent.brandNameEn} 账号登录`}</p>
        <form onSubmit={event => { event.preventDefault(); void submit(); }}>
          <div className="lake-field">
            <UserRound size={19} aria-hidden="true" />
            <input name="username" autoComplete="username" autoCapitalize="none" spellCheck={false}
              required aria-label="用户名" placeholder="用户名" value={username}
              onChange={event => { clearFeedback(); setUsername(event.target.value); }} />
          </div>
          <div className="lake-field">
            <LockKeyhole size={18} aria-hidden="true" />
            <input name="password" autoComplete="current-password" type={passwordVisible ? "text" : "password"}
              required aria-label="密码" placeholder="密码" value={password}
              onChange={event => { clearFeedback(); setPassword(event.target.value); }} />
            <button type="button" aria-label={passwordVisible ? "隐藏密码" : "显示密码"}
              title={passwordVisible ? "隐藏密码" : "显示密码"} onClick={() => setPasswordVisible(!passwordVisible)}>
              {passwordVisible ? <EyeOff size={19} /> : <Eye size={19} />}
            </button>
          </div>
          <div className="lake-options">
            <label><input type="checkbox" checked={remember} onChange={event => {
              setRemember(event.target.checked);
              if (!event.target.checked) localStorage.removeItem(rememberedKey);
            }} />记住用户名</label>
            <button type="button" aria-expanded={help} onClick={() => setHelp(!help)}>忘记密码？</button>
          </div>
          {help && <div role="status">请联系学校管理员重置密码。</div>}
          {!noticeDismissed && notice && !error && <div role="status">{notice}</div>}
          {error && <div role="alert">{error}</div>}
          <button className="lake-submit" type="submit" disabled={loading}>
            {loading ? <InlineLoading label="登录中" /> : <>登录 <ArrowRight size={18} aria-hidden="true" /></>}
          </button>
        </form>
      </motion.div>
      <footer>© {now.getFullYear()} {siteContent.brandNameEn} · {siteContent.brandNameZh}<br /><SourceLinks /></footer>
    </section>;
  }

  return (
    <section className="login-stage">
      <motion.div
        className="login-brand-panel"
        initial={{ opacity: 0, x: -18 }}
        animate={{ opacity: 1, x: 0 }}
        transition={{ duration: 0.48 }}
      >
        <div className="login-brand-lockup">
          <BrandMark url={siteContent.logoUrl} large />
          <div>
            <strong>{siteContent.brandNameEn}</strong>
            <span>{siteContent.brandNameZh}成绩分析中心</span>
          </div>
        </div>
        <div className="login-brand-copy">
          <h1>{siteContent.brandNameZh}<br />成绩中心</h1>
          <p>{siteContent.loginDescription}</p>
        </div>
        <div className="login-status-board" aria-label="系统当前状态">
          <div className="login-time-row">
            <Clock3 size={18} aria-hidden="true" />
            <strong>{now.toLocaleTimeString("zh-CN", { hour: "2-digit", minute: "2-digit", second: "2-digit", hour12: false })}</strong>
            <span>{now.toLocaleDateString("zh-CN", { month: "long", day: "numeric", weekday: "short" })}</span>
          </div>
          <div className="login-board-row">
            <span><span className="theme-copy-classic">WEB</span><span className="theme-copy-human">入口</span></span>
            <strong><span className="theme-copy-classic">READY</span><span className="theme-copy-human">已经准备好</span></strong>
            <small>成绩分析入口</small>
          </div>
          <div className="login-board-row">
            <span><span className="theme-copy-classic">DATA</span><span className="theme-copy-human">数据</span></span>
            <strong><span className="theme-copy-classic">ONLINE</span><span className="theme-copy-human">安心连接</span></strong>
            <small>统一数据视图</small>
          </div>
        </div>
      </motion.div>
      <motion.div
        className="login-access-panel"
        initial={{ opacity: 0, y: 16 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{ duration: 0.44, delay: 0.08 }}
      >
        <div className="login-access-head">
          <div className="login-security-mark"><ShieldCheck size={20} aria-hidden="true" /></div>
          <div>
            <h2>登录系统</h2>
            <p>{siteContent.loginTitle}</p>
          </div>
        </div>
        <form className="login-form" onSubmit={(event) => { event.preventDefault(); void submit(); }}>
          <label>
            用户名
            <input
              autoComplete="username"
              value={username}
              onChange={(event) => {
                clearFeedback();
                setUsername(event.target.value);
              }}
              placeholder="请输入用户名"
            />
          </label>
          <label>
            密码
            <span className="password-field">
              <input
                autoComplete="current-password"
                value={password}
                onChange={(event) => {
                  clearFeedback();
                  setPassword(event.target.value);
                }}
                placeholder="请输入密码"
                type={passwordVisible ? "text" : "password"}
              />
              <button
                type="button"
                className="password-toggle"
                onClick={() => setPasswordVisible((current) => !current)}
                title={passwordVisible ? "隐藏密码" : "显示密码"}
                aria-label={passwordVisible ? "隐藏密码" : "显示密码"}
              >
                {passwordVisible ? <EyeOff size={18} /> : <Eye size={18} />}
              </button>
            </span>
          </label>
          {notice && !error && !noticeDismissed ? <div className="status-banner warning compact">{notice}</div> : null}
          {error ? <div className="error-text">{error}</div> : null}
          <button className="primary-action" type="submit" disabled={loading || !username || !password}>
            {loading ? <InlineLoading label="登录中" /> : <><span>进入工作台</span><ArrowRight size={18} /></>}
          </button>
        </form>
        <p className="login-footnote">{window.location.host} · 统一身份认证<br /><SourceLinks /></p>
      </motion.div>
    </section>
  );
}
