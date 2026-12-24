import { useDeferredValue, useEffect, useMemo, useState } from "react";
import { SectionTitle } from "../components/SectionTitle";
import { LoadingState } from "../components/LoadingState";
import { apiDelete, apiFetch, apiGet, apiPost } from "../lib/api";
import type { StoredProfile } from "../lib/storage";

type Props = {
  token: string | null;
  profile: StoredProfile | null;
};

type GroupItem = {
  groupName: string;
  averageTotal: number;
  averageChinese: number;
  averageMath: number;
  averageEnglish: number;
  averagePhysics: number;
  averageChemistry: number;
  averageBiology: number;
  averageHistory: number;
  averagePolitics: number;
  averageGeography: number;
  rank: number;
  memberNames?: string[];
  strengthSubjects?: string[];
  weakSubjects?: string[];
  analysisSummary?: string;
};

type StudentOption = {
  id: number;
  studentCode: string;
  studentName: string;
  classCode: string;
  className: string;
};

type SelectedMember = {
  id: number;
  name: string;
};

type DisplayGroup = {
  name: string;
  total: number;
  chinese: number;
  math: number;
  english: number;
  physics: number;
  chemistry: number;
  biology: number;
  history: number;
  politics: number;
  geography: number;
  rank: number;
  memberNames: string[];
  strengthSubjects: string[];
  weakSubjects: string[];
  analysisSummary: string;
};

type ScoreItem = {
  examName: string;
};

type ClassOption = {
  id: number;
  gradeName: string;
  classCode: string;
  className: string;
};

type SortMetric = "total" | "chinese" | "math" | "english" | "physics" | "chemistry" | "biology" | "history" | "politics" | "geography";

const SORT_LABELS: Record<SortMetric, string> = {
  total: "总均分",
  chinese: "语文均分",
  math: "数学均分",
  english: "英语均分",
  physics: "物理均分",
  chemistry: "化学均分",
  biology: "生物均分",
  history: "历史均分",
  politics: "政治均分",
  geography: "地理均分",
};

function classLabel(item: ClassOption) {
  return `${item.className} (${item.classCode})`;
}

export function GroupsPage({ token, profile }: Props) {
  const [items, setItems] = useState<GroupItem[]>([]);
  const [students, setStudents] = useState<StudentOption[]>([]);
  const [examOptions, setExamOptions] = useState<string[]>([]);
  const [selectedExam, setSelectedExam] = useState("");
  const [sortMetric, setSortMetric] = useState<SortMetric>("total");
  const [selectedGroup, setSelectedGroup] = useState("");
  const [editingGroupName, setEditingGroupName] = useState("");
  const [selectedMembers, setSelectedMembers] = useState<SelectedMember[]>([]);
  const [memberQuery, setMemberQuery] = useState("");
  const [importText, setImportText] = useState("");
  const [classesLoaded, setClassesLoaded] = useState(false);
  const [firstClassCode, setFirstClassCode] = useState("");
  const [firstGrade, setFirstGrade] = useState("高二");
  const [importPending, setImportPending] = useState(false);
  const [importMessage, setImportMessage] = useState("");
  const [groupLoaded, setGroupLoaded] = useState(false);
  const [classOptions, setClassOptions] = useState<ClassOption[]>([]);
  const [selectedClassCode, setSelectedClassCode] = useState("");
  const firstClass = profile?.role === "ADMIN" && classesLoaded && classOptions.length === 0;
  const deferredMemberQuery = useDeferredValue(memberQuery);
  const canSwitchClass = profile?.role === "ADMIN" || profile?.role === "DIRECTOR";
  const effectiveClassCode = profile?.role === "TEACHER"
    ? profile.classCode ?? ""
    : selectedClassCode;
  const importClassCode = firstClass ? firstClassCode.trim() : effectiveClassCode;
  const effectiveClassName = profile?.role === "TEACHER"
    ? (profile.className ?? profile.classCode ?? "")
    : (classOptions.find((item) => item.classCode === effectiveClassCode)?.className ?? effectiveClassCode);

  useEffect(() => {
    setClassesLoaded(false);
    if (!token || !profile || (profile.role !== "ADMIN" && profile.role !== "DIRECTOR" && profile.role !== "TEACHER")) {
      setClassOptions([]);
      setSelectedClassCode("");
      return;
    }

    let cancelled = false;
    apiFetch<ClassOption[]>("/users/classes", { token })
      .then((result) => {
        if (cancelled) {
          return;
        }
        setClassOptions(result);
        setClassesLoaded(true);
        if (profile.role === "TEACHER") {
          setSelectedClassCode(profile.classCode ?? "");
          return;
        }
        setSelectedClassCode((current) => {
          if (current && result.some((item) => item.classCode === current)) {
            return current;
          }
          return result[0]?.classCode ?? "";
        });
      })
      .catch(() => {
        if (cancelled) {
          return;
        }
        setClassOptions([]);
        if (profile.role === "TEACHER") {
          setSelectedClassCode(profile.classCode ?? "");
        } else {
          setSelectedClassCode("");
        }
      });

    return () => {
      cancelled = true;
    };
  }, [token, profile]);

  useEffect(() => {
    if (!token || !effectiveClassCode) {
      setExamOptions([]);
      setSelectedExam("");
      setStudents([]);
      setItems([]);
      setGroupLoaded(true);
      return;
    }

    let cancelled = false;
    setGroupLoaded(false);

    Promise.all([
      apiFetch<ScoreItem[]>(`/grades/scores?classCode=${encodeURIComponent(effectiveClassCode)}`, { token }),
      apiGet<StudentOption[]>(`/users/students?classCode=${encodeURIComponent(effectiveClassCode)}`, token),
    ])
      .then(([scores, studentList]) => {
        if (cancelled) {
          return;
        }
        const exams = Array.from(new Set(scores.map((item) => item.examName))).sort((left, right) =>
          right.localeCompare(left, "zh-CN")
        );
        setExamOptions(exams);
        setSelectedExam((current) => (current && exams.includes(current) ? current : exams[0] ?? ""));
        setStudents(studentList);
      })
      .catch(() => {
        if (cancelled) {
          return;
        }
        setExamOptions([]);
        setSelectedExam("");
        setStudents([]);
        setItems([]);
      })
      .finally(() => {
        if (!cancelled) {
          setGroupLoaded(true);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [token, effectiveClassCode]);

  useEffect(() => {
    if (!token || !selectedExam || !effectiveClassCode) {
      setItems([]);
      return;
    }
    let cancelled = false;
    setGroupLoaded(false);
    apiGet<{ groups: GroupItem[] }>(
      `/group-analysis?classCode=${encodeURIComponent(effectiveClassCode)}&examName=${encodeURIComponent(selectedExam)}`,
      token
    )
      .then((result) => {
        if (!cancelled) {
          setItems(result.groups);
        }
      })
      .catch(() => {
        if (!cancelled) {
          setItems([]);
        }
      })
      .finally(() => {
        if (!cancelled) {
          setGroupLoaded(true);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [token, selectedExam, effectiveClassCode]);

  useEffect(() => {
    if (!items.length) {
      setSelectedGroup("");
      setEditingGroupName("");
      setSelectedMembers([]);
      return;
    }
    if (!items.some((item) => item.groupName === selectedGroup)) {
      setSelectedGroup(items[0].groupName);
    }
  }, [items, selectedGroup]);

  const data = useMemo<DisplayGroup[]>(
    () => items.map((item) => ({
      name: item.groupName,
      total: item.averageTotal,
      chinese: item.averageChinese,
      math: item.averageMath,
      english: item.averageEnglish,
      physics: item.averagePhysics,
      chemistry: item.averageChemistry,
      biology: item.averageBiology,
      history: item.averageHistory,
      politics: item.averagePolitics,
      geography: item.averageGeography,
      rank: item.rank,
      memberNames: item.memberNames ?? [],
      strengthSubjects: item.strengthSubjects ?? [],
      weakSubjects: item.weakSubjects ?? [],
      analysisSummary: item.analysisSummary ?? "",
    })),
    [items]
  );

  const sortedData = useMemo(
    () => [...data]
      .sort((left, right) => {
        const leftValue = left[sortMetric];
        const rightValue = right[sortMetric];
        if (leftValue === rightValue) {
          return left.rank - right.rank;
        }
        return rightValue - leftValue;
      })
      .map((item, index) => ({
        ...item,
        displayRank: index + 1,
      })),
    [data, sortMetric]
  );

  const studentOptions = useMemo(() => {
    const deduped = new Map<string, StudentOption>();
    for (const student of students) {
      const key = `${student.classCode.trim()}|${student.studentName.trim()}`;
      const existing = deduped.get(key);
      if (!existing || student.id < existing.id) {
        deduped.set(key, student);
      }
    }
    return Array.from(deduped.values()).sort((left, right) => left.studentName.localeCompare(right.studentName, "zh-CN"));
  }, [students]);

  const filteredStudentOptions = useMemo(() => {
    const query = deferredMemberQuery.trim();
    if (!query) {
      return studentOptions;
    }
    return studentOptions.filter((student) => student.studentName.includes(query));
  }, [studentOptions, deferredMemberQuery]);

  useEffect(() => {
    const current = items.find((item) => item.groupName === selectedGroup);
    setEditingGroupName(current?.groupName ?? selectedGroup);
    setSelectedMembers(
      Array.from(new Set(current?.memberNames ?? []))
        .map((name) => studentOptions.find((student) => student.studentName === name))
        .filter((student): student is StudentOption => Boolean(student))
        .map((student) => ({ id: student.id, name: student.studentName }))
    );
    setMemberQuery("");
  }, [items, selectedGroup, studentOptions]);

  function toggleMember(student: StudentOption) {
    setSelectedMembers((current) => {
      const exists = current.some((item) => item.id === student.id);
      const next = exists
        ? current.filter((item) => item.id !== student.id)
        : [...current, { id: student.id, name: student.studentName }];
      return next.sort((left, right) => left.name.localeCompare(right.name, "zh-CN"));
    });
  }

  async function saveGroup() {
    if (!token || !selectedExam || !effectiveClassCode) {
      return;
    }
    const result = await apiPost<{ groups: GroupItem[] }>(
      `/group-analysis/groups?examName=${encodeURIComponent(selectedExam)}`,
      {
        classCode: effectiveClassCode,
        originalGroupName: items.find((item) => item.groupName === selectedGroup)?.groupName ?? "",
        groupName: editingGroupName,
        memberIds: selectedMembers.map((item) => item.id),
        memberNames: selectedMembers.map((item) => item.name),
      },
      token
    );
    setItems(result.groups);
    setSelectedGroup(editingGroupName);
  }

  async function importStudents() {
    if (!token || !importText.trim() || !importClassCode || importPending) return;
    if (firstClass && !/^[a-zA-Z0-9]{1,32}$/.test(importClassCode)) {
      setImportMessage("请填写由 1 至 32 位英文字母或数字组成的班级编码。");
      return;
    }
    setImportPending(true);
    setImportMessage("");
    try {
      const result = await apiPost<{ students: StudentOption[]; importedCount: number }>(
        "/users/students/import",
        {
          classCode: importClassCode,
          gradeName: firstClass ? firstGrade : (classOptions.find(item => item.classCode === importClassCode)?.gradeName || "高二"),
          className: firstClass ? importClassCode + "班" : (effectiveClassName || importClassCode),
          rosterText: importText,
        },
        token
      );
      setImportText("");
      setStudents(result.students);
      setImportMessage(`已导入 ${result.importedCount} 条记录。`);
      if (firstClass) {
        try {
          setClassOptions(await apiFetch<ClassOption[]>("/users/classes", { token }));
          setSelectedClassCode(importClassCode);
        } catch {
          setImportMessage("名单已导入，请刷新页面加载班级。");
        }
      }
    } catch (error) {
      setImportMessage(error instanceof Error ? error.message : "名单导入失败，请检查内容。");
    } finally {
      setImportPending(false);
    }
  }

  async function createGroup() {
    const name = window.prompt("输入新小组名称");
    if (!name || !token || !selectedExam || !effectiveClassCode) {
      return;
    }
    const result = await apiPost<{ groups: GroupItem[] }>(
      `/group-analysis/groups?examName=${encodeURIComponent(selectedExam)}`,
      {
        classCode: effectiveClassCode,
        originalGroupName: "",
        groupName: name,
        memberNames: [],
      },
      token
    );
    setItems(result.groups);
    setSelectedGroup(name);
  }

  async function deleteGroup() {
    if (!token || !selectedGroup || !selectedExam || !effectiveClassCode) {
      return;
    }
    const confirmed = window.confirm(`确认删除小组“${selectedGroup}”吗？`);
    if (!confirmed) {
      return;
    }
    const result = await apiDelete<{ groups: GroupItem[] }>(
      `/group-analysis/groups?classCode=${encodeURIComponent(effectiveClassCode)}&groupName=${encodeURIComponent(selectedGroup)}&examName=${encodeURIComponent(selectedExam)}`,
      token
    );
    setItems(result.groups);
    if (result.groups.length) {
      setSelectedGroup(result.groups[0].groupName);
    } else {
      setSelectedGroup("");
      setEditingGroupName("");
      setSelectedMembers([]);
    }
  }

  const selectedClassLabel = profile?.role === "TEACHER"
    ? (profile.className && profile.classCode ? `${profile.className} (${profile.classCode})` : "当前老师班级")
    : effectiveClassCode
      ? classLabel(classOptions.find((item) => item.classCode === effectiveClassCode) ?? {
          id: 0,
          gradeName: "",
          classCode: effectiveClassCode,
          className: effectiveClassCode,
        })
      : "请选择班级";

  return (
    <div className="page-stack">
      <section className="glass section">
        <SectionTitle
          eyebrow="Groups"
          title="小组分析"
          description={`${selectedClassLabel} · ${selectedExam || "暂无考试数据"}`}
        />
        <div className="group-editor glass-subtle">
          {firstClass ? (
            <>
              <label>年级
                <select value={firstGrade} disabled={importPending} onChange={event => setFirstGrade(event.target.value)}>
                  {["高一", "高二", "高三"].map(grade => <option key={grade}>{grade}</option>)}
                </select>
              </label>
              <label>首个班级编码
                <input value={firstClassCode} onChange={event => setFirstClassCode(event.target.value)}
                  disabled={importPending} maxLength={32} placeholder="例如 D01" />
              </label>
              <p className="muted">当前还没有班级。填写编码和下方名单后，可一起创建班级和学生档案。</p>
            </>
          ) : profile?.role === "ADMIN" || profile?.role === "DIRECTOR" || profile?.role === "TEACHER" ? (
            <label>
              按班级选择
              <select
                value={effectiveClassCode}
                onChange={(event) => setSelectedClassCode(event.target.value)}
                disabled={!canSwitchClass}
              >
                {profile?.role === "TEACHER" && profile.classCode && !classOptions.some((item) => item.classCode === profile.classCode) ? (
                  <option value={profile.classCode}>
                    {profile.className ? `${profile.className} (${profile.classCode})` : profile.classCode}
                  </option>
                ) : null}
                {classOptions.map((item) => (
                  <option key={item.id} value={item.classCode}>
                    {classLabel(item)}
                  </option>
                ))}
              </select>
            </label>
          ) : null}
          <div className="group-actions">
            <button type="button" onClick={createGroup} disabled={!selectedExam || !effectiveClassCode}>新增小组</button>
            <button type="button" onClick={deleteGroup} disabled={!selectedGroup}>删除当前小组</button>
          </div>
          <label>
            考试
            <select value={selectedExam} onChange={(event) => setSelectedExam(event.target.value)} disabled={!examOptions.length}>
              {examOptions.map((exam) => (
                <option key={exam} value={exam}>{exam}</option>
              ))}
            </select>
          </label>
          <label>
            小组名称
            <select value={selectedGroup} onChange={(event) => setSelectedGroup(event.target.value)} disabled={!data.length}>
              {data.map((group) => (
                <option key={group.name} value={group.name}>{group.name}</option>
              ))}
            </select>
          </label>
          <label>
            编辑名称
            <input value={editingGroupName} onChange={(event) => setEditingGroupName(event.target.value)} />
          </label>
          <label className="group-members">
            组员选择
            <div className="member-summary">
              已选 {selectedMembers.length} 人
              {selectedMembers.length ? `：${selectedMembers.map((item) => item.name).join("、")}` : "，点击下方姓名即可加入或移出小组"}
            </div>
            <div className="member-toolbar">
              <input
                type="search"
                value={memberQuery}
                onChange={(event) => setMemberQuery(event.target.value)}
                placeholder="搜索姓名，例如：示、示例乙"
              />
              <small>
                当前显示 {filteredStudentOptions.length} 人
                {memberQuery.trim() ? `，关键词：${memberQuery.trim()}` : ""}
              </small>
            </div>
            <div className="member-picker">
              {filteredStudentOptions.map((student) => {
                const checked = selectedMembers.some((item) => item.id === student.id);
                return (
                  <label
                    key={student.id}
                    className={`member-chip ${checked ? "active" : ""}`}
                  >
                    <input
                      type="checkbox"
                      checked={checked}
                      onChange={() => toggleMember(student)}
                    />
                    <span>{student.studentName}</span>
                  </label>
                );
              })}
              {!filteredStudentOptions.length ? (
                <div className="member-empty">没有匹配的学生姓名，换个关键词试试。</div>
              ) : null}
            </div>
          </label>
          <button type="button" onClick={saveGroup} disabled={!selectedExam || !effectiveClassCode}>保存小组并自动对比成绩</button>
        </div>
        <div className="group-editor glass-subtle">
          <label className="group-members">
            班级名单一次导入
            <textarea
              value={importText}
              onChange={(event) => setImportText(event.target.value)}
              placeholder={"建议每行填写学号和姓名，例如\nDEMO01 示例甲\nDEMO02 示例乙"}
            />
          </label>
          <button type="button" onClick={importStudents} disabled={!importClassCode || !importText.trim() || importPending}>
            {importPending ? "正在导入…" : firstClass ? "创建班级并导入名单" : "导入班级学生名单"}
          </button>
          {importMessage && <p role="status">{importMessage}</p>}
        </div>
        {data.length ? (
          <div className="group-sorter glass-subtle">
            <label>
              小组结果排序
              <select value={sortMetric} onChange={(event) => setSortMetric(event.target.value as SortMetric)}>
                {Object.entries(SORT_LABELS).map(([value, label]) => (
                  <option key={value} value={value}>{label}</option>
                ))}
              </select>
            </label>
            <small>当前按 {SORT_LABELS[sortMetric]} 从高到低排序，卡片名次会同步重算。</small>
          </div>
        ) : null}
        {!groupLoaded ? (
          <div className="glass-subtle empty-state"><LoadingState label="小组分析加载中" /></div>
        ) : null}
        {sortedData.length ? (
          <div className="metric-grid">
            {sortedData.map((group) => (
              <article className="metric-item glass-subtle" key={group.name}>
                <span>#{group.displayRank} {group.name}</span>
                <strong>{group.total}</strong>
                <small>
                  语文 {group.chinese} / 数学 {group.math} / 英语 {group.english}
                </small>
                <small>
                  物理 {group.physics} / 化学 {group.chemistry} / 生物 {group.biology}
                  {group.memberNames.length ? ` / 成员：${group.memberNames.join("、")}` : ""}
                </small>
                <small>
                  历史 {group.history} / 政治 {group.politics} / 地理 {group.geography}
                </small>
                {sortMetric !== "total" ? (
                  <small>总均分原始名次 #{group.rank} / 当前按 {SORT_LABELS[sortMetric]} 排名</small>
                ) : null}
                <small>
                  强势科目：{group.strengthSubjects.length ? group.strengthSubjects.join("、") : "待分析"} / 弱势科目：{group.weakSubjects.length ? group.weakSubjects.join("、") : "待分析"}
                </small>
                <small>{group.analysisSummary || "切换考试后会自动复用已保存的小组成员。"}</small>
              </article>
            ))}
          </div>
        ) : groupLoaded ? (
          <div className="glass-subtle empty-state">当前班级这场考试还没有小组，先新增一个小组再保存成员。</div>
        ) : null}
      </section>
    </div>
  );
}
