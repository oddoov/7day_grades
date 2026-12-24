import { useEffect, useMemo, useState } from "react";
import { hasFeature } from "../lib/permissions";
import { SectionTitle } from "../components/SectionTitle";
import { LoadingState } from "../components/LoadingState";
import { apiDelete, apiFetch, apiPost, apiPut } from "../lib/api";
import type { StoredProfile } from "../lib/storage";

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
  id?: number;
  studentCode: string;
  studentName: string;
  classCode: string;
  className: string;
};

type DisciplineLevel = "MINOR" | "NORMAL" | "SERIOUS" | "MAJOR";

type DisciplineRecord = {
  id: number;
  studentId: number;
  studentCode: string;
  studentName: string;
  classCode: string;
  className: string;
  level: DisciplineLevel;
  levelText: string;
  content: string;
  deductScore: number;
  recordedByName: string;
  occurredAt: string;
  createdAt: string;
};

type DisciplineRanking = {
  studentId: number;
  studentCode: string;
  studentName: string;
  classCode: string;
  className: string;
  totalDeductScore: number;
  recordCount: number;
  latestOccurredAt?: string | null;
};

type DisciplineNotification = {
  id: number;
  recordId: number;
  studentName: string;
  className: string;
  title: string;
  message: string;
  createdAt: string;
};

type DisciplineOverview = {
  records: DisciplineRecord[];
  rankings: DisciplineRanking[];
  notifications: DisciplineNotification[];
};

const LEVELS: Array<{ value: DisciplineLevel; label: string; score: number }> = [
  { value: "MINOR", label: "轻微违纪", score: 1 },
  { value: "NORMAL", label: "一般违纪", score: 2 },
  { value: "SERIOUS", label: "严重违纪", score: 5 },
  { value: "MAJOR", label: "重大违纪", score: 10 },
];

function classLabel(item: ClassOption) {
  return `${item.className} (${item.classCode})`;
}

function dateText(value?: string | null) {
  if (!value) {
    return "-";
  }
  return value.replace("T", " ").slice(0, 16);
}

function scoreText(value?: number | null) {
  if (value === null || value === undefined) {
    return "0";
  }
  return Number(value).toFixed(2).replace(/\.00$/, "");
}

function pad2(value: number) {
  return String(value).padStart(2, "0");
}

function nowDateTimeInput() {
  const date = new Date();
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}T${pad2(date.getHours())}:${pad2(date.getMinutes())}`;
}

function toDateTimeInput(value?: string | null) {
  if (!value) {
    return nowDateTimeInput();
  }
  return value.replace(" ", "T").slice(0, 16);
}

function toApiDateTime(value: string) {
  return value && value.length === 16 ? `${value}:00` : value;
}

export function DisciplinePage({ token, profile }: Props) {
  const [classOptions, setClassOptions] = useState<ClassOption[]>([]);
  const [studentOptions, setStudentOptions] = useState<StudentOption[]>([]);
  const [selectedClassCode, setSelectedClassCode] = useState("");
  const [selectedStudentId, setSelectedStudentId] = useState("");
  const [level, setLevel] = useState<DisciplineLevel>("NORMAL");
  const [content, setContent] = useState("");
  const [deductScore, setDeductScore] = useState("2");
  const [occurredAt, setOccurredAt] = useState(nowDateTimeInput);
  const [editingRecordId, setEditingRecordId] = useState<number | null>(null);
  const [overview, setOverview] = useState<DisciplineOverview | null>(null);
  const [loading, setLoading] = useState(false);
  const [reloading, setReloading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState("");
  const canManage = hasFeature(profile, "DISCIPLINE_MANAGE");
  const canSwitchClass = profile?.role === "ADMIN" || profile?.role === "DIRECTOR";
  const effectiveClassCode = profile?.role === "TEACHER" ? profile.classCode || "" : selectedClassCode;

  useEffect(() => {
    if (!token || !canManage) {
      return;
    }
    apiFetch<ClassOption[]>("/users/classes", { token })
      .then((items) => {
        setClassOptions(items);
        if (profile?.role === "TEACHER") {
          setSelectedClassCode(profile.classCode || "");
        }
      })
      .catch((error) => {
        setClassOptions([]);
        setMessage(error instanceof Error ? error.message : "班级列表加载失败");
      });
  }, [token, canManage, profile?.role, profile?.classCode]);

  useEffect(() => {
    if (!token || !canManage) {
      return;
    }
    const params = new URLSearchParams();
    if (effectiveClassCode) {
      params.set("classCode", effectiveClassCode);
    }
    apiFetch<StudentOption[]>(`/users/students${params.toString() ? `?${params.toString()}` : ""}`, { token })
      .then(setStudentOptions)
      .catch((error) => {
        setStudentOptions([]);
        setMessage(error instanceof Error ? error.message : "学生列表加载失败");
      });
  }, [token, canManage, effectiveClassCode]);

  useEffect(() => {
    if (!token) {
      return;
    }
    void loadOverview();
  }, [token, effectiveClassCode]);

  const selectedClassLabel = profile?.role === "TEACHER"
    ? profile.className || profile.classCode || "当前老师班级"
    : selectedClassCode
      ? classLabel(classOptions.find((item) => item.classCode === selectedClassCode) ?? { id: 0, gradeName: "", classCode: selectedClassCode, className: selectedClassCode })
      : "全部班级";

  const filteredStudents = useMemo(() => (
    effectiveClassCode
      ? studentOptions.filter((student) => student.classCode === effectiveClassCode)
      : studentOptions
  ), [studentOptions, effectiveClassCode]);
  const messageTone = ["失败", "无权", "不存在", "错误", "请先", "请填写"].some((keyword) => message.includes(keyword))
    ? "warning"
    : "success";
  const canRetryMessage = ["加载", "请求失败", "网络"].some((keyword) => message.includes(keyword));

  async function loadOverview() {
    if (!token) {
      return;
    }
    setLoading(true);
    const params = new URLSearchParams();
    if (effectiveClassCode) {
      params.set("classCode", effectiveClassCode);
    }
    try {
      const result = await apiFetch<DisciplineOverview>(`/discipline/overview${params.toString() ? `?${params.toString()}` : ""}`, { token });
      setOverview(result);
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "违纪记录加载失败");
    } finally {
      setLoading(false);
    }
  }

  async function retryLoadPageData() {
    if (!token || reloading) {
      return;
    }
    setReloading(true);
    setMessage("正在重新加载违纪数据...");
    try {
      if (canManage) {
        const classes = await apiFetch<ClassOption[]>("/users/classes", { token });
        setClassOptions(classes);
        if (profile?.role === "TEACHER") {
          setSelectedClassCode(profile.classCode || "");
        }

        const params = new URLSearchParams();
        const classCode = profile?.role === "TEACHER" ? profile.classCode || "" : selectedClassCode;
        if (classCode) {
          params.set("classCode", classCode);
        }
        const students = await apiFetch<StudentOption[]>(`/users/students${params.toString() ? `?${params.toString()}` : ""}`, { token });
        setStudentOptions(students);
      }

      const overviewParams = new URLSearchParams();
      const overviewClassCode = profile?.role === "TEACHER" ? profile.classCode || "" : selectedClassCode;
      if (overviewClassCode) {
        overviewParams.set("classCode", overviewClassCode);
      }
      const result = await apiFetch<DisciplineOverview>(`/discipline/overview${overviewParams.toString() ? `?${overviewParams.toString()}` : ""}`, { token });
      setOverview(result);
      setMessage("违纪数据已刷新。");
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "违纪数据重新加载失败");
    } finally {
      setReloading(false);
    }
  }

  async function submitRecord() {
    if (!token || !selectedStudentId) {
      setMessage("请先选择违纪学生。");
      return;
    }
    if (!content.trim()) {
      setMessage("请填写具体违纪内容。");
      return;
    }
    setSaving(true);
    setMessage("");
    try {
      const payload = {
        studentId: Number(selectedStudentId),
        level,
        content: content.trim(),
        deductScore: Number(deductScore) || 0,
        occurredAt: toApiDateTime(occurredAt),
      };
      if (editingRecordId) {
        await apiPut<DisciplineRecord>(`/discipline/records/${editingRecordId}`, payload, token);
        setMessage("违纪记录已更新。");
      } else {
        await apiPost<DisciplineRecord>("/discipline/records", payload, token);
        setMessage("违纪记录已新增，相关学生和家长会在移动端通知中看到。");
      }
      resetEditor();
      await loadOverview();
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "保存违纪记录失败");
    } finally {
      setSaving(false);
    }
  }

  function onLevelChange(nextLevel: DisciplineLevel) {
    setLevel(nextLevel);
    const preset = LEVELS.find((item) => item.value === nextLevel);
    if (preset) {
      setDeductScore(String(preset.score));
    }
  }

  function editRecord(record: DisciplineRecord) {
    setEditingRecordId(record.id);
    setSelectedStudentId(String(record.studentId));
    setLevel(record.level);
    setDeductScore(scoreText(record.deductScore));
    setOccurredAt(toDateTimeInput(record.occurredAt));
    setContent(record.content);
    setMessage("");
  }

  function resetEditor() {
    setEditingRecordId(null);
    setSelectedStudentId("");
    setLevel("NORMAL");
    setDeductScore("2");
    setOccurredAt(nowDateTimeInput());
    setContent("");
  }

  async function deleteRecord(record: DisciplineRecord) {
    if (!token || !window.confirm(`确定删除 ${record.studentName} 的这条违纪记录吗？关联通知会一并删除。`)) {
      return;
    }
    try {
      await apiDelete<void>(`/discipline/records/${record.id}`, token);
      if (editingRecordId === record.id) {
        resetEditor();
      }
      setMessage("违纪记录已删除。");
      await loadOverview();
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "删除违纪记录失败");
    }
  }

  return (
    <div className="page-stack">
      <section className="glass section">
        <SectionTitle
          eyebrow="Discipline"
          title="违纪记录"
          description={`${selectedClassLabel} · ${loading ? "加载中…" : `共 ${overview?.records?.length ?? 0} 条记录`}`}
        />
        {message ? (
          <div className={`status-banner ${messageTone}`}>
            <span>{message}</span>
            {canRetryMessage ? (
              <button type="button" className="status-retry-button" onClick={() => void retryLoadPageData()} disabled={reloading || loading}>
                {reloading ? "重试中..." : "重试加载"}
              </button>
            ) : null}
          </div>
        ) : null}

        <div className="discipline-grid">
          {canManage ? (
            <div className="group-editor glass-subtle">
              {canSwitchClass ? (
                <label>
                  班级
                  <select value={selectedClassCode} onChange={(event) => setSelectedClassCode(event.target.value)}>
                    <option value="">全部班级</option>
                    {classOptions.map((item) => (
                      <option key={item.id} value={item.classCode}>{classLabel(item)}</option>
                    ))}
                  </select>
                </label>
              ) : null}
              <label>
                违纪人
                <select value={selectedStudentId} onChange={(event) => setSelectedStudentId(event.target.value)}>
                  <option value="">请选择学生</option>
                  {filteredStudents.map((student) => (
                    <option key={student.id ?? student.studentCode} value={student.id ?? ""}>
                      {student.studentName} / {student.className}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                违纪级别
                <select value={level} onChange={(event) => onLevelChange(event.target.value as DisciplineLevel)}>
                  {LEVELS.map((item) => (
                    <option value={item.value} key={item.value}>{item.label}</option>
                  ))}
                </select>
              </label>
              <label>
                扣除分数
                <input type="number" min={0} step="0.5" value={deductScore} onChange={(event) => setDeductScore(event.target.value)} />
              </label>
              <label>
                发生时间
                <input type="datetime-local" value={occurredAt} onChange={(event) => setOccurredAt(event.target.value)} />
              </label>
              <label>
                具体违纪内容
                <textarea value={content} onChange={(event) => setContent(event.target.value)} placeholder="例如：晚自习讲话，提醒后仍未改正。" />
              </label>
              <button type="button" className="primary-action" onClick={submitRecord} disabled={saving}>
                {saving ? "保存中..." : editingRecordId ? "保存修改" : "新增违纪记录"}
              </button>
              {editingRecordId ? (
                <button type="button" className="ghost-action" onClick={resetEditor} disabled={saving}>
                  取消编辑
                </button>
              ) : null}
            </div>
          ) : null}

          <div className="discipline-ranking glass-subtle">
            <h3>违纪扣分排名</h3>
            {(overview?.rankings || []).length ? (overview?.rankings || []).map((item, index) => (
              <div className="rank-row" key={item.studentId}>
                <strong>{index + 1}</strong>
                <span>{item.studentName}</span>
                <small>{item.className} / {item.recordCount} 次</small>
                <em>{scoreText(item.totalDeductScore)} 分</em>
              </div>
            )) : (
              <div className="muted">当前筛选下还没有违纪扣分。</div>
            )}
          </div>
        </div>

        {(overview?.notifications || []).length ? (
          <div className="discipline-notices glass-subtle">
            <h3>最近通知</h3>
            {(overview?.notifications || []).slice(0, 5).map((notice) => (
              <article key={notice.id}>
                <strong>{notice.title}</strong>
                <span>{notice.message}</span>
                <small>{dateText(notice.createdAt)}</small>
              </article>
            ))}
          </div>
        ) : null}

        {(overview?.records || []).length ? (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>学生</th>
                  <th>班级</th>
                  <th>级别</th>
                  <th>扣分</th>
                  <th>内容</th>
                  <th>记录人</th>
                  <th>时间</th>
                  {canManage ? <th>操作</th> : null}
                </tr>
              </thead>
              <tbody>
                {(overview?.records || []).map((record) => (
                  <tr key={record.id}>
                    <td>{record.studentName}</td>
                    <td>{record.className}</td>
                    <td>{record.levelText}</td>
                    <td>{scoreText(record.deductScore)}</td>
                    <td>{record.content}</td>
                    <td>{record.recordedByName}</td>
                    <td>{dateText(record.occurredAt)}</td>
                    {canManage ? (
                      <td>
                        <div className="users-actions discipline-record-actions">
                          <button type="button" className="ghost-action" onClick={() => editRecord(record)}>编辑</button>
                          <button type="button" className="danger-action" onClick={() => void deleteRecord(record)}>删除</button>
                        </div>
                      </td>
                    ) : null}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <div className="glass-subtle empty-state">{loading ? <LoadingState label="违纪记录加载中" /> : "当前筛选条件下还没有违纪记录。"}</div>
        )}
      </section>
    </div>
  );
}
