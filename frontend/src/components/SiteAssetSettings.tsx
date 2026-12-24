import { useEffect, useRef, useState } from "react";
import { ImagePlus, RotateCcw, Upload, X } from "lucide-react";
import { LakeMark } from "./LakeMark";
import { apiDelete, apiFetch, publicAssetUrl } from "../lib/api";
import type { SiteContent } from "../lib/siteContent";

type Props = { token: string | null; content: SiteContent; onChange: (content: SiteContent) => void };
export function SiteAssetSettings(props: Props) {
  return <section className="site-assets-settings" aria-label="品牌图片">
    <h3>Logo 与成绩单水印</h3>
    <div className="site-assets-grid">
      <AssetEditor {...props} kind="logo" title="网站 Logo" />
      <AssetEditor {...props} kind="watermark" title="成绩单水印" />
    </div>
  </section>;
}

function AssetEditor({ token, content, onChange, kind, title }: Props & { kind: "logo" | "watermark"; title: string }) {
  const input = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File | null>(null);
  const [preview, setPreview] = useState("");
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const saved = kind === "logo" ? content.logoUrl : content.watermarkUrl;
  useEffect(() => {
    if (!file) { setPreview(""); return; }
    const url = URL.createObjectURL(file);
    setPreview(url);
    return () => URL.revokeObjectURL(url);
  }, [file]);
  function select(next?: File) {
    if (!next) return;
    setMessage(""); setError("");
    if (!["image/png", "image/jpeg"].includes(next.type) || next.size > 2 * 1024 * 1024) {
      setError("请选择不超过 2MB 的 PNG 或 JPG 图片"); return;
    }
    setFile(next);
  }
  async function save(reset = false) {
    if (busy || (!reset && !file)) return;
    if (reset && !window.confirm(`恢复默认${title}？`)) return;
    setBusy(true); setError(""); setMessage("");
    try {
      const body = new FormData();
      if (file) body.append("file", file);
      const next = reset
        ? await apiDelete<SiteContent>(`/settings/site-assets/${kind}`, token)
        : await apiFetch<SiteContent>(`/settings/site-assets/${kind}`, { method: "POST", body, token });
      onChange(next); setFile(null); setMessage(reset ? "已恢复默认图片" : "图片已保存");
    } catch (e) { setError(e instanceof Error ? e.message : "保存失败"); }
    finally { setBusy(false); }
  }
  return <article className="site-asset-editor">
    <strong>{title}</strong>
    <div className={`asset-preview ${kind === "watermark" ? "watermark-preview" : ""}`}>
      {preview || saved ? <img src={preview || publicAssetUrl(saved)} alt={`${title}预览`} /> : kind === "logo"
        ? <><span className="legacy-logo">7</span><span className="lake-preview"><LakeMark /></span></>
        : <span>7DG成绩分析中心</span>}
    </div>
    <small>PNG / JPG，最多 2MB{kind === "watermark" ? "，建议透明背景" : "，建议正方形"}</small>
    <input ref={input} type="file" accept="image/png,image/jpeg" hidden onChange={e => { select(e.target.files?.[0]); e.target.value = ""; }} />
    <div className="asset-actions">
      <button type="button" className="ghost-action" disabled={busy} onClick={() => input.current?.click()}><ImagePlus size={16} />选择图片</button>
      {file ? <><button type="button" disabled={busy} onClick={() => void save()}><Upload size={16} />{busy ? "保存中" : "保存图片"}</button>
        <button type="button" className="icon-button" title="取消选择" aria-label="取消选择" disabled={busy} onClick={() => setFile(null)}><X size={16} /></button></> : null}
      {saved && !file ? <button type="button" className="icon-button" title="恢复默认图片" aria-label="恢复默认图片" disabled={busy} onClick={() => void save(true)}><RotateCcw size={16} /></button> : null}
    </div>
    {error ? <div role="alert" className="error-text">{error}</div> : <div role="status">{message}</div>}
  </article>;
}
