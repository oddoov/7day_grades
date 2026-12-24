import { useEffect, useMemo, useState } from "react";
import { RefreshCw } from "lucide-react";
import { useSearchParams } from "react-router-dom";
import { apiFetch } from "../lib/api";
import type { StoredProfile } from "../lib/storage";
import { ANALYSIS_SUBJECTS, changeText, numberText, type Progress, type ProgressScore } from "../lib/gradeAnalysis";
import { LoadingState } from "../components/LoadingState";

type Student = { id?: number; studentCode: string; studentRecordCode?: string; studentName: string; classCode: string; className: string };
export function StudentProgressPage({ token, profile }: { token: string | null; profile: StoredProfile | null }) {
  const [params] = useSearchParams();
  const [students, setStudents] = useState<Student[]>([]);
  const [selectedClassCode, setSelectedClassCode] = useState(params.get("classCode") || profile?.classCode || "");
  const [studentName, setStudentName] = useState(params.get("studentName") || "");
  const [search, setSearch] = useState("");
  const [count, setCount] = useState(5);
  const [metric, setMetric] = useState("total");
  const [data, setData] = useState<Progress | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [reload, setReload] = useState(0);
  const staff = ["ADMIN", "DIRECTOR", "TEACHER"].includes(profile?.role || "");
  useEffect(() => {
    const controller = new AbortController();
    setLoading(true); setError("");
    apiFetch<Student[]>(staff ? "/users/students" : "/grades/scores", { token, signal: controller.signal })
      .then(items => {
        const visible = profile?.role === "TEACHER" ? items.filter(item => item.classCode === profile.classCode) : items;
        const unique = [...new Map(visible.map(s => {
          const code = s.studentRecordCode || s.studentCode;
          return [`${s.classCode}|${s.studentName}|${code}`, { ...s, studentCode: code }];
        })).values()];
        setStudents(unique);
        setSelectedClassCode(current => unique.some(s => s.classCode === current) ? current : unique[0]?.classCode || "");
        if (!unique.length) setLoading(false);
      })
      .catch(e => { if (!controller.signal.aborted) { setError(e.message); setLoading(false); } });
    return () => controller.abort();
  }, [token, staff, profile?.role, profile?.classCode, reload]);
  const classOptions = useMemo(() => [...new Map(students.map(s => [s.classCode, { classCode: s.classCode, className: s.className }])).values()], [students]);
  const classStudents = useMemo(() => students.filter(s => s.classCode === selectedClassCode), [students, selectedClassCode]);
  const nameOptions = useMemo(() => [...new Map(classStudents
    .filter(s => `${s.studentName} ${s.studentCode}`.toLowerCase().includes(search.toLowerCase()))
    .map(s => [s.studentName, s])).values()], [classStudents, search]);
  useEffect(() => {
    setStudentName(current => nameOptions.some(s => s.studentName === current) ? current : nameOptions[0]?.studentName || "");
  }, [nameOptions]);
  useEffect(() => {
    if (!selectedClassCode || !studentName) return;
    const controller = new AbortController();
    setLoading(true); setError(""); setData(null);
    const query = new URLSearchParams({ classCode: selectedClassCode, className: classOptions.find(item => item.classCode === selectedClassCode)?.className || "", studentName, count: String(count) });
    apiFetch<Progress>(`/grades/student-progress?${query.toString()}`, { token, signal: controller.signal })
      .then(setData).catch(e => { if (!controller.signal.aborted) setError(e.message); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [token, selectedClassCode, studentName, count, reload, classOptions]);
  const total = data?.subjects.find(s => s.key === "total");
  return <section className="analysis-page">
    <div className="analysis-toolbar">
      <label>班级<select value={selectedClassCode} onChange={e => { setSelectedClassCode(e.target.value); setSearch(""); }} disabled={!classOptions.length}>{classOptions.map(item => <option key={item.classCode} value={item.classCode}>{item.className} · {item.classCode}</option>)}</select></label>
      <label>姓名<select value={studentName} onChange={e => setStudentName(e.target.value)} disabled={!nameOptions.length}>{nameOptions.map(s => <option key={`${s.studentName}-${s.studentCode}`} value={s.studentName}>{s.studentName} · {s.studentCode}</option>)}</select></label>
      <label>筛选<input type="search" value={search} onChange={e => setSearch(e.target.value)} placeholder="输入姓名或考号" /></label>
      <label>考试范围<select value={count} onChange={e => setCount(Number(e.target.value))}>{[3, 5, 10, 20].map(n => <option key={n} value={n}>最近 {n} 次</option>)}</select></label>
      <button type="button" className="icon-button" title="刷新分析" aria-label="刷新分析" disabled={loading} onClick={() => setReload(r => r + 1)}><RefreshCw size={18} /></button>
    </div>
    {search && !nameOptions.length ? <p role="status">当前班级没有匹配的学生</p> : null}
    {error ? <div role="alert" className="error-text">{error}</div> : null}
    {loading ? <LoadingState label="分析近期考试" /> : !data?.scores.length ? <p className="analysis-empty">{students.length ? "该学生暂无考试成绩" : "没有可查看的学生"}</p> : <>
      <div className="analysis-section-heading"><h2>{data.studentName}的进退步</h2><span>{data.scores.length} 次考试 · {data.scores[0].examDate} 至 {data.scores[data.scores.length - 1].examDate}</span></div>
      <div className="analysis-metrics">
        <div><small>最新总分</small><strong>{numberText(total?.latest)}</strong></div>
        <div><small>总分较首场</small><strong>{changeText(total?.change)}</strong></div>
        <div><small>年级位次较首场</small><strong>{changeText(data.gradeRankChange, true)}</strong></div>
        <div><small>班级位次较首场</small><strong>{changeText(data.classRankChange, true)}</strong></div>
      </div>
      <div className="progress-observations">{data.observations.map(text => <p key={text}>{text}</p>)}</div>
      <div className="analysis-section-heading"><h2>考试变化</h2><label>指标<select value={metric} onChange={e => setMetric(e.target.value)}>{ANALYSIS_SUBJECTS.map(([key, text]) => <option key={key} value={key}>{text}</option>)}<option value="gradeRank">年级位次</option><option value="classRank">班级位次</option></select></label></div>
      <ProgressChart scores={data.scores} metric={metric} />
      <div className="analysis-table-wrap"><table className="analysis-table"><thead><tr><th>场次</th><th>考试</th><th>日期</th><th>所选指标</th><th>班级位次</th><th>年级位次</th></tr></thead><tbody>{data.scores.map((s, i) => <tr key={`${s.examDate}-${s.examName}`}><td>{i + 1}</td><th>{s.examName}</th><td>{s.examDate}</td><td>{numberText(s[metric as keyof ProgressScore] as number | null)}</td><td>{s.classRank ?? "—"}</td><td>{s.gradeRank ?? "—"}</td></tr>)}</tbody></table></div>
      <div className="analysis-section-heading"><h2>单科变化</h2><span>较首场与较上场 · 缺考不按零分处理</span></div>
      <div className="analysis-table-wrap"><table className="analysis-table"><thead><tr><th>科目</th><th>首场</th><th>最新</th><th>较首场</th><th>较上场</th><th>有效场次</th></tr></thead><tbody>{data.subjects.filter(s => s.validCount > 0).map(s => <tr key={s.key}><th>{s.label}</th><td>{numberText(s.first)}</td><td>{numberText(s.latest)}</td><td className={s.change == null ? "" : s.change > 0 ? "analysis-positive" : s.change < 0 ? "analysis-negative" : ""}>{changeText(s.change)}</td><td>{changeText(s.previousChange)}</td><td>{s.validCount}</td></tr>)}</tbody></table></div>
    </>}
  </section>;
}

function ProgressChart({ scores, metric }: { scores: ProgressScore[]; metric: string }) {
  const values = scores.map(s => s[metric as keyof ProgressScore] as number | null | undefined);
  const valid = values.filter((v): v is number => v != null && Number.isFinite(v));
  if (!valid.length) return <p className="analysis-empty">所选指标暂无数据</p>;
  const rank = metric.endsWith("Rank");
  const low = rank ? Math.max(1, Math.min(...valid) - 2) : Math.max(0, Math.min(...valid) - 10);
  const high = Math.max(low + 1, Math.max(...valid) + (rank ? 2 : 10));
  const width = Math.max(560, scores.length * 58), height = 260;
  const x = (i: number) => 54 + i / Math.max(1, scores.length - 1) * (width - 100);
  const y = (v: number) => 28 + (rank ? (v - low) : (high - v)) / (high - low) * 186;
  let penDown = false;
  const path = values.map((v, i) => { if (v == null) { penDown = false; return ""; } const part = `${penDown ? "L" : "M"}${x(i)},${y(v)}`; penDown = true; return part; }).join(" ");
  return <div className="analysis-chart-scroll"><svg className="progress-chart" viewBox={`0 0 ${width} ${height}`} style={{ minWidth: width }} role="img" aria-label={rank ? "位次趋势，越靠上排名越好" : "成绩趋势"}>
    {[0, 1, 2, 3, 4].map(i => { const value = low + (high - low) * i / 4; return <g key={i}><line x1={48} x2={width - 32} y1={y(value)} y2={y(value)} className="chart-grid" /><text x={40} y={y(value) + 4} textAnchor="end">{rank ? Math.round(value) : Number(value.toFixed(1))}</text></g>; })}
    <path d={path} fill="none" stroke="#238677" strokeWidth={3} />
    {values.map((v, i) => <g key={i}><text x={x(i)} y={242} textAnchor="middle">第 {i + 1} 场</text>{v != null ? <><circle cx={x(i)} cy={y(v)} r={5} fill="#238677"><title>{scores[i].examName}：{v}</title></circle><text x={x(i)} y={y(v) - 10} textAnchor="middle">{numberText(v)}</text></> : null}</g>)}
  </svg></div>;
}
