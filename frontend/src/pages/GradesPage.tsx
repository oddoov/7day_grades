import { useDeferredValue, useEffect, useMemo, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import { Link } from "react-router-dom";
import { ChartNoAxesCombined, ChevronDown, Download, TrendingUp, X } from "lucide-react";
import { SectionTitle } from "../components/SectionTitle";
import { LoadingState } from "../components/LoadingState";
import { ScoreRadarChart, type ScoreRadarSubject } from "../components/ScoreRadarChart";
import { apiDelete, apiDownload, apiFetch, apiPost } from "../lib/api";
import type { StoredProfile } from "../lib/storage";
import { hasFeature } from "../lib/permissions";

type Props = {
  token: string | null;
  profile: StoredProfile | null;
};

type SubjectKey = "total" | "chinese" | "math" | "english" | "physics" | "chemistry" | "biology" | "history" | "politics" | "geography";

type ScoreItem = {
  examId: number;
  examName: string;
  classCode?: string;
  className: string;
  studentCode: string;
  studentName: string;
  chinese?: number | null;
  math?: number | null;
  english?: number | null;
  physics?: number | null;
  chemistry?: number | null;
  biology?: number | null;
  history?: number | null;
  politics?: number | null;
  geography?: number | null;
  total?: number | null;
  classRank?: number | null;
  gradeRank?: number | null;
};

type ScoreRow = ScoreItem & {
  rowKey: string;
  mergedCodes: string[];
};

type SubjectRankRow = ScoreRow & {
  rank: number;
  scoreValue: number;
  scoreText: string;
};

type ClassOption = {
  id: number;
  gradeName: string;
  classCode: string;
  className: string;
};

type ExportOptions = {
  selectedSubjects: SubjectKey[];
  includeTotalScore: boolean;
  includeTotalClassRank: boolean;
  includeTotalGradeRank: boolean;
  includeSubjectScores: boolean;
  includeSubjectClassRanks: boolean;
  includeSubjectGradeRanks: boolean;
};

type ExportMetricKey = Exclude<keyof ExportOptions, "selectedSubjects">;
type NotificationScope = "PARENTS" | "STUDENTS" | "ALL";

type PublishGradeNotificationResponse = {
  message: string;
  notificationCount: number;
  skippedScoreCount: number;
  candidateScoreCount: number;
  templateConfigured: boolean;
  operationLogId?: number | null;
};

type ExamPublicationItem = {
  examId: number;
  examName: string;
  examDate?: string | null;
  gradeName?: string | null;
  published: boolean;
  publishedAt?: string | null;
  publishedByName?: string | null;
};

const SUBJECT_OPTIONS: Array<{ value: SubjectKey; label: string }> = [
  { value: "total", label: "总分" },
  { value: "chinese", label: "语文" },
  { value: "math", label: "数学" },
  { value: "english", label: "英语" },
  { value: "physics", label: "物理" },
  { value: "chemistry", label: "化学" },
  { value: "biology", label: "生物" },
  { value: "history", label: "历史" },
  { value: "politics", label: "政治" },
  { value: "geography", label: "地理" },
];

const SCORE_SUBJECT_OPTIONS: Array<{ value: Exclude<SubjectKey, "total">; label: string }> = SUBJECT_OPTIONS.filter(
  (subject): subject is { value: Exclude<SubjectKey, "total">; label: string } => subject.value !== "total"
);
const SUBJECT_MAX_SCORES: Record<Exclude<SubjectKey, "total">, number> = {
  chinese: 150,
  math: 150,
  english: 150,
  physics: 100,
  chemistry: 100,
  biology: 100,
  history: 100,
  politics: 100,
  geography: 100,
};
const DEFAULT_EXPORT_OPTIONS: ExportOptions = {
  selectedSubjects: SCORE_SUBJECT_OPTIONS.map((subject) => subject.value),
  includeTotalScore: true,
  includeTotalClassRank: true,
  includeTotalGradeRank: true,
  includeSubjectScores: true,
  includeSubjectClassRanks: true,
  includeSubjectGradeRanks: true,
};

const EXPORT_TOTAL_OPTIONS: Array<{ key: ExportMetricKey; label: string }> = [
  { key: "includeTotalScore", label: "总分" },
  { key: "includeTotalClassRank", label: "总分班排" },
  { key: "includeTotalGradeRank", label: "总分年排" },
];

const EXPORT_SUBJECT_METRIC_OPTIONS: Array<{ key: ExportMetricKey; label: string }> = [
  { key: "includeSubjectScores", label: "单科分数" },
  { key: "includeSubjectClassRanks", label: "单科班排" },
  { key: "includeSubjectGradeRanks", label: "单科年排" },
];

function displayValue(value?: number | null) {
  return value === null || value === undefined ? "-" : value;
}

function filledFieldCount(row: ScoreItem) {
  return [
    row.studentName,
    row.className,
    row.studentCode,
    row.total,
    row.classRank,
    row.gradeRank,
    row.chinese,
    row.math,
    row.english,
    row.physics,
    row.chemistry,
    row.biology,
    row.history,
    row.politics,
    row.geography,
  ].filter((value) => value !== null && value !== undefined && value !== "").length;
}

function chooseBetterScore(left: ScoreItem, right: ScoreItem) {
  const leftFilled = filledFieldCount(left);
  const rightFilled = filledFieldCount(right);
  if (leftFilled !== rightFilled) {
    return leftFilled > rightFilled ? left : right;
  }

  const leftClassRank = Number(left.classRank ?? Number.MAX_SAFE_INTEGER);
  const rightClassRank = Number(right.classRank ?? Number.MAX_SAFE_INTEGER);
  if (leftClassRank !== rightClassRank) {
    return leftClassRank < rightClassRank ? left : right;
  }

  const leftTotal = Number(left.total ?? 0);
  const rightTotal = Number(right.total ?? 0);
  if (leftTotal !== rightTotal) {
    return leftTotal > rightTotal ? left : right;
  }

  return left.studentCode.localeCompare(right.studentCode, "zh-CN") <= 0 ? left : right;
}

function deduplicateScores(rows: ScoreItem[]) {
  const grouped = new Map<string, ScoreItem[]>();

  rows.forEach((row) => {
    const key = row.studentCode.trim() || row.studentName.trim();
    if (!key) {
      return;
    }
    const current = grouped.get(key) ?? [];
    current.push(row);
    grouped.set(key, current);
  });

  const mergedCount = Array.from(grouped.values()).reduce(
    (count, records) => count + Math.max(records.length - 1, 0),
    0
  );

  const deduplicatedRows: ScoreRow[] = Array.from(grouped.entries())
    .map(([studentKey, records]) => {
      const winner = records.reduce((best, current) => chooseBetterScore(current, best));
      const mergedCodes = Array.from(
        new Set(records.map((record) => record.studentCode).filter(Boolean))
      ).sort((left, right) => left.localeCompare(right, "zh-CN"));

      return {
        ...winner,
        rowKey: `${winner.examName.trim()}::${studentKey.trim()}`,
        mergedCodes,
      };
    })
    .sort((left, right) => {
      const leftClassRank = Number(left.classRank ?? Number.MAX_SAFE_INTEGER);
      const rightClassRank = Number(right.classRank ?? Number.MAX_SAFE_INTEGER);
      if (leftClassRank !== rightClassRank) {
        return leftClassRank - rightClassRank;
      }
      const leftGradeRank = Number(left.gradeRank ?? Number.MAX_SAFE_INTEGER);
      const rightGradeRank = Number(right.gradeRank ?? Number.MAX_SAFE_INTEGER);
      if (leftGradeRank !== rightGradeRank) {
        return leftGradeRank - rightGradeRank;
      }
      return left.studentCode.localeCompare(right.studentCode, "zh-CN");
    });

  return { rows: deduplicatedRows, mergedCount };
}

function buildScoresPath(profile: StoredProfile | null, examName?: string, selectedClassCode?: string, examId?: number) {
  const params = new URLSearchParams();
  if (profile?.role === "TEACHER" && profile.classCode) {
    params.set("classCode", profile.classCode);
  } else if ((profile?.role === "ADMIN" || profile?.role === "DIRECTOR") && selectedClassCode) {
    params.set("classCode", selectedClassCode);
  }
  if (examName) {
    params.set("examName", examName);
  }
  if (examId) params.set("examId", String(examId));
  return `/grades/scores${params.toString() ? `?${params.toString()}` : ""}`;
}

function classLabel(item: ClassOption) {
  return `${item.className} (${item.classCode})`;
}

function subjectValue(row: ScoreRow, subject: SubjectKey) {
  return displayValue(row[subject]);
}

function buildRadarSubjects(row: ScoreRow | null): ScoreRadarSubject[] {
  return SCORE_SUBJECT_OPTIONS.map((subject) => ({
    key: subject.value,
    label: subject.label,
    score: row?.[subject.value],
    maxScore: SUBJECT_MAX_SCORES[subject.value],
  }));
}

function numericScore(value?: number | null) {
  return value === null || value === undefined || !Number.isFinite(Number(value)) ? null : Number(value);
}

function normalizeRankSearch(value?: string | null) {
  return String(value ?? "")
    .trim()
    .replace(/\s+/g, "")
    .toLowerCase();
}

function buildSubjectRankRows(rows: ScoreRow[], subject: SubjectKey): SubjectRankRow[] {
  let previousScore: number | null = null;
  let rank = 0;
  return rows
    .map((row) => {
      const scoreValue = numericScore(row[subject]);
      return scoreValue === null ? null : {
        ...row,
        rank: 0,
        scoreValue,
        scoreText: String(displayValue(scoreValue)),
      };
    })
    .filter((row): row is SubjectRankRow => row !== null)
    .sort((left, right) => {
      if (left.scoreValue !== right.scoreValue) {
        return right.scoreValue - left.scoreValue;
      }
      return `${left.studentName}${left.studentCode}`.localeCompare(`${right.studentName}${right.studentCode}`, "zh-CN");
    })
    .map((row, index) => {
      if (previousScore === null || row.scoreValue !== previousScore) {
        rank = index + 1;
        previousScore = row.scoreValue;
      }
      return { ...row, rank };
    });
}

function buildRankLookup(rows: ScoreRow[], subject: SubjectKey) {
  const lookup = new Map<string, number>();
  let previousScore: number | null = null;
  let rank = 0;
  rows
    .map((row) => {
      const scoreValue = numericScore(row[subject]);
      return scoreValue === null ? null : { row, scoreValue };
    })
    .filter((item): item is { row: ScoreRow; scoreValue: number } => item !== null)
    .sort((left, right) => {
      if (left.scoreValue !== right.scoreValue) {
        return right.scoreValue - left.scoreValue;
      }
      return `${left.row.studentName}${left.row.studentCode}`.localeCompare(`${right.row.studentName}${right.row.studentCode}`, "zh-CN");
    })
    .forEach((item, index) => {
      if (previousScore === null || item.scoreValue !== previousScore) {
        rank = index + 1;
        previousScore = item.scoreValue;
      }
      lookup.set(item.row.rowKey, rank);
    });
  return lookup;
}

function classRankKey(row: ScoreRow) {
  return normalizeClassText(row.classCode) || normalizeClassText(row.className) || row.className || "UNKNOWN";
}

function buildClassRankLookup(rows: ScoreRow[], subject: SubjectKey) {
  const lookup = new Map<string, number>();
  const grouped = new Map<string, ScoreRow[]>();
  rows.forEach((row) => {
    const key = classRankKey(row);
    grouped.set(key, [...(grouped.get(key) ?? []), row]);
  });
  grouped.forEach((classRows) => {
    buildRankLookup(classRows, subject).forEach((rank, rowKey) => lookup.set(rowKey, rank));
  });
  return lookup;
}

function compareTotalDesc(left: ScoreRow, right: ScoreRow) {
  const leftTotal = numericScore(left.total);
  const rightTotal = numericScore(right.total);
  if (leftTotal !== null && rightTotal !== null && leftTotal !== rightTotal) {
    return rightTotal - leftTotal;
  }
  if (leftTotal !== null && rightTotal === null) {
    return -1;
  }
  if (leftTotal === null && rightTotal !== null) {
    return 1;
  }
  const leftGradeRank = Number(left.gradeRank ?? Number.MAX_SAFE_INTEGER);
  const rightGradeRank = Number(right.gradeRank ?? Number.MAX_SAFE_INTEGER);
  if (leftGradeRank !== rightGradeRank) {
    return leftGradeRank - rightGradeRank;
  }
  const leftClassRank = Number(left.classRank ?? Number.MAX_SAFE_INTEGER);
  const rightClassRank = Number(right.classRank ?? Number.MAX_SAFE_INTEGER);
  if (leftClassRank !== rightClassRank) {
    return leftClassRank - rightClassRank;
  }
  return `${left.studentName}${left.studentCode}`.localeCompare(`${right.studentName}${right.studentCode}`, "zh-CN");
}

function excelCell(value: string | number | null | undefined) {
  return String(value === null || value === undefined || value === "" ? "-" : value)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function safeFileName(value: string) {
  return value
    .trim()
    .replace(/[\\/:*?"<>|]/g, "_")
    .replace(/\s+/g, "_")
    .slice(0, 120) || "成绩排名表";
}

function downloadExcelTable(fileName: string, headers: string[], bodyRows: Array<Array<string | number | null | undefined>>) {
  const headerHtml = headers.map((header) => `<th>${excelCell(header)}</th>`).join("");
  const rowsHtml = bodyRows
    .map((row) => `<tr>${row.map((cell) => `<td>${excelCell(cell)}</td>`).join("")}</tr>`)
    .join("");
  const html = `<!doctype html>
<html xmlns:o="urn:schemas-microsoft-com:office:office" xmlns:x="urn:schemas-microsoft-com:office:excel">
<head>
  <meta charset="UTF-8">
  <style>
    @page {
      size: A4 landscape;
      margin: 10mm 8mm;
    }
    body {
      font-family: "Microsoft YaHei", "PingFang SC", Arial, sans-serif;
      font-size: 10pt;
      color: #111827;
      background:
        repeating-linear-gradient(-28deg, transparent 0 120px, rgba(39, 127, 143, 0.08) 120px 122px, transparent 122px 240px),
        url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='360' height='220' viewBox='0 0 360 220'><text x='180' y='112' text-anchor='middle' font-size='28' font-family='Microsoft YaHei,Arial' fill='rgba(20,45,60,0.12)' transform='rotate(-25 180 112)'>7DG成绩分析中心</text></svg>");
    }
    table {
      width: 100%;
      border-collapse: collapse;
      table-layout: fixed;
      mso-page-orientation: landscape;
      background: rgba(255, 255, 255, 0.74);
    }
    th,
    td {
      border: 1px solid #9ca3af;
      padding: 4px 5px;
      text-align: center;
      vertical-align: middle;
      mso-number-format: "\\@";
      word-break: break-all;
    }
    th {
      background: #e8f0f5;
      font-weight: 700;
    }
    td:nth-child(1),
    td:nth-child(3),
    td:nth-child(4) {
      text-align: left;
    }
  </style>
  <!--[if gte mso 9]>
  <xml>
    <x:ExcelWorkbook>
      <x:ExcelWorksheets>
        <x:ExcelWorksheet>
          <x:Name>成绩排名表</x:Name>
          <x:WorksheetOptions>
            <x:PageSetup>
              <x:Layout x:Orientation="Landscape"/>
              <x:PaperSizeIndex>9</x:PaperSizeIndex>
            </x:PageSetup>
            <x:FitToPage/>
            <x:Print>
              <x:FitWidth>1</x:FitWidth>
              <x:FitHeight>0</x:FitHeight>
            </x:Print>
          </x:WorksheetOptions>
        </x:ExcelWorksheet>
      </x:ExcelWorksheets>
    </x:ExcelWorkbook>
  </xml>
  <![endif]-->
</head>
<body>
  <table border="1">
    <thead><tr>${headerHtml}</tr></thead>
    <tbody>${rowsHtml}</tbody>
  </table>
</body>
</html>`;
  const blob = new Blob(["\ufeff", html], { type: "application/vnd.ms-excel;charset=utf-8" });
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = `${safeFileName(fileName)}.xls`;
  document.body.appendChild(link);
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}

function rankRowMatches(row: SubjectRankRow, query: string) {
  const normalizedQuery = normalizeRankSearch(query);
  if (!normalizedQuery) {
    return false;
  }
  const exactValues = [
    row.studentName,
    row.studentCode,
    ...row.mergedCodes,
  ].map(normalizeRankSearch);
  if (exactValues.some((value) => value === normalizedQuery)) {
    return true;
  }
  return exactValues.some((value) => value.includes(normalizedQuery));
}

function normalizeClassText(value?: string | null) {
  return String(value ?? "")
    .trim()
    .replace(/班/g, "")
    .replace(/[^\p{Script=Han}A-Za-z0-9]/gu, "")
    .toUpperCase();
}

function scoreMatchesClass(row: ScoreItem, classCode: string) {
  if (!classCode) {
    return true;
  }
  const expected = normalizeClassText(classCode);
  return normalizeClassText(row.classCode) === expected || normalizeClassText(row.className) === expected;
}

function canPublishGradeNotifications(profile: StoredProfile | null) {
  if (!profile || (profile.role !== "ADMIN" && profile.role !== "DIRECTOR" && profile.role !== "TEACHER")) {
    return false;
  }
  return hasFeature(profile, "GRADE_NOTIFY");
}

function canViewGradePublications(profile: StoredProfile | null) {
  return Boolean(profile && ["ADMIN", "DIRECTOR", "TEACHER"].includes(profile.role));
}

function canPublishGrades(profile: StoredProfile | null) {
  if (!profile || !["ADMIN", "DIRECTOR", "TEACHER"].includes(profile.role)) {
    return false;
  }
  return profile.role === "ADMIN" || profile.featurePermissions?.includes("GRADE_PUBLISH") === true;
}

export function GradesPage({ token, profile }: Props) {
  const [classOptions, setClassOptions] = useState<ClassOption[]>([]);
  const [selectedClassCode, setSelectedClassCode] = useState("");
  const [examOptions, setExamOptions] = useState<Array<{ examId: number; examName: string }>>([]);
  const [selectedExamId, setSelectedExamId] = useState<number>(0);
  const selectedExam = examOptions.find(item => item.examId === selectedExamId)?.examName || "";
  const [rows, setRows] = useState<ScoreItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [reloadKey, setReloadKey] = useState(0);
  const [exporting, setExporting] = useState(false);
  const [exportMessage, setExportMessage] = useState("A4 横向 · 含水印 · 导出所选考试和班级的全部成绩，不受姓名搜索影响");
  const [exportOptions, setExportOptions] = useState<ExportOptions>(DEFAULT_EXPORT_OPTIONS);
  const [noticeScope, setNoticeScope] = useState<NotificationScope>("PARENTS");
  const [noticeNote, setNoticeNote] = useState("");
  const [noticePublishing, setNoticePublishing] = useState(false);
  const [noticeMessage, setNoticeMessage] = useState("发布后会写入站内成绩通知，并按微信订阅授权发送服务通知。");
  const [publicationItems, setPublicationItems] = useState<ExamPublicationItem[]>([]);
  const [publicationBusy, setPublicationBusy] = useState(false);
  const [publicationMessage, setPublicationMessage] = useState("发布后学生和家长才能看到本场成绩。");
  const [selectedSubject, setSelectedSubject] = useState<SubjectKey>("total");
  const [searchQuery, setSearchQuery] = useState("");
  const [rankSearchQuery, setRankSearchQuery] = useState("");
  const [rankFocusKey, setRankFocusKey] = useState("");
  const [rankFocusPulse, setRankFocusPulse] = useState(0);
  const [rankSearchMessage, setRankSearchMessage] = useState("");
  const [detailScore, setDetailScore] = useState<ScoreRow | null>(null);
  const rankRowRefs = useRef<Record<string, HTMLElement | null>>({});
  const rankDisclosureRef = useRef<HTMLDetailsElement | null>(null);
  const gradeActionBusyRef = useRef(false);
  const deferredSearchQuery = useDeferredValue(searchQuery);
  const effectiveClassCode = profile?.role === "TEACHER"
    ? profile.classCode ?? ""
    : selectedClassCode;
  const gradeActionBusy = exporting || noticePublishing || publicationBusy;

  useEffect(() => {
    if (!detailScore) {
      return;
    }

    const previousOverflow = document.body.style.overflow;
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        setDetailScore(null);
      }
    };

    document.body.style.overflow = "hidden";
    window.addEventListener("keydown", handleKeyDown);
    return () => {
      document.body.style.overflow = previousOverflow;
      window.removeEventListener("keydown", handleKeyDown);
    };
  }, [detailScore]);

  function isGradeActionBusy() {
    return gradeActionBusyRef.current || gradeActionBusy;
  }

  function reloadScores() {
    setReloadKey((current) => current + 1);
  }

  useEffect(() => {
    if (!token || (profile?.role !== "ADMIN" && profile?.role !== "DIRECTOR" && profile?.role !== "TEACHER")) {
      setClassOptions([]);
      setSelectedClassCode("");
      return;
    }

    let cancelled = false;
    apiFetch<ClassOption[]>("/users/classes", { token })
      .then((items) => {
        if (cancelled) {
          return;
        }
        setClassOptions(items);
        if (profile?.role === "TEACHER") {
          setSelectedClassCode(profile.classCode ?? "");
          return;
        }
        setSelectedClassCode((current) => (
          current && items.some((item) => item.classCode === current) ? current : ""
        ));
      })
      .catch(() => {
        if (cancelled) {
          return;
        }
        setClassOptions([]);
        if (profile?.role === "TEACHER") {
          setSelectedClassCode(profile.classCode ?? "");
        }
      });

    return () => {
      cancelled = true;
    };
  }, [token, profile?.role, profile?.classCode]);

  useEffect(() => {
    if (!token) {
      return;
    }

    let cancelled = false;
    setLoading(true);
    setLoadError("");
    apiFetch<ScoreItem[]>(buildScoresPath(profile, undefined, effectiveClassCode), { token })
      .then((items) => {
        if (cancelled) {
          return;
        }
        const exams = Array.from(new Map(items.map((item) => [item.examId, { examId: item.examId, examName: item.examName }])).values()).sort((left, right) =>
          right.examName.localeCompare(left.examName, "zh-CN") || right.examId - left.examId
        );
        setExamOptions(exams);
        setSelectedExamId(current => exams.some(item => item.examId === current) ? current : exams[0]?.examId || 0);
      })
      .catch((error) => {
        if (cancelled) {
          return;
        }
        setLoadError(error instanceof Error ? error.message : "考试列表加载失败，请稍后重试。");
        setExamOptions([]);
        setSelectedExamId(0);
        setRows([]);
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [token, profile?.role, profile?.classCode, effectiveClassCode, reloadKey]);

  useEffect(() => {
    if (!token || !selectedExam) {
      setRows([]);
      return;
    }

    let cancelled = false;
    setLoading(true);
    setLoadError("");
    setRows([]);
    setDetailScore(null);
    apiFetch<ScoreItem[]>(buildScoresPath(profile, selectedExam, effectiveClassCode, selectedExamId), { token })
      .then((items) => {
        if (!cancelled) {
          setRows(items);
        }
      })
      .catch((error) => {
        if (!cancelled) {
          setLoadError(error instanceof Error ? error.message : "成绩加载失败，请稍后重试。");
          setRows([]);
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [token, profile?.role, profile?.classCode, selectedExam, selectedExamId, effectiveClassCode, reloadKey]);

  useEffect(() => {
    if (!token || !canViewGradePublications(profile)) {
      setPublicationItems([]);
      return;
    }
    let cancelled = false;
    apiFetch<ExamPublicationItem[]>("/grades/publications", { token })
      .then((items) => {
        if (!cancelled) {
          setPublicationItems(items);
        }
      })
      .catch((error) => {
        if (!cancelled) {
          setPublicationItems([]);
          setPublicationMessage(error instanceof Error ? error.message : "成绩发布状态加载失败");
        }
      });
    return () => {
      cancelled = true;
    };
  }, [token, profile?.role, profile?.featurePermissions?.join(","), reloadKey]);

  const { rows: deduplicatedRows, mergedCount } = useMemo(() => deduplicateScores(rows), [rows]);

  const classRows = useMemo(() => (
    effectiveClassCode
      ? deduplicatedRows.filter((row) => scoreMatchesClass(row, effectiveClassCode))
      : deduplicatedRows
  ), [deduplicatedRows, effectiveClassCode]);

  const filteredRows = useMemo(() => {
    const keyword = deferredSearchQuery.trim();
    if (!keyword) {
      return classRows;
    }
    return classRows.filter((row) =>
      row.studentName.includes(keyword) ||
      row.studentCode.includes(keyword) ||
      row.mergedCodes.some((code) => code.includes(keyword))
    );
  }, [classRows, deferredSearchQuery]);

  const subjectRankRows = useMemo(
    () => buildSubjectRankRows(classRows, selectedSubject),
    [classRows, selectedSubject]
  );

  const selectedSubjectLabel =
    SUBJECT_OPTIONS.find((item) => item.value === selectedSubject)?.label ?? "总分";
  const selectedClassLabel = profile?.role === "TEACHER"
    ? (profile.className && profile.classCode ? `${profile.className} (${profile.classCode})` : "当前老师班级")
    : selectedClassCode
      ? classLabel(classOptions.find((item) => item.classCode === selectedClassCode) ?? {
          id: 0,
          gradeName: "",
          classCode: selectedClassCode,
          className: selectedClassCode,
        })
      : "全部班级";

  useEffect(() => {
    if (!rankFocusKey) {
      return;
    }
    const node = rankRowRefs.current[rankFocusKey];
    if (node) {
      const reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
      node.scrollIntoView({ behavior: reduced ? "instant" : "smooth", block: "center" });
    }
  }, [rankFocusKey, rankFocusPulse]);

  function jumpToSubjectRank(target?: { studentName?: string; studentCode?: string }) {
    const query = (target?.studentCode || target?.studentName || rankSearchQuery || searchQuery).trim();
    if (!query) {
      setRankSearchMessage("请输入姓名或本场考号后定位排名。");
      return;
    }
    const targetRow = subjectRankRows.find((row) => rankRowMatches(row, query));
    if (!targetRow) {
      setRankSearchMessage(`没有在${selectedSubjectLabel}排行榜中找到“${query}”。`);
      return;
    }
    setRankSearchQuery(query);
    setRankSearchMessage(`已定位：${targetRow.studentName} ${selectedSubjectLabel}第 ${targetRow.rank} 名，${targetRow.scoreText} 分。`);
    if (rankDisclosureRef.current) {
      rankDisclosureRef.current.open = true;
    }
    setRankFocusKey(targetRow.rowKey);
    setRankFocusPulse((current) => current + 1);
  }

  function toggleExportSubject(subject: SubjectKey) {
    setExportOptions((current) => {
      const selected = new Set(current.selectedSubjects);
      if (selected.has(subject)) {
        selected.delete(subject);
      } else {
        selected.add(subject);
      }
      return { ...current, selectedSubjects: Array.from(selected) };
    });
  }

  function setAllExportSubjects(selected: boolean) {
    setExportOptions((current) => ({
      ...current,
      selectedSubjects: selected ? SCORE_SUBJECT_OPTIONS.map((subject) => subject.value) : [],
    }));
  }

  function toggleExportMetric(key: ExportMetricKey) {
    setExportOptions((current) => ({
      ...current,
      [key]: !current[key],
    }));
  }

  async function exportRankTable() {
    if (isGradeActionBusy()) {
      setExportMessage("成绩相关操作正在进行中，请稍后再试。");
      return;
    }
    if (!selectedExam) {
      setExportMessage("请先选择要导出的考试。");
      return;
    }
    if (!rows.length) {
      setExportMessage("当前考试暂无可导出的成绩。");
      return;
    }

    gradeActionBusyRef.current = true;
    setExporting(true);
    setExportMessage("正在整理总分与单科排名...");
    try {
      let exportBaseRows = deduplicateScores(rows).rows;
      let usedFullGradeRows = false;
      if (token && (profile?.role === "ADMIN" || profile?.role === "DIRECTOR")) {
        try {
          const allExamRows = await apiFetch<ScoreItem[]>(buildScoresPath(profile, selectedExam, "", selectedExamId), { token });
          exportBaseRows = deduplicateScores(allExamRows).rows;
          usedFullGradeRows = true;
        } catch {
          usedFullGradeRows = false;
        }
      }

      const scopedRows = effectiveClassCode
        ? exportBaseRows.filter((row) => scoreMatchesClass(row, effectiveClassCode))
        : exportBaseRows;
      const exportRows = [...scopedRows].sort(compareTotalDesc);
      if (!exportRows.length) {
        setExportMessage("当前班级筛选下没有可导出的成绩。");
        return;
      }

      const subjects = SCORE_SUBJECT_OPTIONS.filter((subject) => exportOptions.selectedSubjects.includes(subject.value));
      const gradeRankLookups = new Map<SubjectKey, Map<string, number>>();
      const classRankLookups = new Map<SubjectKey, Map<string, number>>();
      (["total", ...subjects.map((subject) => subject.value)] as SubjectKey[]).forEach((subject) => {
        gradeRankLookups.set(subject, buildRankLookup(exportBaseRows, subject));
        classRankLookups.set(subject, buildClassRankLookup(exportBaseRows, subject));
      });

      const headers = [
        "姓名",
        "本场考号",
        "班级",
        "考试",
        ...(exportOptions.includeTotalScore ? ["总分"] : []),
        ...(exportOptions.includeTotalClassRank ? ["总分班级排名"] : []),
        ...(exportOptions.includeTotalGradeRank ? ["总分年级排名"] : []),
        ...subjects.flatMap((subject) => [
          ...(exportOptions.includeSubjectScores ? [`${subject.label}成绩`] : []),
          ...(exportOptions.includeSubjectClassRanks ? [`${subject.label}班级排名`] : []),
          ...(exportOptions.includeSubjectGradeRanks ? [`${subject.label}年级排名`] : []),
        ]),
      ];
      const bodyRows = exportRows.map((row) => [
        row.studentName,
        row.mergedCodes.length > 1 ? row.mergedCodes.join(" / ") : row.studentCode,
        row.className,
        row.examName,
        ...(exportOptions.includeTotalScore ? [displayValue(row.total)] : []),
        ...(exportOptions.includeTotalClassRank ? [row.classRank ?? classRankLookups.get("total")?.get(row.rowKey)] : []),
        ...(exportOptions.includeTotalGradeRank ? [row.gradeRank ?? gradeRankLookups.get("total")?.get(row.rowKey)] : []),
        ...subjects.flatMap((subject) => [
          ...(exportOptions.includeSubjectScores ? [displayValue(row[subject.value])] : []),
          ...(exportOptions.includeSubjectClassRanks ? [classRankLookups.get(subject.value)?.get(row.rowKey)] : []),
          ...(exportOptions.includeSubjectGradeRanks ? [gradeRankLookups.get(subject.value)?.get(row.rowKey)] : []),
        ]),
      ]);

      const title = `${selectedExam}_${selectedClassLabel}_成绩排名表`;
      const blob = await apiDownload("/grades/export", { title, headers, rows: bodyRows }, token);
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url; link.download = `${safeFileName(title)}.xlsx`; link.click();
      window.setTimeout(() => URL.revokeObjectURL(url), 30000);
      setExportMessage(`已导出 ${exportRows.length} 名学生、${headers.length} 列，A4 横向，已嵌入成绩单水印。${usedFullGradeRows ? "年级单科排名已按当前考试全量成绩计算。" : "单科年级排名按当前可访问成绩计算。"}`);
    } catch (error) {
      setExportMessage(error instanceof Error ? error.message : "导出失败，请稍后重试。");
    } finally {
      gradeActionBusyRef.current = false;
      setExporting(false);
    }
  }

  async function publishGradeNotification() {
    if (isGradeActionBusy()) {
      setNoticeMessage("成绩相关操作正在进行中，请稍后再试。");
      return;
    }
    if (!token) {
      setNoticeMessage("请先登录后再发布成绩通知。");
      return;
    }
    if (!selectedExam) {
      setNoticeMessage("请先选择要通知的考试。");
      return;
    }
    if (!rows.length) {
      setNoticeMessage("当前考试暂无可通知的成绩。");
      return;
    }
    const scopeLabel = noticeScope === "STUDENTS" ? "学生" : noticeScope === "ALL" ? "家长和学生" : "家长";
    const confirmed = window.confirm(`确认向${scopeLabel}发布「${selectedExam} / ${selectedClassLabel} / ${selectedSubjectLabel}」成绩通知吗？`);
    if (!confirmed) {
      setNoticeMessage("已取消发布成绩通知。");
      return;
    }

    gradeActionBusyRef.current = true;
    setNoticePublishing(true);
    setNoticeMessage("正在生成成绩通知...");
    try {
      const result = await apiPost<PublishGradeNotificationResponse>("/grades/notifications/publish", {
        examId: selectedExamId,
        examName: selectedExam,
        classCode: effectiveClassCode || null,
        subjectKey: selectedSubject,
        recipientScope: noticeScope,
        note: noticeNote.trim() || null,
      }, token);
      setNoticeMessage(
        `${result.message || "成绩通知已发布"}${result.templateConfigured ? "" : " 微信成绩模板未完整配置，站内通知已保留。"}${result.operationLogId ? ` 日志 #${result.operationLogId}` : ""}`
      );
    } catch (error) {
      setNoticeMessage(error instanceof Error ? error.message : "成绩通知发布失败");
    } finally {
      gradeActionBusyRef.current = false;
      setNoticePublishing(false);
    }
  }

  async function toggleGradePublication() {
    if (isGradeActionBusy()) {
      setPublicationMessage("成绩相关操作正在进行中，请稍后再试。");
      return;
    }
    if (!token || !canPublishGrades(profile)) {
      setPublicationMessage("成绩发布权限需要管理员授权。");
      return;
    }
    const publication = publicationItems.find((item) => item.examId === selectedExamId);
    if (!publication) {
      setPublicationMessage("当前考试没有可发布的成绩记录。");
      return;
    }
    const nextPublished = !publication.published;
    const confirmed = window.confirm(
      nextPublished
        ? `确认发布「${selectedExam}」整场考试（全部班级）的成绩吗？学生和家长仍仅能查看自己绑定学生的成绩。`
        : `确认撤回「${selectedExam}」整场考试成绩吗？学生和家长将无法继续查询，已发送的微信通知不能撤回。`
    );
    if (!confirmed) {
      return;
    }
    setPublicationBusy(true);
    gradeActionBusyRef.current = true;
    setPublicationMessage(nextPublished ? "正在发布成绩..." : "正在取消发布...");
    try {
      const items = nextPublished
        ? await apiPost<ExamPublicationItem[]>("/grades/publications", { examId: publication.examId }, token)
        : await apiDelete<ExamPublicationItem[]>(`/grades/publications/${publication.examId}`, token);
      setPublicationItems(items);
      setPublicationMessage(nextPublished ? "成绩已发布，学生和家长现在可以查看。" : "成绩已撤回。已发送的微信通知不受影响。");
    } catch (error) {
      setPublicationMessage(error instanceof Error ? error.message : "成绩发布操作失败");
    } finally {
      setPublicationBusy(false);
      gradeActionBusyRef.current = false;
    }
  }

  const selectedExportSubjectCount = exportOptions.selectedSubjects.length;
  const selectedPublication = publicationItems.find(item => item.examId === selectedExamId);
  const selectedExportMetricCount = [...EXPORT_TOTAL_OPTIONS, ...EXPORT_SUBJECT_METRIC_OPTIONS]
    .filter((option) => Boolean(exportOptions[option.key])).length;

  return (
    <div className="page-stack grade-workspace">
      <section className="glass section">
          <SectionTitle
            eyebrow="Grades"
            title="学生成绩与排名"
          description={loading ? "正在加载成绩…" : selectedExam ? `${selectedExam} · ${selectedClassLabel}` : "暂无考试数据"}
        />
        <div className="grade-analysis-links">
          {["ADMIN", "DIRECTOR", "TEACHER"].includes(profile?.role || "") && hasFeature(profile, "GROUP_ANALYSIS") ? <Link to="/class-comparison"><ChartNoAxesCombined size={16} />班级对比</Link> : null}
          <Link to="/student-progress"><TrendingUp size={16} />个人进退步分析</Link>
        </div>
        <div className="group-editor glass-subtle">
          <div className="exam-filters">
          {profile?.role === "ADMIN" || profile?.role === "DIRECTOR" || profile?.role === "TEACHER" ? (
            <label>
              按班级筛选
              <select
                value={effectiveClassCode}
                onChange={(event) => setSelectedClassCode(event.target.value)}
                disabled={profile?.role === "TEACHER"}
              >
                {profile?.role === "ADMIN" || profile?.role === "DIRECTOR" ? <option value="">全部班级</option> : null}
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
          <label>
            按考试筛选
            <select value={selectedExamId} onChange={(event) => setSelectedExamId(Number(event.target.value))}>
              {examOptions.map((exam) => (
                <option key={exam.examId} value={exam.examId}>
                  {exam.examName}
                </option>
              ))}
            </select>
          </label>
          <label>
            查看科目
            <select value={selectedSubject} onChange={(event) => setSelectedSubject(event.target.value as SubjectKey)}>
              {SUBJECT_OPTIONS.map((subject) => (
                <option key={subject.value} value={subject.value}>
                  {subject.label}
                </option>
              ))}
            </select>
          </label>
          <label>
            学生
            <div className="search-row">
              <input
                value={searchQuery}
                aria-label="搜索学生成绩"
                onChange={(event) => setSearchQuery(event.target.value)}
                placeholder="姓名或本场考号"
              />
              <button
                type="button"
                className="search-clear-button"
                onClick={() => setSearchQuery("")}
                title="清空搜索"
                aria-label="清空搜索"
                disabled={!searchQuery.trim()}
              >
                <X size={16} />
              </button>
            </div>
          </label>
          </div>
          {canPublishGradeNotifications(profile) ? (
            <details className="grades-collapse grade-notice-panel">
              <summary className="grades-collapse-summary">
                <span>
                  <strong>发布成绩通知</strong>
                  <small>{selectedExam || "请选择考试"} / {selectedClassLabel} / {selectedSubjectLabel}</small>
                </span>
                <ChevronDown size={18} aria-hidden="true" />
              </summary>
              <div className="grades-collapse-body">
                <div className="grade-notice-head">
                  <div>
                    <strong>通知对象与备注</strong>
                    <small>确认内容后再发布给家长或学生。</small>
                  </div>
                  <button
                    type="button"
                    className="ghost-action"
                    onClick={() => void publishGradeNotification()}
                    disabled={gradeActionBusy || loading || !selectedExam || !rows.length || !selectedPublication?.published}
                  >
                    {noticePublishing ? <LoadingState label="发布中" compact /> : "通知家长"}
                  </button>
                </div>
                <div className="grade-notice-grid">
                  <label>
                    通知对象
                    <select value={noticeScope} onChange={(event) => setNoticeScope(event.target.value as NotificationScope)}>
                      <option value="PARENTS">家长</option>
                      <option value="STUDENTS">学生</option>
                      <option value="ALL">家长和学生</option>
                    </select>
                  </label>
                  <label>
                    备注
                    <input
                      value={noticeNote}
                      onChange={(event) => setNoticeNote(event.target.value)}
                      placeholder="例如：请关注本次薄弱科目"
                      maxLength={120}
                    />
                  </label>
                </div>
                <small className="grade-notice-message">{selectedPublication?.published ? noticeMessage : "请先发布本场成绩，再发送成绩通知。"}</small>
              </div>
            </details>
          ) : null}
          {canViewGradePublications(profile) ? (
            <details className="grades-collapse grade-publication-panel">
              <summary className="grades-collapse-summary">
                <span>
                  <strong>成绩可见发布</strong>
                  <small>
                    {selectedExam || "请选择考试"} / {selectedPublication ? selectedPublication.published ? "已发布" : "未发布" : "状态待加载"}
                  </small>
                </span>
                <ChevronDown size={18} aria-hidden="true" />
              </summary>
              <div className="grades-collapse-body">
                <div className="grade-notice-head">
                  <div>
                    <strong>控制学生与家长的成绩可见性</strong>
                    <small>{selectedPublication?.published ? `${selectedPublication.publishedByName || "管理员"} · ${selectedPublication.publishedAt?.replace("T", " ") || ""}` : "发布范围：本场考试的全部班级。需管理员授权。"}</small>
                  </div>
                  {canPublishGrades(profile) ? (
                    <button
                      type="button"
                      className="ghost-action"
                      onClick={() => void toggleGradePublication()}
                      disabled={gradeActionBusy || loading || !selectedExam || !rows.length || !selectedPublication}
                    >
                      {publicationBusy ? <LoadingState label="处理中" compact /> : selectedPublication?.published ? "撤回成绩" : "发布成绩"}
                    </button>
                  ) : <small className="grade-notice-message">当前账号没有发布授权，请联系管理员。</small>}
                </div>
                <small className="grade-notice-message">{publicationMessage}</small>
              </div>
            </details>
          ) : null}
          <details className="grades-collapse export-options-panel">
            <summary className="grades-collapse-summary">
              <span>
                <strong>导出内容</strong>
                <small>已选 {selectedExportSubjectCount} 个科目 / {selectedExportMetricCount} 组指标</small>
              </span>
              <ChevronDown size={18} aria-hidden="true" />
            </summary>
            <div className="grades-collapse-body">
              <div className="export-options-head">
                <div>
                  <strong>导出内容</strong>
                  <small>固定包含姓名、本场考号、班级和考试；下面选择总分、科目、分数和排名列。</small>
                </div>
                <div className="export-option-actions">
                  <button type="button" className="ghost-action" onClick={() => setAllExportSubjects(true)}>全选科目</button>
                  <button type="button" className="ghost-action" onClick={() => setAllExportSubjects(false)}>清空科目</button>
                </div>
              </div>
              <div className="export-option-group">
                <span>总分列</span>
                <div className="export-option-grid compact">
                  {EXPORT_TOTAL_OPTIONS.map((option) => (
                    <label className="export-check" key={option.key}>
                      <input
                        type="checkbox"
                        checked={Boolean(exportOptions[option.key])}
                        onChange={() => toggleExportMetric(option.key)}
                      />
                      <span>{option.label}</span>
                    </label>
                  ))}
                </div>
              </div>
              <div className="export-option-group">
                <span>单科元素</span>
                <div className="export-option-grid compact">
                  {EXPORT_SUBJECT_METRIC_OPTIONS.map((option) => (
                    <label className="export-check" key={option.key}>
                      <input
                        type="checkbox"
                        checked={Boolean(exportOptions[option.key])}
                        onChange={() => toggleExportMetric(option.key)}
                      />
                      <span>{option.label}</span>
                    </label>
                  ))}
                </div>
              </div>
              <div className="export-option-group">
                <span>导出科目</span>
                <div className="export-option-grid">
                  {SCORE_SUBJECT_OPTIONS.map((subject) => (
                    <label className="export-check" key={subject.value}>
                      <input
                        type="checkbox"
                        checked={exportOptions.selectedSubjects.includes(subject.value)}
                        onChange={() => toggleExportSubject(subject.value)}
                      />
                      <span>{subject.label}</span>
                    </label>
                  ))}
                </div>
              </div>
            </div>
          </details>
          <div className="export-row">
            <button
              type="button"
              className="ghost-action"
              onClick={() => void exportRankTable()}
              disabled={gradeActionBusy || loading || !selectedExam || !rows.length}
            >
              {exporting ? <LoadingState label="生成表格中" compact /> : <><Download size={16} />导出排名表</>}
            </button>
            <small>{exportMessage}</small>
          </div>
          <small className="search-summary">
            {searchQuery.trim() ? `匹配 ${filteredRows.length} 人 · ` : ""}本场共 {deduplicatedRows.length} 名学生
          </small>
          {mergedCount > 0 && <small className="grades-note">已按本场考号合并 {mergedCount} 条重复记录，优先保留字段更完整、排名更优的成绩。</small>}
          {loadError ? (
            <div className="status-banner warning compact">
              <span>{loadError}</span>
              <button type="button" className="status-retry-button" onClick={reloadScores} disabled={loading}>
                {loading ? "重试中" : "重试加载"}
              </button>
            </div>
          ) : null}
        </div>
        {subjectRankRows.length ? (
          <details ref={rankDisclosureRef} className="subject-rank-panel glass-subtle grades-collapse">
            <summary className="subject-rank-head grades-collapse-summary">
              <span>
                <strong>{selectedSubjectLabel}排行榜</strong>
                <small>{selectedExam || "当前考试"} / {selectedClassLabel} / 有效成绩 {subjectRankRows.length} 人</small>
              </span>
              <ChevronDown size={18} aria-hidden="true" />
            </summary>
            <div className="grades-collapse-body">
              <div className="subject-rank-locator">
                <input
                  value={rankSearchQuery}
                  aria-label="定位学生排名"
                  onChange={(event) => setRankSearchQuery(event.target.value)}
                  onKeyDown={(event) => {
                    if (event.key === "Enter") {
                      jumpToSubjectRank();
                    }
                  }}
                  placeholder="输入姓名或本场考号定位"
                />
                <button type="button" className="search-clear-button" onClick={() => jumpToSubjectRank()}>
                  定位
                </button>
              </div>
              <div className="subject-rank-meta">
                {rankSearchMessage}
              </div>
              <div className="subject-rank-list" aria-label={`${selectedSubjectLabel}排行榜`}>
                {subjectRankRows.map((score) => (
                  <article
                    className={`subject-rank-row ${rankFocusKey === score.rowKey ? "is-focused" : ""}`}
                    key={`${score.rowKey}-${rankFocusKey === score.rowKey ? rankFocusPulse : 0}`}
                    ref={(node) => {
                      rankRowRefs.current[score.rowKey] = node;
                    }}
                  >
                    <div className="subject-rank-no">#{score.rank}</div>
                    <div className="subject-rank-main">
                      <strong>{score.studentName}</strong>
                      <span>{score.className} / 本场考号 {score.mergedCodes.length > 1 ? score.mergedCodes.join(" / ") : score.studentCode}</span>
                    </div>
                    <div className="subject-rank-score">
                      <strong>{score.scoreText}</strong>
                      <span>{selectedSubjectLabel}</span>
                    </div>
                    <button
                      type="button"
                      className="ghost-action"
                      onClick={() => jumpToSubjectRank({ studentName: score.studentName, studentCode: score.studentCode })}
                    >
                      定位
                    </button>
                  </article>
                ))}
              </div>
            </div>
          </details>
        ) : selectedExam ? (
          <div className="glass-subtle empty-state">{selectedSubjectLabel}暂无可排名成绩。</div>
        ) : null}
        {filteredRows.length ? (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>学生</th>
                  <th>本场考号</th>
                  <th>班级</th>
                  <th>考试</th>
                  {selectedSubject !== "total" && <th>{selectedSubjectLabel}分数</th>}
                  <th>总分</th>
                  <th>班级排名</th>
                  <th>年级排名</th>
                  <th>明细</th>
                </tr>
              </thead>
              <tbody>
                {filteredRows.map((score) => (
                  <tr key={score.rowKey}>
                    <td>
                      <div className="student-cell">
                        <strong>{score.studentName}</strong>
                        {score.mergedCodes.length > 1 ? (
                          <small>已合并本场考号：{score.mergedCodes.join(" / ")}</small>
                        ) : null}
                      </div>
                    </td>
                    <td>{score.mergedCodes.length > 1 ? score.mergedCodes.join(" / ") : score.studentCode}</td>
                    <td>{score.className}</td>
                    <td>{score.examName}</td>
                    {selectedSubject !== "total" && <td>{subjectValue(score, selectedSubject)}</td>}
                    <td>{displayValue(score.total)}</td>
                    <td>{displayValue(score.classRank)}</td>
                    <td>{displayValue(score.gradeRank)}</td>
                    <td>
                      <button type="button" className="table-detail-trigger" onClick={() => setDetailScore(score)}>
                        查看单科
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <div className="glass-subtle empty-state">
            {loading
              ? <LoadingState label="成绩加载中" />
              : loadError
                ? "成绩加载失败，请点击上方“重试加载”。"
              : selectedExam
                ? "当前考试下没有匹配到对应姓名或考号。"
                : profile?.role === "STUDENT" || profile?.role === "PARENT" ? "暂无已发布成绩。" : "当前筛选条件下还没有成绩数据。"}
          </div>
        )}
        <AnimatePresence>
          {detailScore ? (
            <motion.div
              className="score-detail-backdrop"
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              transition={{ duration: 0.16 }}
              onMouseDown={() => setDetailScore(null)}
            >
              <motion.section
                className="score-detail-dialog"
                role="dialog"
                aria-modal="true"
                aria-labelledby="score-detail-title"
                initial={{ opacity: 0, y: 18, scale: 0.985 }}
                animate={{ opacity: 1, y: 0, scale: 1 }}
                exit={{ opacity: 0, y: 10, scale: 0.99 }}
                transition={{ duration: 0.2, ease: [0.22, 1, 0.36, 1] }}
                onMouseDown={(event) => event.stopPropagation()}
              >
                <header className="score-detail-head">
                  <div>
                    <span>{detailScore.examName} / {detailScore.className}</span>
                    <h3 id="score-detail-title">{detailScore.studentName}的单科成绩</h3>
                    <p>本场考号 {detailScore.mergedCodes.length > 1 ? detailScore.mergedCodes.join(" / ") : detailScore.studentCode}</p>
                  </div>
                  <button type="button" className="icon-button" onClick={() => setDetailScore(null)} title="关闭" aria-label="关闭单科成绩">
                    <X size={18} />
                  </button>
                </header>
                <div className="score-detail-summary">
                  <div><span>总分</span><strong>{displayValue(detailScore.total)}</strong></div>
                  <div><span>班级排名</span><strong>{displayValue(detailScore.classRank)}</strong></div>
                  <div><span>年级排名</span><strong>{displayValue(detailScore.gradeRank)}</strong></div>
                </div>
                <ScoreRadarChart subjects={buildRadarSubjects(detailScore)} />
                <div className="score-detail-subjects">
                  {SCORE_SUBJECT_OPTIONS.map((subject) => (
                    <div key={subject.value}>
                      <span>{subject.label}</span>
                      <strong>{displayValue(detailScore[subject.value])}</strong>
                    </div>
                  ))}
                </div>
              </motion.section>
            </motion.div>
          ) : null}
        </AnimatePresence>
      </section>
    </div>
  );
}
