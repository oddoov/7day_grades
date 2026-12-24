import { useEffect, useState } from "react";
import { Check, Pencil, Plus, RefreshCw, Trash2 } from "lucide-react";
import { apiDelete, apiFetch, apiPost } from "../lib/api";
import "./SevenDayRoutes.css";

type Profile = { endpoint: string; name: string };
type Directory = { endpoints: string[]; returned: number; remaining: number | null; previewOnly?: string[] };
type Settings = { active: string; revision: number; profiles: Profile[] };
type View = { settings: Settings; approved: string[]; defaultUrl: string; hasNetworks: boolean; webRules: string[] };
type KeyStatus = { configured: boolean };
const path = "/settings/seven-day-routes";

export function SevenDayRoutes({ token }: { token: string | null }) {
  const [view, setView] = useState<View>();
  const [reload, setReload] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [draft, setDraft] = useState<Profile>();
  const [directory, setDirectory] = useState<Directory & { protocol: string }>();
  const [keyword, setKeyword] = useState("");
  const [configured, setConfigured] = useState(false);
  const [editKey, setEditKey] = useState(false);
  const [filtersOpen, setFiltersOpen] = useState(false);
  const [key, setKey] = useState("");
  const [rules, setRules] = useState("");
  const [editRules, setEditRules] = useState(false);
  const [query, setQuery] = useState({ count: "5", country: "", maxLatency: "", protocol: "http", distinct: false });
  useEffect(() => {
    let cancelled = false;
    setBusy(true);
    setError("");
    setNotice("");
    setDraft(undefined);
    setDirectory(undefined);
    setKey("");
    setEditKey(false);
    Promise.all([apiFetch<View>(path, { token }), apiFetch<KeyStatus>(path + "/key", { token })]).then(([data, status]) => {
      if (!data?.settings || !Array.isArray(data.approved)) throw new Error("请先更新七天线路后端");
      if (!cancelled) {
        setView(data);
        setRules(data.webRules?.join("\n") ?? "");
        setEditRules(false);
        setConfigured(status.configured);
      }
    }).catch(e => {
      if (!cancelled) setError(e.message || "读取线路失败");
    }).finally(() => { if (!cancelled) setBusy(false); });
    return () => { cancelled = true; };
  }, [token, reload]);

  const profiles = view?.settings.profiles ?? [];
  const names = new Map(profiles.map(p => [p.endpoint, p.name]));
  const terms = keyword.trim().toLowerCase().split(/\s+/).filter(Boolean);
  function matchesKeyword(endpoint: string) {
    const text = (endpoint + " " + (names.get(endpoint) ?? "")).toLowerCase();
    return terms.every(term => text.includes(term));
  }
  const eligible = directory?.endpoints.filter(matchesKeyword) ?? [];
  const preview = directory?.previewOnly?.filter(matchesKeyword) ?? [];
  const newlyApproved = preview.filter(endpoint => view?.approved.includes(endpoint));
  const active = view?.settings.active ?? "default";
  const available = view?.approved.filter(item => !profiles.some(p => p.endpoint === item)) ?? [];
  const editing = profiles.some(p => p.endpoint === draft?.endpoint);
  const entries = rules.split(/\r?\n/).map(line => line.trim()).filter(Boolean);
  const rulesChanged = entries.join("\n") !== (view?.webRules ?? []).join("\n");
  const canSelect = !!view && (view.hasNetworks || !!view.approved.length);
  async function saveRules(select: boolean, endpoint?: string) {
    if (!view || busy) return;
    if (endpoint && (rulesChanged || !directory?.previewOnly?.includes(endpoint) || !/^\d{1,3}(\.\d{1,3}){3}:\d{1,5}$/.test(endpoint))) {
      setError(rulesChanged ? "请先保存或取消正在编辑的授权" : "仅支持单个公网 IPv4 和端口");
      return;
    }
    const nextRules = endpoint ? [...view.webRules, endpoint] : entries;
    if (!nextRules.length && !window.confirm("清空网页授权？服务器文件中的授权不受影响。")) return;
    setError("");
    setNotice("");
    setBusy(true);
    try {
      const updated = await apiPost<View>(path + "/rules", { revision: view.settings.revision, rules: nextRules }, token);
      setView(updated);
      setRules(updated.webRules.join("\n"));
      if (endpoint) {
        setNotice("已授权 " + endpoint + "，当前线路未改变");
        return;
      }
      setDirectory(undefined);
      setEditRules(false);
      if (select) await lookup(true, updated);
      else setNotice("网页授权已保存，即时生效");
    } catch (e) {
      setError(e instanceof Error ? e.message : "保存授权失败");
    } finally {
      setBusy(false);
    }
  }
  async function changeKey(clear: boolean) {
    if (busy || (clear && !window.confirm("清除服务商密钥？已保存的线路不受影响。"))) return;
    setBusy(true);
    setError("");
    setNotice("");
    try {
      const result = clear ? await apiDelete<KeyStatus>(path + "/key", token)
        : await apiPost<KeyStatus>(path + "/key", { key: key.trim() }, token);
      setConfigured(result.configured);
      setEditKey(false);
      setDirectory(undefined);
      setNotice(clear ? "已清除 API Key" : "已保存 API Key");
    } catch (e) {
      setError(e instanceof Error ? e.message : "密钥更新失败");
    } finally {
      setKey("");
      setBusy(false);
    }
  }
  function selectNode(endpoint: string, snapshot = view) {
    if (endpoint === active) {
      setNotice("当前线路符合国内筛选条件，已保留 " + endpoint);
      return;
    }
    const next = profiles.some(p => p.endpoint === endpoint) ? profiles :
      [...profiles, { name: "节点 " + endpoint.replace(":", "-"), endpoint }];
    return save(next, endpoint, "已选用 " + endpoint, snapshot);
  }

  async function lookup(domestic = false, snapshot = view) {
    if (!snapshot || busy || draft || key || !configured) return;
    const country = domestic ? "CN" : query.country.trim();
    const maxLatency = query.maxLatency ? Number(query.maxLatency) : domestic ? 500 : null;
    if (domestic) setQuery({ ...query, country, maxLatency: String(maxLatency) });
    setBusy(true);
    setDirectory(undefined);
    setError("");
    setNotice("");
    try {
      const result = await apiPost<Directory>(path + "/directory", {
        count: Number(query.count), country, maxLatency, protocol: query.protocol, distinct: query.distinct,
      }, token);
      if (!Array.isArray(result?.endpoints)) throw new Error("代理目录响应异常，请检查后端版本");
      setDirectory({ ...result, protocol: query.protocol.toUpperCase() });
      if (domestic) {
        const filtered = result.endpoints.filter(matchesKeyword);
        const matches = new Set(filtered);
        const saved = [active, ...profiles.map(p => p.endpoint)].find(item => matches.has(item));
        const candidate = saved ?? snapshot.approved.find(item => matches.has(item)) ?? filtered[0];
        if (!candidate) setNotice("没有符合筛选条件的已授权国内节点，已保留原线路。");
        else if (!saved && profiles.length >= 32) setError("线路已满，未切换。请先删除闲置线路。");
        else await selectNode(candidate, snapshot);
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "代理目录请求失败");
    } finally {
      setBusy(false);
    }
  }
  async function save(next: Profile[], selected: string, message: string, snapshot = view) {
    if (!snapshot || busy) return;
    setBusy(true);
    setNotice("");
    setError("");
    try {
      const updated = await apiPost<View>(path, {
        revision: snapshot.settings.revision, profiles: next, active: selected,
      }, token);
      setView(updated);
      setDraft(undefined);
      setNotice(message);
    } catch (e) {
      setError(e instanceof Error ? e.message : "保存失败");
    } finally {
      setBusy(false);
    }
  }

  return <div id="settings-routes" className="smtp-editor glass-subtle settings-panel route-panel" role="tabpanel" aria-labelledby="settings-tab-routes">
    <div className="route-line">
      <div><strong>七天同步线路</strong><small>全站生效 · 进行中的任务保持原线路</small></div>
      <button type="button" disabled={busy || !!draft} title="刷新线路" aria-label="刷新线路" onClick={() => setReload(n => n + 1)}><RefreshCw size={16} /></button>
    </div>
    {view && <>
      {[
        { endpoint: "default", name: "服务器默认" },
        { endpoint: "direct", name: "七天直连" },
        ...profiles,
      ].map(p => {
        const custom = p.endpoint !== "default" && p.endpoint !== "direct";
        const unavailable = custom && !view.approved.includes(p.endpoint);
        const current = p.endpoint === active;
        return <div className="route-line" key={p.endpoint}>
          <div><strong>{p.name}</strong><small>{custom ? p.endpoint : p.endpoint === "direct" ? "https://fx.7net.cc" : view.defaultUrl}</small>
            {unavailable && <small role="alert">已不在许可清单</small>}
          </div>
          <div className="route-actions">
          {current ? <span className="route-active"><Check size={16}/>已选</span> :
            <button type="button" disabled={busy || unavailable || !!draft} onClick={() => {
              if (window.confirm("将全站新发起的七天同步切换到「" + p.name + "」？")) void save(profiles, p.endpoint, "已切换到「" + p.name + "」");
            }}>切换</button>}
          {custom && <>
            <button type="button" title="修改名称" aria-label={"修改名称 " + p.name} disabled={busy || !!draft || unavailable} onClick={() => setDraft(p)}><Pencil size={15}/></button>
            <button type="button" title={current ? "切换后可删除" : "删除线路"} aria-label={"删除线路 " + p.name} disabled={current || busy || !!draft} onClick={() => {
              if (window.confirm("删除「" + p.name + "」？")) void save(profiles.filter(item => item !== p), active, "线路已删除");
            }}><Trash2 size={15}/></button>
          </>}
          </div>
        </div>;
      })}
      {!draft && <details className="route-directory">
        <summary>从服务商获取节点 <small>proxy.h-acker.cc · API Key {configured ? "已配置" : "未配置"}</small></summary>
        {configured && <button type="button" className="route-link" disabled={busy}
          onClick={() => { setKey(""); setEditKey(!editKey); }}>{editKey ? "取消修改" : "管理密钥"}</button>}
        {(!configured || editKey) && <form onSubmit={e => { e.preventDefault(); void changeKey(false); }}>
          <label className="route-key">API Key
            <input type="password" autoComplete="new-password" maxLength={4096} disabled={busy}
              value={key} onChange={e => setKey(e.target.value)} placeholder={configured ? "输入新密钥以替换" : "填写服务商 API Key"} />
          </label>
          <div className="route-actions">
            <button disabled={busy || !key.trim()}>{configured ? "更新密钥" : "保存密钥"}</button>
            {configured && <button type="button" disabled={busy} onClick={() => void changeKey(true)}>清除密钥</button>}
          </div>
        </form>}
        {!Array.isArray(view.webRules) ? <div role="alert">网页授权需要更新后端 JAR</div> :
          <div className="route-permissions">
            <div className="route-line">
              <div><strong>自有节点授权</strong><small>网页授权 {view.webRules.length} 条 · {canSelect ? "已生效" : "未配置"}</small></div>
              <button type="button" disabled={busy} onClick={() => {
                if (editRules) setRules(view.webRules.join("\n"));
                setEditRules(!editRules);
              }}>{editRules ? "取消" : "管理授权"}</button>
            </div>
            {editRules && <form onSubmit={e => {
              e.preventDefault();
              void saveRules((e.nativeEvent as SubmitEvent).submitter?.getAttribute("value") === "select");
            }}>
              <label className="route-key">自有公网 IPv4 或网段（每行一条）
                <textarea rows={3} spellCheck={false} disabled={busy} value={rules}
                  placeholder={"IPv4:端口\n网段/24:端口"} onChange={e => setRules(e.target.value)} />
              </label>
              <small>仅登记由你管理或获得使用授权的 HTTP CONNECT 节点。网段支持 /24 至 /32。</small>
              <div className="route-directory-actions">
                <button className="route-add" disabled={busy || !rulesChanged}>保存授权</button>
                <button className="route-add" value="select" disabled={busy || !rulesChanged || !entries.length || !configured || !!key}>保存并选用国内节点</button>
              </div>
            </form>}
          </div>}
        <form onSubmit={e => {
          e.preventDefault();
          void lookup((e.nativeEvent as SubmitEvent).submitter?.getAttribute("value") === "domestic");
        }}>
          <button type="button" className="route-link" aria-expanded={filtersOpen} onClick={() => setFiltersOpen(!filtersOpen)}>
            {filtersOpen ? "收起筛选" : "筛选 · " + query.protocol.toUpperCase() + " · " + query.count + " 个" + (query.country ? " · " + query.country : "")}
          </button>
          <div className="route-filters" hidden={!filtersOpen}>
            <label>节点协议<select disabled={busy} value={query.protocol} onChange={e => setQuery({ ...query, protocol: e.target.value })}>
              <option value="http">HTTP</option>
              <option value="https">HTTPS</option>
            </select></label>
            <label>数量<input type="number" required min={1} max={30} value={query.count}
              onChange={e => setQuery({ ...query, count: e.target.value })}/></label>
            <label>国家代码<input placeholder="不限" maxLength={2} pattern="[A-Za-z]{2}" value={query.country}
              onChange={e => setQuery({ ...query, country: e.target.value.toUpperCase() })}/></label>
            <label>延迟上限 (ms)<input type="number" min={1} placeholder="不限" value={query.maxLatency}
              onChange={e => setQuery({ ...query, maxLatency: e.target.value })}/></label>
          </div>
          <div className="route-search" hidden={!filtersOpen}>
            <label>本批关键字<input type="search" value={keyword} disabled={busy} maxLength={128}
              onChange={e => setKeyword(e.target.value)} placeholder="IP、端口、线路名" /></label>
            <label className="route-distinct"><input type="checkbox" checked={query.distinct} disabled={busy}
              onChange={e => setQuery({ ...query, distinct: e.target.checked })}/>出口 IP 去重</label>
          </div>
          <div className="route-directory-actions">
            <button className="route-add" disabled={busy || !!key || !configured}>获取节点</button>
            <button className="route-add" type="submit" value="domestic" disabled={busy || !!key || !configured || rulesChanged || !canSelect}
              title="CN · 默认延迟上限 500 ms · 切换全站新任务">一键选用国内节点</button>
          </div>
          {!configured || key ? <small>{key ? "密钥尚未保存" : "尚未配置 API Key"}</small> : null}
        </form>
        {directory && <div aria-live="polite">
          <small>{directory.protocol} · 返回 {directory.returned} · 匹配 {eligible.length + preview.length} · 已授权 {eligible.length + newlyApproved.length} · 本分钟剩余 {directory.remaining ?? "未知"}</small>
          {preview.length > newlyApproved.length && rulesChanged && <small>存在未保存的授权修改，请先保存或取消</small>}
          {preview.length > newlyApproved.length && view.webRules?.length >= 64 && <small>已达 64 条授权上限，请先移除闲置授权</small>}
          {directory.returned === 0 && <small>服务商未返回符合条件的节点</small>}
          {directory.returned > 0 && !eligible.length && !preview.length && <small>本批节点没有匹配的关键字</small>}
          {eligible.map(endpoint => <div className="route-line" key={endpoint}>
            <div>{endpoint}{names.has(endpoint) && <small>{names.get(endpoint)}</small>}</div>
            {active === endpoint ? <small>已选</small> :
              <button type="button" disabled={busy || (profiles.length >= 32 && !profiles.some(p => p.endpoint === endpoint))}
                onClick={() => void selectNode(endpoint)}>选用</button>}
          </div>)}
          {preview.map(endpoint => <div className="route-line route-review" key={endpoint}>
            <div>{endpoint}</div>
            {newlyApproved.includes(endpoint) ? <>
              {active !== endpoint && <button type="button" disabled={busy || (profiles.length >= 32 && !names.has(endpoint))}
                onClick={() => void selectNode(endpoint)}>选用</button>}
              <span className="route-active"><Check size={16}/>{active === endpoint ? "已选" : "已授权"}</span>
            </> : <button type="button" title={"授权 " + endpoint}
              disabled={busy || rulesChanged || !Array.isArray(view.webRules) || view.webRules.length >= 64}
              onClick={() => void saveRules(false, endpoint)}>授权</button>}
          </div>)}
        </div>}
      </details>}
      {draft ? <form onSubmit={e => {
        e.preventDefault();
        const entry = { ...draft, name: draft.name.trim() };
        void save(editing ? profiles.map(p => p.endpoint === entry.endpoint ? entry : p) : [...profiles, entry], active, "线路已保存");
      }}>
        <label>服务商或服务器名称<input required maxLength={32} disabled={busy} value={draft.name} placeholder="例如：杭州机房" onChange={e => setDraft({ ...draft, name: e.target.value })}/></label>
        <label>HTTP CONNECT 代理<select disabled={editing || busy} value={draft.endpoint} onChange={e => setDraft({ ...draft, endpoint: e.target.value })}>
          {(editing ? [draft.endpoint] : available).map(item => <option key={item}>{item}</option>)}
        </select></label>
        <div className="route-actions"><button disabled={busy || !draft.name.trim()}>保存线路</button>
          <button type="button" disabled={busy} onClick={() => { setDraft(undefined); setError(""); }}>取消</button></div>
      </form> : available.length > 0 && profiles.length < 32 ?
        <button className="route-add" type="button" disabled={busy} onClick={() => { setNotice(""); setDraft({ endpoint: available[0], name: "" }); }}><Plus size={16}/>添加线路</button> :
        <small>{profiles.length >= 32 ? "已保存 32 条线路，请先删除闲置线路" : view.hasNetworks ? "已启用自有网段" :
          !view.approved.length ? "暂无已授权线路" : "没有更多可添加的线路"}</small>}
    </>}
    {error && <div role="alert">{error}</div>}
    <div role="status">{busy ? "正在更新…" : notice}</div>
  </div>;
}
