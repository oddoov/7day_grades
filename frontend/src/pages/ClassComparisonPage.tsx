import { useEffect, useMemo, useState } from "react";
import { RefreshCw } from "lucide-react";
import { apiFetch } from "../lib/api";
import { ANALYSIS_SUBJECTS, numberText, type AnalysisSubject, type Comparison, type ExamOption } from "../lib/gradeAnalysis";
import { LoadingState } from "../components/LoadingState";

export function ClassComparisonPage({ token }: { token: string | null }) {
  const [exams, setExams] = useState<ExamOption[]>([]);
  const [examId, setExamId] = useState("");
  const [subject, setSubject] = useState<AnalysisSubject>("total");
  const [selected, setSelected] = useState<string[]>([]);
  const [data, setData] = useState<Comparison | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [reload, setReload] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    setLoading(true); setError("");
    apiFetch<ExamOption[]>("/grades/comparison/exams", { token, signal: controller.signal })
      .then(items => { setExams(items); setExamId(current => items.some(e => String(e.id) === current) ? current : String(items[0]?.id || "")); if (!items.length) setLoading(false); })
      .catch(e => { if (!controller.signal.aborted) { setError(e.message); setLoading(false); } });
    return () => controller.abort();
  }, [token, reload]);
  useEffect(() => {
    if (!examId) return;
    const controller = new AbortController();
    setLoading(true); setData(null); setError("");
    apiFetch<Comparison>(`/grades/comparison?examId=${examId}`, { token, signal: controller.signal })
      .then(next => { setData(next); setSelected(next.classes.map(c => c.classCode)); })
      .catch(e => { if (!controller.signal.aborted) setError(e.message); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [token, examId, reload]);
  const rows = useMemo(() => {
    const ordered = (data?.classes || []).filter(c => selected.includes(c.classCode))
      .sort((a, b) => (b.subjects[subject].average ?? -Infinity) - (a.subjects[subject].average ?? -Infinity) || a.classCode.localeCompare(b.classCode));
    let rank = 0;
    return ordered.map((c, i) => {
      if (!i || c.subjects[subject].average !== ordered[i - 1].subjects[subject].average) rank = i + 1;
      return { ...c, rank: c.subjects[subject].average == null ? null : rank };
    });
  }, [data, selected, subject]);
  const overall = data?.overall[subject];
  const max = Math.max(1, ...rows.map(r => r.subjects[subject].average || 0));
  const label = ANALYSIS_SUBJECTS.find(s => s[0] === subject)?.[1];
  return <section className="analysis-page">
    <div className="analysis-toolbar">
      <label>考试<select value={examId} onChange={e => setExamId(e.target.value)} disabled={!exams.length}>{exams.map(e => <option key={e.id} value={e.id}>{e.examName} · {e.examDate}</option>)}</select></label>
      <label>科目<select value={subject} onChange={e => setSubject(e.target.value as AnalysisSubject)}>{ANALYSIS_SUBJECTS.map(([key, text]) => <option key={key} value={key}>{text}</option>)}</select></label>
      <button type="button" className="icon-button" aria-label="刷新对比" title="刷新对比" disabled={loading} onClick={() => setReload(r => r + 1)}><RefreshCw size={18} /></button>
    </div>
    {error ? <div role="alert" className="error-text">{error}</div> : null}
    {loading ? <LoadingState label="统计班级成绩" /> : !data ? <p className="analysis-empty">{exams.length ? "暂无对比数据" : "还没有已导入成绩的考试"}</p> : <>
      <details className="analysis-class-picker" open={data.classes.length <= 6}>
        <summary>对比班级 <span>已选 {selected.length} / {data.classes.length}</span></summary>
        <div className="analysis-picker-actions"><button className="ghost-action" type="button" onClick={() => setSelected(data.classes.map(c => c.classCode))}>全选</button><button className="ghost-action" type="button" onClick={() => setSelected([])}>清空</button></div>
        <div className="analysis-checkboxes">{data.classes.map(c => <label key={c.classCode}><input type="checkbox" checked={selected.includes(c.classCode)} onChange={e => setSelected(current => e.target.checked ? [...current, c.classCode] : current.filter(code => code !== c.classCode))} />{c.className}</label>)}</div>
      </details>
      <div className="analysis-metrics">
        <div><small>所选班级</small><strong>{selected.length}</strong></div>
        <div><small>所选班级有效成绩</small><strong>{rows.reduce((sum, c) => sum + c.subjects[subject].count, 0)} <em>人</em></strong></div>
        <div><small>全场{label}平均分</small><strong>{numberText(overall?.average)}</strong></div>
        <div><small>全场{label}最高分</small><strong>{numberText(overall?.highest)}</strong></div>
      </div>
      {!rows.length ? <p className="analysis-empty">请选择要对比的班级</p> : <>
        <div className="analysis-section-heading"><h2>{label}班级均分</h2><span>按所选班级均分排名 · 缺考不计入，零分计入</span></div>
        <div className="comparison-bars">{rows.map((row, index) => <div className="comparison-bar-row" key={row.classCode}>
          <span className="comparison-rank">{row.rank ?? "—"}</span><strong title={row.className}>{row.className}</strong>
          <div className="comparison-bar-track"><div className={`comparison-bar-fill tone-${index % 4}`} style={{ width: `${(row.subjects[subject].average || 0) / max * 100}%` }} /></div>
          <span>{numberText(row.subjects[subject].average)}</span>
        </div>)}</div>
        <div className="analysis-table-wrap"><table className="analysis-table"><caption>{data.exam.examName} · {label}</caption><thead><tr><th>所选排名</th><th>班级</th><th>有成绩人数</th><th>平均分</th><th>最高分</th><th>最低分</th><th>与全场均分差</th></tr></thead>
          <tbody>{rows.map(c => { const m = c.subjects[subject]; const diff = m.average != null && overall?.average != null ? m.average - overall.average : null; return <tr key={c.classCode}><td>{c.rank ?? "—"}</td><th>{c.className}</th><td>{m.count}</td><td>{numberText(m.average)}</td><td>{numberText(m.highest)}</td><td>{numberText(m.lowest)}</td><td className={diff == null ? "" : diff > 0 ? "analysis-positive" : diff < 0 ? "analysis-negative" : ""}>{diff != null && diff > 0 ? "+" : ""}{numberText(diff)}</td></tr>; })}</tbody></table></div>
        <div className="analysis-section-heading"><h2>各科均分</h2><span>同一场考试 · 各科按实际有成绩人数计算</span></div>
        <div className="analysis-table-wrap"><table className="analysis-table"><thead><tr><th>班级</th>{ANALYSIS_SUBJECTS.map(([key, text]) => <th key={key}>{text}</th>)}</tr></thead><tbody>{rows.map(c => <tr key={c.classCode}><th>{c.className}</th>{ANALYSIS_SUBJECTS.map(([key]) => <td key={key}>{numberText(c.subjects[key].average)}</td>)}</tr>)}</tbody></table></div>
      </>}
    </>}
  </section>;
}
