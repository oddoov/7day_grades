const { request } = require("../../utils/request");

const SUBJECT_OPTIONS = [
  { key: "total", label: "总分" },
  { key: "chinese", label: "语文" },
  { key: "math", label: "数学" },
  { key: "english", label: "英语" },
  { key: "physics", label: "物理" },
  { key: "chemistry", label: "化学" },
  { key: "biology", label: "生物" },
  { key: "history", label: "历史" },
  { key: "politics", label: "政治" },
  { key: "geography", label: "地理" }
];
const SCORE_SUBJECT_OPTIONS = SUBJECT_OPTIONS.filter((item) => item.key !== "total");
const DEFAULT_EXPORT_OPTIONS = {
  includeTotalScore: true,
  includeTotalClassRank: true,
  includeTotalGradeRank: true,
  includeSubjectScores: true,
  includeSubjectClassRanks: true,
  includeSubjectGradeRanks: true
};
const EXPORT_METRIC_OPTIONS = [
  { key: "includeTotalScore", label: "总分" },
  { key: "includeTotalClassRank", label: "总分班排" },
  { key: "includeTotalGradeRank", label: "总分年排" },
  { key: "includeSubjectScores", label: "单科分数" },
  { key: "includeSubjectClassRanks", label: "单科班排" },
  { key: "includeSubjectGradeRanks", label: "单科年排" }
];
const NOTIFICATION_SCOPE_OPTIONS = [
  { key: "PARENTS", label: "家长" },
  { key: "STUDENTS", label: "学生" },
  { key: "ALL", label: "家长和学生" }
];
const QUESTION_SUBJECTS = ["语文", "数学", "英语", "物理", "化学", "生物", "政治", "历史", "地理"];
const SUBJECT_RANK_PAGE_SIZE = 20;
const SCORE_LIST_PAGE_SIZE = 20;

const DEFAULT_QUESTION_SCORE_FORM = {
  examName: "",
  studentName: "",
  examRuCode: "",
  examGuid: "",
  ruleGuid: "",
  orgCodesText: "",
  km: "语文",
  startTime: "2026-08-01",
  endTime: "2027-07-31",
  pageIndex: 1,
  pageSize: 100
};

function displayValue(value) {
  return value === null || value === undefined || value === "" ? "-" : value;
}

function buildExpandedMap(rows = []) {
  const map = {};
  rows.forEach((item) => {
    if (item.expanded) {
      map[item.rowKey] = true;
    }
  });
  return map;
}

function makeScoreKey(item = {}) {
  const examName = String(item.examName || "").trim();
  const studentCode = String(item.studentCode || "").trim();
  const studentName = String(item.studentName || "").trim();
  return `${examName}::${studentCode || studentName}`;
}

function filledFieldCount(item = {}) {
  return [
    item.studentName,
    item.className,
    item.studentCode,
    item.total,
    item.classRank,
    item.gradeRank,
    item.chinese,
    item.math,
    item.english,
    item.physics,
    item.chemistry,
    item.biology,
    item.history,
    item.politics,
    item.geography
  ].filter((value) => value !== null && value !== undefined && value !== "").length;
}

function chooseBetterScore(left, right) {
  const leftFilled = filledFieldCount(left);
  const rightFilled = filledFieldCount(right);
  if (leftFilled !== rightFilled) {
    return leftFilled > rightFilled ? left : right;
  }

  const leftClassRank = Number(left.classRank || Number.MAX_SAFE_INTEGER);
  const rightClassRank = Number(right.classRank || Number.MAX_SAFE_INTEGER);
  if (leftClassRank !== rightClassRank) {
    return leftClassRank < rightClassRank ? left : right;
  }

  const leftTotal = Number(left.total || 0);
  const rightTotal = Number(right.total || 0);
  if (leftTotal !== rightTotal) {
    return leftTotal > rightTotal ? left : right;
  }

  return String(left.studentCode || "").localeCompare(String(right.studentCode || ""), "zh-CN") <= 0
    ? left
    : right;
}

function deduplicateScores(scores = []) {
  const grouped = new Map();

  scores.forEach((item) => {
    const key = String(item.studentCode || "").trim() || String(item.studentName || "").trim();
    if (!key) {
      return;
    }
    const records = grouped.get(key) || [];
    records.push(item);
    grouped.set(key, records);
  });

  const mergedCount = Array.from(grouped.values()).reduce(
    (count, records) => count + Math.max(records.length - 1, 0),
    0
  );

  const rows = Array.from(grouped.entries())
    .map(([studentKey, records]) => {
      const winner = records.reduce((best, current) => chooseBetterScore(current, best));
      const mergedCodes = Array.from(new Set(records.map((record) => String(record.studentCode || "").trim()).filter(Boolean)))
        .sort((left, right) => left.localeCompare(right, "zh-CN"));
      return {
        ...winner,
        mergedCodes
      };
    })
    .sort((left, right) => {
      const leftClassRank = Number(left.classRank || Number.MAX_SAFE_INTEGER);
      const rightClassRank = Number(right.classRank || Number.MAX_SAFE_INTEGER);
      if (leftClassRank !== rightClassRank) {
        return leftClassRank - rightClassRank;
      }
      const leftGradeRank = Number(left.gradeRank || Number.MAX_SAFE_INTEGER);
      const rightGradeRank = Number(right.gradeRank || Number.MAX_SAFE_INTEGER);
      if (leftGradeRank !== rightGradeRank) {
        return leftGradeRank - rightGradeRank;
      }
      return String(left.studentCode || "").localeCompare(String(right.studentCode || ""), "zh-CN");
    });

  return { rows, mergedCount };
}

function buildScoresPath(profile = {}, examName = "", selectedClassCode = "", examId = 0) {
  const params = [];
  if (profile.role === "TEACHER" && profile.classCode) {
    params.push(`classCode=${encodeURIComponent(profile.classCode)}`);
  } else if ((profile.role === "ADMIN" || profile.role === "DIRECTOR") && selectedClassCode) {
    params.push(`classCode=${encodeURIComponent(selectedClassCode)}`);
  }
  if (examName) {
    params.push(`examName=${encodeURIComponent(examName)}`);
  }
  if (examId) params.push(`examId=${examId}`);
  return `/grades/scores${params.length ? `?${params.join("&")}` : ""}`;
}

function buildScoreRows(scores = [], expandedMap = {}, selectedSubjectKey = "total") {
  const { rows, mergedCount } = deduplicateScores(scores);
  return {
    rows: rows.map((item) => {
      const rowKey = makeScoreKey(item);
      return {
        ...item,
        rowKey,
        expanded: Boolean(expandedMap[rowKey]),
        mergedCodesDisplay: (item.mergedCodes || []).join(" / "),
        hasMergedCodes: Array.isArray(item.mergedCodes) && item.mergedCodes.length > 1,
        displayStudentCode: (item.mergedCodes || []).length > 1
          ? (item.mergedCodes || []).join(" / ")
          : String(item.studentCode || ""),
        subjectValueDisplay: displayValue(item[selectedSubjectKey]),
        totalDisplay: displayValue(item.total),
        classRankDisplay: displayValue(item.classRank),
        gradeRankDisplay: displayValue(item.gradeRank),
        chineseDisplay: displayValue(item.chinese),
        mathDisplay: displayValue(item.math),
        englishDisplay: displayValue(item.english),
        physicsDisplay: displayValue(item.physics),
        chemistryDisplay: displayValue(item.chemistry),
        biologyDisplay: displayValue(item.biology),
        historyDisplay: displayValue(item.history),
        politicsDisplay: displayValue(item.politics),
        geographyDisplay: displayValue(item.geography)
      };
    }),
    mergedCount
  };
}

function normalizeClassText(value = "") {
  return String(value || "")
    .trim()
    .replace(/班/g, "")
    .replace(/[^\u3400-\u9fa5A-Za-z0-9]/g, "")
    .toUpperCase();
}

function scoreMatchesClass(item = {}, classCode = "") {
  if (!classCode) {
    return true;
  }
  const expected = normalizeClassText(classCode);
  return normalizeClassText(item.classCode) === expected || normalizeClassText(item.className) === expected;
}

function filterScoreRows(rows = [], keyword = "") {
  const query = String(keyword || "").trim();
  if (!query) {
    return rows;
  }
  return rows.filter((item) => (
    String(item.studentName || "").includes(query) ||
    String(item.studentCode || "").includes(query) ||
    String(item.mergedCodesDisplay || "").includes(query)
  ));
}

function filterScoreRowsByClass(rows = [], classCode = "") {
  return rows.filter((item) => scoreMatchesClass(item, classCode));
}

function numericScore(value) {
  const score = Number(value);
  return value === null || value === undefined || value === "" || !Number.isFinite(score) ? null : score;
}

function normalizeRankSearch(value = "") {
  return String(value || "")
    .trim()
    .replace(/\s+/g, "")
    .toLowerCase();
}

function rankRowMatches(row = {}, query = "") {
  const normalizedQuery = normalizeRankSearch(query);
  if (!normalizedQuery) {
    return false;
  }
  const values = [
    row.studentName,
    row.studentCode,
    row.displayStudentCode,
    row.mergedCodesDisplay
  ].map(normalizeRankSearch);
  if (values.some((value) => value === normalizedQuery)) {
    return true;
  }
  return values.some((value) => value.includes(normalizedQuery));
}

function buildSubjectRankRows(rows = [], selectedSubjectKey = "total", focusedRowKey = "") {
  let previousScore = null;
  let rank = 0;
  return rows
    .map((item) => {
      const scoreValue = numericScore(item[selectedSubjectKey]);
      if (scoreValue === null) {
        return null;
      }
      return {
        ...item,
        scoreValue,
        subjectScoreDisplay: displayValue(scoreValue)
      };
    })
    .filter(Boolean)
    .sort((left, right) => {
      if (left.scoreValue !== right.scoreValue) {
        return right.scoreValue - left.scoreValue;
      }
      return `${left.studentName || ""}${left.studentCode || ""}`.localeCompare(`${right.studentName || ""}${right.studentCode || ""}`, "zh-CN");
    })
    .map((item, index) => {
      if (previousScore === null || item.scoreValue !== previousScore) {
        rank = index + 1;
        previousScore = item.scoreValue;
      }
      const focused = item.rowKey === focusedRowKey;
      return {
        ...item,
        rank,
        rankText: `#${rank}`,
        anchorId: `subjectRank${index}`,
        focused,
        focusClass: focused ? "is-focused" : ""
      };
    });
}

function buildPageState(rows = [], pageIndex = 1, pageSize = 20) {
  const total = rows.length;
  const totalPages = Math.max(1, Math.ceil(total / pageSize));
  const safePageIndex = Math.min(Math.max(Number(pageIndex) || 1, 1), totalPages);
  const start = (safePageIndex - 1) * pageSize;
  const end = Math.min(start + pageSize, total);
  return {
    rows: rows.slice(start, end),
    pageIndex: safePageIndex,
    totalPages,
    hasPrev: safePageIndex > 1,
    hasNext: safePageIndex < totalPages,
    pageText: `${safePageIndex}/${totalPages}`,
    rangeText: total ? `第 ${start + 1}-${end} 名 / 共 ${total} 人` : "暂无数据"
  };
}

function buildSubjectRankPageState(rows = [], pageIndex = 1, pageSize = SUBJECT_RANK_PAGE_SIZE) {
  const state = buildPageState(rows, pageIndex, pageSize);
  return {
    subjectRankVisibleRows: state.rows,
    subjectRankPageIndex: state.pageIndex,
    subjectRankTotalPages: state.totalPages,
    subjectRankHasPrev: state.hasPrev,
    subjectRankHasNext: state.hasNext,
    subjectRankPageText: state.pageText,
    subjectRankRangeText: state.rangeText
  };
}

function buildScoreListPageState(rows = [], pageIndex = 1, pageSize = SCORE_LIST_PAGE_SIZE) {
  const state = buildPageState(rows, pageIndex, pageSize);
  const total = rows.length;
  const start = total ? (state.pageIndex - 1) * pageSize + 1 : 0;
  const end = Math.min(state.pageIndex * pageSize, total);
  return {
    visibleScoreRows: state.rows,
    scoreListPageIndex: state.pageIndex,
    scoreListTotalPages: state.totalPages,
    scoreListHasPrev: state.hasPrev,
    scoreListHasNext: state.hasNext,
    scoreListPageText: state.pageText,
    scoreListRangeText: total ? `第 ${start}-${end} 位 / 共 ${total} 人` : "暂无数据"
  };
}

function buildRankLookup(rows = [], subjectKey = "total") {
  const lookup = new Map();
  let previousScore = null;
  let rank = 0;
  rows
    .map((item) => {
      const scoreValue = numericScore(item[subjectKey]);
      return scoreValue === null ? null : { item, scoreValue };
    })
    .filter(Boolean)
    .sort((left, right) => {
      if (left.scoreValue !== right.scoreValue) {
        return right.scoreValue - left.scoreValue;
      }
      return `${left.item.studentName || ""}${left.item.studentCode || ""}`.localeCompare(`${right.item.studentName || ""}${right.item.studentCode || ""}`, "zh-CN");
    })
    .forEach((entry, index) => {
      if (previousScore === null || entry.scoreValue !== previousScore) {
        rank = index + 1;
        previousScore = entry.scoreValue;
      }
      lookup.set(entry.item.rowKey, rank);
    });
  return lookup;
}

function classRankKey(item = {}) {
  return normalizeClassText(item.classCode) || normalizeClassText(item.className) || item.className || "UNKNOWN";
}

function buildClassRankLookup(rows = [], subjectKey = "total") {
  const lookup = new Map();
  const grouped = new Map();
  rows.forEach((item) => {
    const key = classRankKey(item);
    const list = grouped.get(key) || [];
    list.push(item);
    grouped.set(key, list);
  });
  grouped.forEach((classRows) => {
    buildRankLookup(classRows, subjectKey).forEach((rank, rowKey) => lookup.set(rowKey, rank));
  });
  return lookup;
}

function compareTotalDesc(left = {}, right = {}) {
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
  const leftGradeRank = Number(left.gradeRank || Number.MAX_SAFE_INTEGER);
  const rightGradeRank = Number(right.gradeRank || Number.MAX_SAFE_INTEGER);
  if (leftGradeRank !== rightGradeRank) {
    return leftGradeRank - rightGradeRank;
  }
  const leftClassRank = Number(left.classRank || Number.MAX_SAFE_INTEGER);
  const rightClassRank = Number(right.classRank || Number.MAX_SAFE_INTEGER);
  if (leftClassRank !== rightClassRank) {
    return leftClassRank - rightClassRank;
  }
  return `${left.studentName || ""}${left.studentCode || ""}`.localeCompare(`${right.studentName || ""}${right.studentCode || ""}`, "zh-CN");
}

function excelCell(value) {
  return String(value === null || value === undefined || value === "" ? "-" : value)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function safeFileName(value = "") {
  return String(value || "成绩排名表")
    .trim()
    .replace(/[\\/:*?"<>|]/g, "_")
    .replace(/\s+/g, "_")
    .slice(0, 80) || "成绩排名表";
}

function buildExcelHtml(headers = [], rows = []) {
  const headerHtml = headers.map((header) => `<th>${excelCell(header)}</th>`).join("");
  const rowsHtml = rows
    .map((row) => `<tr>${row.map((cell) => `<td>${excelCell(cell)}</td>`).join("")}</tr>`)
    .join("");
  return `<!doctype html>
<html xmlns:o="urn:schemas-microsoft-com:office:office" xmlns:x="urn:schemas-microsoft-com:office:excel">
<head>
  <meta charset="UTF-8">
  <style>
    @page { size: A4 landscape; margin: 10mm 8mm; }
    body {
      font-family: "Microsoft YaHei", Arial, sans-serif;
      font-size: 10pt;
      color: #111827;
      background:
        repeating-linear-gradient(-28deg, transparent 0 120px, rgba(39, 127, 143, 0.08) 120px 122px, transparent 122px 240px),
        url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='360' height='220' viewBox='0 0 360 220'><text x='180' y='112' text-anchor='middle' font-size='28' font-family='Microsoft YaHei,Arial' fill='rgba(20,45,60,0.12)' transform='rotate(-25 180 112)'>7DG成绩分析中心</text></svg>");
    }
    table { width: 100%; border-collapse: collapse; table-layout: fixed; mso-page-orientation: landscape; background: rgba(255, 255, 255, 0.74); }
    th, td { border: 1px solid #9ca3af; padding: 4px 5px; text-align: center; vertical-align: middle; mso-number-format: "\\@"; word-break: break-all; }
    th { background: #e8f0f5; font-weight: 700; }
    td:nth-child(1), td:nth-child(3), td:nth-child(4) { text-align: left; }
  </style>
  <!--[if gte mso 9]>
  <xml>
    <x:ExcelWorkbook>
      <x:ExcelWorksheets>
        <x:ExcelWorksheet>
          <x:Name>成绩排名表</x:Name>
          <x:WorksheetOptions>
            <x:PageSetup><x:Layout x:Orientation="Landscape"/><x:PaperSizeIndex>9</x:PaperSizeIndex></x:PageSetup>
            <x:FitToPage/>
            <x:Print><x:FitWidth>1</x:FitWidth><x:FitHeight>0</x:FitHeight></x:Print>
          </x:WorksheetOptions>
        </x:ExcelWorksheet>
      </x:ExcelWorksheets>
    </x:ExcelWorkbook>
  </xml>
  <![endif]-->
</head>
<body><table border="1"><thead><tr>${headerHtml}</tr></thead><tbody>${rowsHtml}</tbody></table></body>
</html>`;
}

function writeAndOpenExcel(fileName = "成绩排名表", html = "") {
  return new Promise((resolve, reject) => {
    const filePath = `${wx.env.USER_DATA_PATH}/${safeFileName(fileName)}.xls`;
    wx.getFileSystemManager().writeFile({
      filePath,
      data: `\ufeff${html}`,
      encoding: "utf8",
      success() {
        wx.openDocument({
          filePath,
          fileType: "xls",
          showMenu: true,
          success: resolve,
          fail: reject
        });
      },
      fail: reject
    });
  });
}

function buildExportSubjectOptions(selected = []) {
  const selectedSet = new Set(selected);
  return SCORE_SUBJECT_OPTIONS.map((item) => ({
    ...item,
    checked: selectedSet.has(item.key)
  }));
}

function buildExportMetricOptions(options = DEFAULT_EXPORT_OPTIONS) {
  return EXPORT_METRIC_OPTIONS.map((item) => ({
    ...item,
    checked: Boolean(options[item.key])
  }));
}

function buildSubjectRankSummary(rows = [], subjectLabel = "总分", selectedExam = "", selectedClassLabel = "") {
  if (!rows.length) {
    return `${subjectLabel}暂无可排名成绩。`;
  }
  return `${selectedExam || "当前考试"} / ${selectedClassLabel || "当前班级"} / ${subjectLabel}有效成绩 ${rows.length} 人`;
}

function buildSearchSummary(allRows = [], visibleRows = [], keyword = "", mergedCount = 0) {
  const query = String(keyword || "").trim();
  if (!allRows.length) {
    return "当前筛选条件下还没有成绩数据。";
  }
  if (query) {
    return `搜索命中 ${visibleRows.length} 人 / 本场去重后共 ${allRows.length} 人${mergedCount ? `，已合并 ${mergedCount} 条重复记录` : ""}`;
  }
  return mergedCount
    ? `当前考试共 ${allRows.length} 人，已按本场考号合并 ${mergedCount} 条重复记录。`
    : `当前考试共 ${allRows.length} 人，未发现重复本场考号记录。`;
}

function classLabel(item = {}) {
  const className = String(item.className || "").trim();
  const classCode = String(item.classCode || "").trim();
  if (className && classCode) {
    return `${className} (${classCode})`;
  }
  return className || classCode;
}

function canSwitchClass(profile = {}) {
  return profile.role === "ADMIN" || profile.role === "DIRECTOR";
}

const { hasFeature, refreshPermissions } = require("../../utils/permissions");

function canSyncScores(profile = {}) {
  return ["ADMIN", "DIRECTOR", "TEACHER"].includes(profile.role) && hasFeature(profile, "SCORE_SYNC");
}

function canQueryQuestionScores(profile = {}) {
  return ["ADMIN", "DIRECTOR", "TEACHER"].includes(profile.role) && hasFeature(profile, "QUESTION_SCORES");
}

function canPublishGradeNotifications(profile = {}) {
  const roleAllowed = profile.role === "ADMIN" || profile.role === "DIRECTOR" || profile.role === "TEACHER";
  if (!roleAllowed) {
    return false;
  }
  return hasFeature(profile, "GRADE_NOTIFY");
}

function canViewGradePublications(profile = {}) {
  return ["ADMIN", "DIRECTOR", "TEACHER"].includes(profile.role);
}

function canPublishGrades(profile = {}) {
  return ["ADMIN", "DIRECTOR", "TEACHER"].includes(profile.role) && hasFeature(profile, "GRADE_PUBLISH");
}

function canUseGroupAnalysis(profile = {}) {
  return ["ADMIN", "DIRECTOR", "TEACHER"].includes(profile.role) && hasFeature(profile, "GROUP_ANALYSIS");
}

function canUseAiAnalysis(profile = {}) {
  return ["ADMIN", "DIRECTOR", "TEACHER"].includes(profile.role) && hasFeature(profile, "AI_ANALYSIS");
}

function questionTaskBusy(data = {}) {
  return Boolean(data.queryingQuestionScores || data.queryingQuestionPapers || data.queryingWritingTrend);
}

function gradeActionBusy(data = {}) {
  return Boolean(data.exportingRankTable || data.noticePublishing || data.publicationBusy);
}

function splitOrgCodes(value = "") {
  return String(value || "")
    .split(/[,，\s]+/)
    .map((item) => item.trim())
    .filter(Boolean);
}

function buildQuestionScoreRequestData(profile = {}, form = {}, selectedClassCode = "", overrides = {}) {
  const merged = {
    ...form,
    ...overrides
  };
  const data = {
    examName: merged.examName,
    studentName: merged.studentName,
    examRuCode: merged.examRuCode,
    examGuid: merged.examGuid,
    ruleGuid: merged.ruleGuid,
    km: merged.km || "语文",
    startTime: merged.startTime,
    endTime: merged.endTime,
    pageIndex: merged.pageIndex,
    pageSize: merged.pageSize,
    classCode: profile.role === "TEACHER" ? (profile.classCode || "") : selectedClassCode
  };
  const orgCodes = splitOrgCodes(merged.orgCodesText);
  if (profile.role !== "TEACHER" && orgCodes.length) {
    data.orgCodes = orgCodes;
  }
  return data;
}

function formatQuestionCell(value) {
  if (value === null || value === undefined || value === "") {
    return "-";
  }
  if (Array.isArray(value)) {
    return value.map(formatQuestionCell).join(" / ");
  }
  if (typeof value === "object") {
    return JSON.stringify(value);
  }
  return String(value);
}

function formatDateTime(value) {
  if (!value) {
    return "-";
  }
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return String(value).replace("T", " ").slice(0, 19);
  }
  const pad = (number) => String(number).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function operationStatusLabel(status = "") {
  const normalized = String(status || "").toUpperCase();
  const labels = {
    RUNNING: "运行中",
    SUCCESS: "成功",
    FAILED: "失败",
    SKIPPED: "跳过"
  };
  return labels[normalized] || normalized || "未知";
}

function operationStatusClass(status = "") {
  const normalized = String(status || "").toUpperCase();
  if (normalized === "SUCCESS") {
    return "success";
  }
  if (normalized === "FAILED") {
    return "failed";
  }
  if (normalized === "SKIPPED") {
    return "skipped";
  }
  return "running";
}

function operationFeatureLabel(feature = "") {
  const normalized = String(feature || "").toUpperCase();
  if (normalized === "SEVEN_DAY_SYNC") {
    return "七天成绩同步";
  }
  if (normalized === "GRADE_NOTIFY") {
    return "成绩通知";
  }
  return feature || "系统操作";
}

function buildOperationLogRows(logs = [], activeLogId = null, loadingLogId = null) {
  return (logs || []).map((log) => {
    const operator = log.operatorDisplayName || log.operatorUsername || "未知用户";
    const duration = log.durationMs === null || log.durationMs === undefined ? "-" : `${log.durationMs}ms`;
    const summary = log.resultSummary || log.requestSummary || log.errorMessage || "暂无摘要";
    const isExpanded = activeLogId === log.id;
    return {
      ...log,
      statusText: operationStatusLabel(log.status),
      statusClass: operationStatusClass(log.status),
      featureText: operationFeatureLabel(log.feature),
      createdAtText: formatDateTime(log.createdAt),
      operatorText: operator,
      durationText: duration,
      summaryText: summary,
      actionText: log.action || "RUN",
      requestText: log.requestSummary || "",
      isExpanded,
      rawButtonText: loadingLogId === log.id ? "读取中..." : isExpanded ? "收起原始日志" : "原始日志"
    };
  });
}

function pickQuestionString(row = {}, fields = []) {
  for (const field of fields) {
    const value = row[field];
    if (value !== null && value !== undefined && value !== "") {
      return formatQuestionCell(value);
    }
  }
  return "";
}

function parseQuestionDetails(value) {
  const rawText = formatQuestionCell(value);
  if (!rawText || rawText === "-") {
    return [];
  }
  return rawText
    .split(/\s*\/\s*/)
    .map((item) => item.trim())
    .filter(Boolean)
    .map((item, index) => {
      try {
        const parsed = JSON.parse(item);
        return {
          id: `${index}`,
          no: index + 1,
          type: formatQuestionCell(parsed.QuestionType || parsed.questionType || `第 ${index + 1} 题`),
          score: formatQuestionCell(parsed.ScoreText || parsed.Score || parsed.score),
          fullScore: formatQuestionCell(parsed.FullScore || parsed.fullScore),
          answer: formatQuestionCell(parsed.Answer || parsed.answer)
        };
      } catch (error) {
        return {
          id: `${index}`,
          no: index + 1,
          type: `第 ${index + 1} 题`,
          score: item,
          fullScore: "-",
          answer: "-"
        };
      }
    });
}

function buildQuestionScoreRows(rows = []) {
  return rows.map((row, index) => {
    const studentName = pickQuestionString(row, ["StudentName", "studentName", "Name", "name"]) || `第 ${index + 1} 位学生`;
    const studentCode = pickQuestionString(row, ["StudentCode", "studentCode", "Code", "code"]);
    const className = pickQuestionString(row, ["ClassName", "className", "OrgName", "orgName"]);
    return {
      id: `${index}-${studentCode || studentName}`,
      studentName,
      studentCode,
      className,
      subtitle: [className, studentCode ? `本场考号 ${studentCode}` : ""].filter(Boolean).join(" / ") || "学生信息未返回",
      fullScore: pickQuestionString(row, ["FullScore", "fullScore", "TotalScore", "totalScore"]) || "-",
      objectiveScore: pickQuestionString(row, ["ObjectiveScore", "objectiveScore"]) || "-",
      subjectiveScore: pickQuestionString(row, ["SubjectiveScore", "subjectiveScore"]) || "-",
      questions: parseQuestionDetails(row.ThInfos || row.thInfos || row.QuestionInfos || row.questionInfos)
    };
  });
}

function buildQuestionRateAnalysis(rateAnalysis = {}) {
  const weakQuestions = (rateAnalysis.weakQuestions || []).map((item, index) => ({
    ...item,
    id: `${item.th || item.no || index}-${index}`,
    toneClass: `tone-${item.tone || "neutral"}`,
    questionText: `第 ${item.th || item.no || index + 1} 题`,
    targetRateText: `${displayValue(item.targetRate)}%`,
    targetAvgText: `${displayValue(item.targetAvg)}/${displayValue(item.fullScore)}`,
    schoolRateText: `${displayValue(item.schoolRate)}%`,
    gapText: item.rateGap === null || item.rateGap === undefined
      ? "-"
      : `${Number(item.rateGap) > 0 ? "+" : ""}${displayValue(item.rateGap)}%`
  }));
  return {
    ...rateAnalysis,
    weakQuestions,
    hasWeakQuestions: weakQuestions.length > 0,
    questionCountText: rateAnalysis.questionCount || (rateAnalysis.questions || []).length || 0
  };
}

function questionNumericScore(value) {
  const normalized = String(value || "").replace(/[^\d.-]/g, "");
  if (!normalized) {
    return null;
  }
  const score = Number(normalized);
  return Number.isFinite(score) ? score : null;
}

function choiceOutcomeLabel(outcome = "") {
  if (outcome === "right") {
    return "对";
  }
  if (outcome === "wrong") {
    return "错";
  }
  return "半对";
}

function isObjectiveQuestion(question = {}) {
  const text = normalizeWritingText(`${question.type || ""} ${question.answer || ""}`);
  const fullScore = questionNumericScore(question.fullScore);
  const score = questionNumericScore(question.score);
  if (score === null) {
    return false;
  }
  if (
    text.includes("选择") ||
    text.includes("单选") ||
    text.includes("多选") ||
    text.includes("客观") ||
    text.includes("objective") ||
    text.includes("choice")
  ) {
    return true;
  }
  if (
    text.includes("作文") ||
    text.includes("写作") ||
    text.includes("主观") ||
    text.includes("简答") ||
    text.includes("解答") ||
    text.includes("论述")
  ) {
    return false;
  }
  return fullScore !== null && fullScore > 0 && fullScore <= 6;
}

function questionOutcome(question = {}) {
  const score = questionNumericScore(question.score);
  const fullScore = questionNumericScore(question.fullScore);
  if (score === null) {
    return "";
  }
  if (fullScore !== null && fullScore > 0 && score >= fullScore - 0.0001) {
    return "right";
  }
  if (score <= 0.0001) {
    return "wrong";
  }
  return "partial";
}

function buildChoicePattern(row = {}) {
  return (row.questions || [])
    .map((question, index) => {
      if (!isObjectiveQuestion(question)) {
        return null;
      }
      const outcome = questionOutcome(question);
      if (!outcome) {
        return null;
      }
      return {
        index,
        label: `第 ${index + 1} 题`,
        outcome
      };
    })
    .filter(Boolean);
}

function summarizeQuestionChips(chips = [], limit = 18) {
  if (chips.length <= limit) {
    return chips;
  }
  return chips.slice(0, limit).concat(`另 ${chips.length - limit} 题`);
}

function choiceRowMeta(row = {}) {
  return [row.className, row.studentCode ? `本场考号 ${row.studentCode}` : ""].filter(Boolean).join(" / ") || "学生信息未返回";
}

function buildChoiceDuplicateAnalysis(rows = []) {
  if (!rows.length) {
    return null;
  }
  const minQuestionCount = 8;
  const patterns = rows
    .map((row) => ({ row, pattern: buildChoicePattern(row) }))
    .filter((item) => item.pattern.length > 0);
  const questionCount = patterns.reduce((count, item) => Math.max(count, item.pattern.length), 0);
  const hasEnoughQuestions = questionCount >= minQuestionCount && patterns.length >= 2;

  if (!hasEnoughQuestions) {
    return {
      hasEnoughQuestions,
      studentCount: patterns.length,
      questionCount,
      minQuestionCount,
      pairs: [],
      summary: `当前仅识别到 ${questionCount} 道选择/客观题，至少需要 ${minQuestionCount} 道才做查重。`
    };
  }

  const pairs = [];
  for (let leftIndex = 0; leftIndex < patterns.length; leftIndex += 1) {
    for (let rightIndex = leftIndex + 1; rightIndex < patterns.length; rightIndex += 1) {
      const left = patterns[leftIndex];
      const right = patterns[rightIndex];
      const rightMap = new Map(right.pattern.map((item) => [item.index, item.outcome]));
      const sameQuestionChips = [];
      const differentQuestionChips = [];
      let comparableCount = 0;
      let sameCount = 0;
      let sameNonRightCount = 0;

      left.pattern.forEach((item) => {
        const rightOutcome = rightMap.get(item.index);
        if (!rightOutcome) {
          return;
        }
        comparableCount += 1;
        if (rightOutcome === item.outcome) {
          sameCount += 1;
          if (item.outcome !== "right") {
            sameNonRightCount += 1;
          }
          sameQuestionChips.push(`${item.label}${choiceOutcomeLabel(item.outcome)}`);
        } else {
          differentQuestionChips.push(`${item.label}：${choiceOutcomeLabel(item.outcome)} / ${choiceOutcomeLabel(rightOutcome)}`);
        }
      });

      if (comparableCount < minQuestionCount || sameNonRightCount < 2) {
        continue;
      }

      const similarity = sameCount / comparableCount;
      let risk = "";
      if (similarity === 1) {
        risk = "critical";
      } else if (similarity >= 0.95 && comparableCount >= 10) {
        risk = "high";
      } else if (similarity >= 0.9 && comparableCount >= 10) {
        risk = "watch";
      }
      if (!risk) {
        continue;
      }

      const riskLabel = risk === "critical" ? "重大风险" : risk === "high" ? "高风险" : "关注";
      pairs.push({
        id: `${left.row.id}-${right.row.id}`,
        risk,
        riskLabel,
        toneClass: `risk-${risk}`,
        leftName: left.row.studentName,
        rightName: right.row.studentName,
        leftMeta: choiceRowMeta(left.row),
        rightMeta: choiceRowMeta(right.row),
        similarityText: `${Math.round(similarity * 1000) / 10}%`,
        comparableCount,
        sameCount,
        sameNonRightCount,
        sameQuestionChips: summarizeQuestionChips(sameQuestionChips),
        differentQuestionChips: differentQuestionChips.length ? summarizeQuestionChips(differentQuestionChips, 10) : ["完全一样"]
      });
    }
  }

  const riskWeight = { critical: 3, high: 2, watch: 1 };
  const sortedPairs = pairs
    .sort((left, right) => {
      if (riskWeight[left.risk] !== riskWeight[right.risk]) {
        return riskWeight[right.risk] - riskWeight[left.risk];
      }
      const similarityGap = Number.parseFloat(right.similarityText) - Number.parseFloat(left.similarityText);
      return similarityGap || right.sameNonRightCount - left.sameNonRightCount;
    })
    .slice(0, 30);

  return {
    hasEnoughQuestions,
    studentCount: patterns.length,
    questionCount,
    minQuestionCount,
    pairs: sortedPairs,
    summary: sortedPairs.length
      ? `发现 ${sortedPairs.length} 组选择题对错高度相似组合，建议结合座位、答题卡和监考记录复核。`
      : `已比较 ${patterns.length} 名学生、${questionCount} 道选择/客观题，暂未发现高相似风险。`
  };
}

function choiceDuplicateExportHeaders() {
  return [
    "考试",
    "科目",
    "风险等级",
    "学生A",
    "学生A信息",
    "学生B",
    "学生B信息",
    "相似度",
    "同对错题数",
    "同错/半对题数",
    "高风险可疑题目",
    "不同小题"
  ];
}

function choiceDuplicateExportRows(pairs = [], examName = "", subject = "") {
  return pairs.map((pair) => [
    examName || "-",
    subject || "-",
    pair.riskLabel,
    pair.leftName,
    pair.leftMeta,
    pair.rightName,
    pair.rightMeta,
    pair.similarityText,
    `${pair.sameCount}/${pair.comparableCount}`,
    pair.sameNonRightCount,
    (pair.sameQuestionChips || []).join("、"),
    (pair.differentQuestionChips || []).length ? pair.differentQuestionChips.join("、") : "完全一样"
  ]);
}

function normalizeWritingText(value = "") {
  return String(value || "")
    .trim()
    .replace(/\s+/g, "")
    .toLowerCase();
}

function normalizeTrendIdentity(value = "") {
  return String(value || "")
    .trim()
    .replace(/\s+/g, "")
    .toLowerCase();
}

function questionNumberLabel(index, question = {}) {
  const type = question.type && question.type !== "-" ? question.type : "";
  return type ? `第 ${index + 1} 题 / ${type}` : `第 ${index + 1} 题`;
}

function explicitWritingCategory(question = {}, subject = "") {
  const text = normalizeWritingText(`${question.type || ""} ${question.answer || ""}`);
  const subjectText = normalizeWritingText(subject);
  if (subjectText.includes("英语")) {
    if (text.includes("读后续写") || text.includes("续写") || text.includes("continuation")) {
      return "读后续写";
    }
    if (
      text.includes("作文") ||
      text.includes("书面表达") ||
      text.includes("应用文") ||
      text.includes("写作") ||
      text.includes("writing") ||
      text.includes("essay") ||
      text.includes("composition")
    ) {
      return text.includes("应用文") ? "应用文写作" : "英语作文";
    }
  }
  if (subjectText.includes("语文") && (text.includes("作文") || text.includes("写作") || text.includes("习作"))) {
    return "语文作文";
  }
  return "";
}

function toWritingRank(row = {}, question = {}, questionIndex = 0, category = "写作") {
  const score = questionNumericScore(question.score);
  const fullScore = questionNumericScore(question.fullScore);
  return {
    id: `${row.id || row.studentName}-${category}-${questionIndex}`,
    rank: 0,
    studentName: row.studentName || "",
    studentCode: row.studentCode || "",
    className: row.className || "",
    subtitle: [row.className, row.studentCode ? `本场考号 ${row.studentCode}` : "", questionNumberLabel(questionIndex, question)]
      .filter(Boolean)
      .join(" / "),
    category,
    questionLabel: questionNumberLabel(questionIndex, question),
    questionIndex,
    score: score === null ? 0 : score,
    fullScore,
    scoreText: fullScore ? `${displayValue(score)}/${displayValue(fullScore)}` : displayValue(score)
  };
}

function fallbackWritingQuestions(row = {}, subject = "") {
  const subjectText = normalizeWritingText(subject);
  const scoredQuestions = (row.questions || [])
    .map((question, index) => ({
      question,
      index,
      score: questionNumericScore(question.score),
      fullScore: questionNumericScore(question.fullScore)
    }))
    .filter((item) => item.score !== null);

  if (!scoredQuestions.length) {
    return [];
  }

  if (subjectText.includes("语文")) {
    const highScoreQuestions = scoredQuestions
      .filter((item) => (item.fullScore || 0) >= 30)
      .sort((left, right) => (right.fullScore || 0) - (left.fullScore || 0) || right.index - left.index);
    const candidate = highScoreQuestions[0] || scoredQuestions[scoredQuestions.length - 1];
    return [toWritingRank(row, candidate.question, candidate.index, "语文作文")];
  }

  if (subjectText.includes("英语")) {
    const writingLike = scoredQuestions.filter((item) => (item.fullScore || 0) >= 15);
    const candidates = (writingLike.length ? writingLike : scoredQuestions).slice(-2);
    return candidates.map((item, index) => {
      const category = candidates.length > 1 && index === candidates.length - 1 ? "读后续写" : "英语作文";
      return toWritingRank(row, item.question, item.index, category);
    });
  }

  return [];
}

function writingScoresForRow(row = {}, subject = "") {
  const explicitScores = [];
  (row.questions || []).forEach((question, index) => {
    const category = explicitWritingCategory(question, subject);
    if (category) {
      explicitScores.push(toWritingRank(row, question, index, category));
    }
  });
  return explicitScores.length ? explicitScores : fallbackWritingQuestions(row, subject);
}

function buildWritingRankings(rows = [], subject = "") {
  const grouped = new Map();
  rows.forEach((row) => {
    writingScoresForRow(row, subject).forEach((item) => {
      const list = grouped.get(item.category) || [];
      list.push(item);
      grouped.set(item.category, list);
    });
  });

  const rankings = [];
  grouped.forEach((items, category) => {
    let previousScore = null;
    let rank = 0;
    items
      .slice()
      .sort((left, right) => right.score - left.score || String(left.studentName).localeCompare(String(right.studentName), "zh-CN"))
      .forEach((item, index) => {
        if (previousScore === null || item.score !== previousScore) {
          rank = index + 1;
          previousScore = item.score;
        }
        rankings.push({
          ...item,
          category,
          rank,
          rankText: `#${rank}`
        });
      });
  });
  return rankings;
}

function pickWritingScore(row, subject = "", category = "") {
  if (!row) {
    return null;
  }
  const scores = writingScoresForRow(row, subject);
  return scores.find((item) => item.category === category) || scores[0] || null;
}

function buildWritingCategoryOptions(rankings = []) {
  return Array.from(new Set(rankings.map((item) => item.category).filter(Boolean)));
}

function buildWritingViewState(rankings = [], category = "") {
  const categoryOptions = buildWritingCategoryOptions(rankings);
  const activeCategory = categoryOptions.includes(category) ? category : (categoryOptions[0] || "");
  const allActiveRankings = rankings.filter((item) => item.category === activeCategory);
  const activeRankings = allActiveRankings.slice(0, 60);
  const topScore = activeRankings[0] ? activeRankings[0].scoreText : "等待数据";
  return {
    writingRankings: rankings,
    writingCategoryOptions: categoryOptions,
    activeWritingCategory: activeCategory,
    writingCategoryIndex: Math.max(0, categoryOptions.indexOf(activeCategory)),
    activeWritingRankings: activeRankings,
    showWritingEmptyHint: false,
    writingRankSummaryText: activeCategory
      ? `${activeCategory} 共 ${allActiveRankings.length} 人，最高 ${topScore}`
      : "当前科目暂未识别到作文或读后续写"
  };
}

function shortExamName(value = "") {
  const text = String(value || "").trim();
  const match = text.match(/^(\d{4})(\d{2})(\d{2})/);
  if (match) {
    return `${match[2]}/${match[3]}`;
  }
  return text.replace(/高[一二三]/g, "").slice(0, 8) || "-";
}

function buildQuestionSortOptions(rows = []) {
  const maxQuestionCount = rows.reduce((count, row) => Math.max(count, (row.questions || []).length), 0);
  return Array.from({ length: maxQuestionCount }, (_, index) => `第 ${index + 1} 题`);
}

function sortQuestionScoreRows(rows = [], questionIndex = 0, direction = "desc") {
  return rows.slice().sort((left, right) => {
    const leftScore = questionNumericScore(((left.questions || [])[questionIndex] || {}).score);
    const rightScore = questionNumericScore(((right.questions || [])[questionIndex] || {}).score);
    if (leftScore === null && rightScore === null) {
      return `${left.studentName || ""}${left.subtitle || ""}`.localeCompare(`${right.studentName || ""}${right.subtitle || ""}`, "zh-CN");
    }
    if (leftScore === null) {
      return 1;
    }
    if (rightScore === null) {
      return -1;
    }
    if (leftScore !== rightScore) {
      return direction === "asc" ? leftScore - rightScore : rightScore - leftScore;
    }
    return `${left.studentName || ""}${left.subtitle || ""}`.localeCompare(`${right.studentName || ""}${right.subtitle || ""}`, "zh-CN");
  });
}

function enablePageShare() {
  if (!wx.showShareMenu) {
    return;
  }
  wx.showShareMenu({
    withShareTicket: true,
    menus: ["shareAppMessage", "shareTimeline"]
  });
}

Page({
  data: {
    profile: null,
    siteContent: getApp().globalData.siteContent,
    scores: [],
    scoreRows: [],
    visibleScoreRows: [],
    scoreListPageIndex: 1,
    scoreListPageSize: SCORE_LIST_PAGE_SIZE,
    scoreListTotalPages: 1,
    scoreListHasPrev: false,
    scoreListHasNext: false,
    scoreListPageText: "1/1",
    scoreListRangeText: "暂无数据",
    subjectRankRows: [],
    subjectRankVisibleRows: [],
    rankPanelExpanded: true,
    subjectRankPageIndex: 1,
    subjectRankPageSize: SUBJECT_RANK_PAGE_SIZE,
    subjectRankTotalPages: 1,
    subjectRankHasPrev: false,
    subjectRankHasNext: false,
    subjectRankPageText: "1/1",
    subjectRankRangeText: "暂无数据",
    subjectRankSummaryText: "",
    rankSearchQuery: "",
    rankSearchMessage: "",
    focusedSubjectRankKey: "",
    searchQuery: "",
    searchSummaryText: "",
    totalScoreCount: 0,
    deduplicatedCount: 0,
    classOptions: [],
    classOptionLabels: [],
    classIndex: 0,
    selectedClassCode: "",
    selectedClassLabel: "全部班级",
    examOptions: [],
    examIds: [],
    selectedExamId: 0,
    examIndex: 0,
    selectedExam: "",
    subjectOptions: SUBJECT_OPTIONS.map((item) => item.label),
    subjectIndex: 0,
    selectedSubjectKey: SUBJECT_OPTIONS[0].key,
    selectedSubjectLabel: SUBJECT_OPTIONS[0].label,
    exportSelectedSubjectKeys: SCORE_SUBJECT_OPTIONS.map((item) => item.key),
    exportSubjectOptions: buildExportSubjectOptions(SCORE_SUBJECT_OPTIONS.map((item) => item.key)),
    exportOptions: DEFAULT_EXPORT_OPTIONS,
    exportMetricOptions: buildExportMetricOptions(DEFAULT_EXPORT_OPTIONS),
    exportingRankTable: false,
    exportResultText: "固定包含姓名、本场考号、班级和考试；可选择总分、科目、分数和排名列。",
    canPublishGradeNotifications: false,
    canUseGroupAnalysis: false,
    canUseAiAnalysis: false,
    canViewGradePublications: false,
    canPublishGrades: false,
    canViewGrades: false,
    canViewDiscipline: false,
    publicationItems: [],
    selectedPublicationPublished: false,
    publicationBusy: false,
    publicationMessage: "发布后学生和家长才能看到本场成绩。",
    publicationResultTone: "info",
    noticeScopeOptions: NOTIFICATION_SCOPE_OPTIONS.map((item) => item.label),
    noticeScopeIndex: 0,
    noticeScope: NOTIFICATION_SCOPE_OPTIONS[0].key,
    noticeNote: "",
    noticePublishing: false,
    noticeResultText: "发布后会写入站内成绩通知，并按订阅授权发送服务通知。",
    noticeResultTone: "info",
    loading: true,
    loadErrorText: "",
    canSyncScores: false,
    syncingScores: false,
    syncRecentExamCount: 5,
    syncIncludeQuestionScores: true,
    syncQuestionScoreSubjects: [...QUESTION_SUBJECTS],
    syncQuestionSubjectOptions: QUESTION_SUBJECTS.map((subject) => ({
      label: subject,
      value: subject,
      checked: true
    })),
    syncResultText: "",
    syncResultTone: "",
    operationLogs: [],
    operationLogRows: [],
    operationLogDetail: null,
    operationRawLogText: "",
    loadingOperationLogs: false,
    loadingOperationLogId: null,
    operationLogErrorText: "",
    canQueryQuestionScores: false,
    questionScoreForm: DEFAULT_QUESTION_SCORE_FORM,
    questionSubjectOptions: QUESTION_SUBJECTS,
    questionSubjectIndex: 0,
    queryingQuestionScores: false,
    queryingQuestionPapers: false,
    questionScoreResultText: "",
    rawQuestionScoreRows: [],
    questionScoreRows: [],
    questionRateAnalysis: null,
    choiceDuplicateAnalysis: null,
    exportingChoiceDuplicateTable: false,
    questionSortOptions: [],
    questionSortIndex: 0,
    questionSortDirectionOptions: ["高到低", "低到高"],
    questionSortDirectionIndex: 0,
    questionSortDirection: "desc",
    showQuestionAdvanced: false,
    questionPaperPreview: null,
    writingRankings: [],
    writingCategoryOptions: [],
    writingCategoryIndex: 0,
    activeWritingCategory: "",
    activeWritingRankings: [],
    showWritingEmptyHint: false,
    writingRankSummaryText: "",
    writingTrendPoints: [],
    writingTrendStudent: "",
    writingTrendSummaryText: "",
    writingTrendErrorText: "",
    queryingWritingTrend: false,
    pendingGradeNoticeScroll: false
  },

  onShareAppMessage() {
    const siteContent = this.data.siteContent || getApp().globalData.siteContent || {};
    const title = this.data.selectedExam
      ? `${siteContent.brandNameEn || "FUTSU"} ${this.data.selectedExam}成绩`
      : `${siteContent.brandNameEn || "FUTSU"} 成绩中心`;
    return {
      title,
      path: "/pages/grades/index"
    };
  },

  onShareTimeline() {
    const siteContent = this.data.siteContent || getApp().globalData.siteContent || {};
    const title = this.data.selectedExam
      ? `${siteContent.brandNameEn || "FUTSU"} ${this.data.selectedExam}成绩`
      : `${siteContent.brandNameEn || "FUTSU"} 成绩中心`;
    return {
      title,
      query: ""
    };
  },

  onLoad(options = {}) {
    enablePageShare();
    this.setData({
      pendingGradeNoticeScroll: options.notice === "grade"
    });
  },

  async onShow() {
    this.stopSyncPolling();
    const app = getApp();
    enablePageShare();
    if (!app.globalData.token) {
      wx.reLaunch({ url: "/pages/login/index" });
      return;
    }
    this.setData({ canViewGrades: false, loadErrorText: "正在更新权限..." });
    try { await refreshPermissions(); }
    catch (error) {
      this.setData({ canViewGrades: false, loading: false, loadErrorText: error.message || "权限加载失败" });
      return;
    }
    this.setData({
      profile: app.globalData.profile,
      siteContent: app.globalData.siteContent,
      canSyncScores: canSyncScores(app.globalData.profile || {}),
      canQueryQuestionScores: canQueryQuestionScores(app.globalData.profile || {}),
      canPublishGradeNotifications: canPublishGradeNotifications(app.globalData.profile || {}),
      canUseGroupAnalysis: canUseGroupAnalysis(app.globalData.profile || {}),
      canUseAiAnalysis: canUseAiAnalysis(app.globalData.profile || {}),
      canViewGradePublications: canViewGradePublications(app.globalData.profile || {}),
      canPublishGrades: canPublishGrades(app.globalData.profile || {}),
      canViewGrades: hasFeature(app.globalData.profile || {}, "GRADE_VIEW"),
      canViewDiscipline: hasFeature(app.globalData.profile || {}, "DISCIPLINE_VIEW")
    });
    if (!this.data.canViewGrades) {
      this.setData({ scores: [], scoreRows: [], examOptions: [], loading: false, loadErrorText: "当前账号未获成绩查看权限，请联系管理员。" });
      return;
    }
    this.setData({ loadErrorText: "" });
    if (canSyncScores(app.globalData.profile || {})) {
      this.loadOperationLogs();
      this.resumeScoreSync();
    }
    if (canViewGradePublications(app.globalData.profile || {})) {
      this.loadPublicationStatuses();
    }
    this.loadDefaultOrgCodes();
    app.loadSiteContent()
      .then((siteContent) => {
        this.setData({ siteContent });
      });
    this.loadBootstrap();
  },

  async loadBootstrap() {
    const profile = getApp().globalData.profile || {};
    if (!canSwitchClass(profile)) {
      this.setData({
        classOptions: [],
        classOptionLabels: [],
        classIndex: 0,
        selectedClassCode: "",
        selectedClassLabel: profile.className && profile.classCode
          ? `${profile.className} (${profile.classCode})`
          : (profile.className || profile.classCode || "当前班级")
      });
      await this.loadExamOptions();
      return;
    }

    this.setData({ loading: true, loadErrorText: "" });
    try {
      const classes = await request("/users/classes");
      const classOptions = [{ id: 0, gradeName: "", classCode: "", className: "全部班级" }].concat(classes || []);
      this.setData({
        classOptions,
        classOptionLabels: classOptions.map((item) => classLabel(item) || "全部班级"),
        classIndex: 0,
        selectedClassCode: "",
        selectedClassLabel: "全部班级"
      });
      await this.loadExamOptions();
    } catch (error) {
      wx.showToast({
        title: error.message || "班级加载失败",
        icon: "none"
      });
      this.setData({
        classOptions: [{ id: 0, gradeName: "", classCode: "", className: "全部班级" }],
        classOptionLabels: ["全部班级"],
        classIndex: 0,
        selectedClassCode: "",
        selectedClassLabel: "全部班级"
      });
      await this.loadExamOptions();
    }
  },

  async loadPublicationStatuses() {
    try {
      const items = await request("/grades/publications");
      const rows = items || [];
      const selected = rows.find((item) => item.examId === this.data.selectedExamId);
      this.setData({ publicationItems: rows, selectedPublicationPublished: Boolean(selected && selected.published) });
    } catch (error) {
      this.setData({ publicationItems: [], selectedPublicationPublished: false, publicationMessage: error.message || "成绩发布状态加载失败", publicationResultTone: "failed" });
    }
  },

  async loadExamOptions() {
    this.setData({ loading: true, loadErrorText: "" });
    try {
      const profile = getApp().globalData.profile || {};
      const scores = await request(buildScoresPath(profile, "", this.data.selectedClassCode));
      const exams = Array.from(new Map(scores.map(item => [item.examId, { examId: item.examId, examName: item.examName }])).values())
        .sort((left, right) => right.examName.localeCompare(left.examName, "zh-CN") || right.examId - left.examId);
      const examOptions = exams.map(item => item.examName);
      const examIds = exams.map(item => item.examId);
      const selectedExam = examOptions[0] || "";
      const selectedExamId = examIds[0] || 0;
      this.setData({
        examOptions,
        examIds,
        selectedExamId,
        examIndex: 0,
        selectedExam,
        selectedPublicationPublished: Boolean((this.data.publicationItems || []).find((item) => item.examId === selectedExamId)?.published),
        questionScoreForm: {
          ...this.data.questionScoreForm,
          examName: selectedExam || this.data.questionScoreForm.examName
        }
      });
      await this.loadExamScores(selectedExam);
    } catch (error) {
      const message = error.message || "成绩加载失败，请稍后重试";
      wx.showToast({
        title: message,
        icon: "none"
      });
      this.setData({
        loading: false,
        loadErrorText: message,
        scores: [],
        scoreRows: [],
        visibleScoreRows: [],
        ...buildScoreListPageState([], 1),
        subjectRankRows: [],
        subjectRankVisibleRows: [],
        ...buildSubjectRankPageState([], 1),
        subjectRankSummaryText: "",
        rankSearchQuery: "",
        rankSearchMessage: "",
        focusedSubjectRankKey: "",
        examOptions: [],
        selectedExam: "",
        searchSummaryText: "成绩加载失败，请点击重试加载。"
      });
    }
  },

  async loadExamScores(selectedExam) {
    const profile = getApp().globalData.profile || {};
    this.setData({ loading: true, loadErrorText: "" });
    try {
      const scores = selectedExam ? await request(buildScoresPath(profile, selectedExam, this.data.selectedClassCode, this.data.selectedExamId)) : [];
      const { rows: scoreRows, mergedCount } = buildScoreRows(
        scores,
        {},
        this.data.selectedSubjectKey
      );
      const classFilteredRows = filterScoreRowsByClass(scoreRows, this.data.selectedClassCode);
      const subjectRankRows = buildSubjectRankRows(classFilteredRows, this.data.selectedSubjectKey, "");
      this.setData({
        scores,
        scoreRows: classFilteredRows,
        ...buildScoreListPageState(classFilteredRows, 1),
        subjectRankRows,
        ...buildSubjectRankPageState(subjectRankRows, 1),
        rankPanelExpanded: true,
        subjectRankSummaryText: buildSubjectRankSummary(
          subjectRankRows,
          this.data.selectedSubjectLabel,
          selectedExam,
          this.data.selectedClassLabel
        ),
        rankSearchQuery: "",
        rankSearchMessage: "定位后会自动滚到该学生所在名次，并播放强调动画。",
        focusedSubjectRankKey: "",
        searchQuery: "",
        searchSummaryText: buildSearchSummary(classFilteredRows, classFilteredRows, "", mergedCount),
        totalScoreCount: classFilteredRows.length,
        deduplicatedCount: mergedCount,
        loadErrorText: ""
      });
    } catch (error) {
      const message = error.message || "成绩加载失败，请稍后重试";
      wx.showToast({
        title: message,
        icon: "none"
      });
      this.setData({
        loadErrorText: message,
        scores: [],
        scoreRows: [],
        visibleScoreRows: [],
        ...buildScoreListPageState([], 1),
        subjectRankRows: [],
        subjectRankVisibleRows: [],
        ...buildSubjectRankPageState([], 1),
        subjectRankSummaryText: "",
        rankSearchQuery: "",
        rankSearchMessage: "",
        focusedSubjectRankKey: "",
        searchSummaryText: "成绩加载失败，请点击重试加载。",
        totalScoreCount: 0,
        deduplicatedCount: 0
      });
    } finally {
      this.setData({ loading: false }, () => {
        this.scrollToPendingGradeNotice();
      });
    }
  },

  goProfile() {
    wx.navigateTo({ url: "/pages/profile/index" });
  },

  goComparison() { wx.navigateTo({ url: "/pages/class-comparison/index" }); },
  goProgress() { wx.navigateTo({ url: "/pages/student-progress/index" }); },
  onLogoError() { this.setData({ "siteContent.logoUrl": "" }); },

  retryLoadScores() {
    if (this.data.loading) {
      return;
    }
    if (this.data.selectedExam) {
      this.loadExamScores(this.data.selectedExam);
      return;
    }
    this.loadExamOptions();
  },

  goGroups() {
    wx.navigateTo({ url: "/pages/groups/index" });
  },

  goAiAnalysis() {
    wx.navigateTo({ url: "/pages/ai-analysis/index" });
  },

  goDiscipline() {
    wx.navigateTo({ url: "/pages/discipline/index" });
  },

  onClassChange(event) {
    const classIndex = Number(event.detail.value || 0);
    const selected = this.data.classOptions[classIndex] || this.data.classOptions[0] || {};
    this.setData({
      classIndex,
      selectedClassCode: selected.classCode || "",
      selectedClassLabel: classLabel(selected) || "全部班级",
      examOptions: [],
      examIndex: 0,
      selectedExam: "",
      scores: [],
      scoreRows: [],
      visibleScoreRows: [],
      ...buildScoreListPageState([], 1),
      subjectRankRows: [],
      subjectRankVisibleRows: [],
      ...buildSubjectRankPageState([], 1),
      subjectRankSummaryText: "",
      rankSearchQuery: "",
      rankSearchMessage: "",
      focusedSubjectRankKey: "",
      searchQuery: "",
      searchSummaryText: "当前筛选条件下还没有成绩数据。",
      totalScoreCount: 0,
      deduplicatedCount: 0
    });
    this.loadExamOptions();
  },

  onExamChange(event) {
    const examIndex = Number(event.detail.value || 0);
    const selectedExam = this.data.examOptions[examIndex] || "";
    this.setData({
      examIndex,
      selectedExam,
      selectedExamId: this.data.examIds[examIndex] || 0,
      selectedPublicationPublished: Boolean((this.data.publicationItems || []).find((item) => item.examId === this.data.examIds[examIndex])?.published),
      questionScoreForm: {
        ...this.data.questionScoreForm,
        examName: selectedExam || this.data.questionScoreForm.examName
      }
    });
    this.loadExamScores(selectedExam);
  },

  onSubjectChange(event) {
    const subjectIndex = Number(event.detail.value || 0);
    const selectedSubject = SUBJECT_OPTIONS[subjectIndex] || SUBJECT_OPTIONS[0];
    const expandedMap = buildExpandedMap(this.data.scoreRows);
    const { rows: allRows, mergedCount } = buildScoreRows(
      this.data.scores,
      expandedMap,
      selectedSubject.key
    );
    const visibleRows = filterScoreRows(allRows, this.data.searchQuery);
    const classVisibleRows = filterScoreRowsByClass(visibleRows, this.data.selectedClassCode);
    const classAllRows = filterScoreRowsByClass(allRows, this.data.selectedClassCode);
    const subjectRankRows = buildSubjectRankRows(classAllRows, selectedSubject.key, "");

    this.setData({
      subjectIndex,
      selectedSubjectKey: selectedSubject.key,
      selectedSubjectLabel: selectedSubject.label,
      scoreRows: classVisibleRows,
      ...buildScoreListPageState(classVisibleRows, 1),
      subjectRankRows,
      ...buildSubjectRankPageState(subjectRankRows, 1),
      rankPanelExpanded: true,
      subjectRankSummaryText: buildSubjectRankSummary(
        subjectRankRows,
        selectedSubject.label,
        this.data.selectedExam,
        this.data.selectedClassLabel
      ),
      rankSearchMessage: "定位后会自动滚到该学生所在名次，并播放强调动画。",
      focusedSubjectRankKey: "",
      searchSummaryText: buildSearchSummary(classAllRows, classVisibleRows, this.data.searchQuery, mergedCount),
      totalScoreCount: classAllRows.length,
      deduplicatedCount: mergedCount
    });
  },

  onRankSearchInput(event) {
    this.setData({ rankSearchQuery: event.detail.value || "" });
  },

  jumpToSubjectRank(event) {
    const dataset = (event && event.currentTarget && event.currentTarget.dataset) || {};
    const query = String(dataset.studentCode || dataset.studentName || this.data.rankSearchQuery || this.data.searchQuery || "").trim();
    if (!query) {
      this.setData({ rankSearchMessage: "请输入姓名或本场考号后定位排名。" });
      return;
    }
    const target = (this.data.subjectRankRows || []).find((row) => rankRowMatches(row, query));
    const targetIndex = (this.data.subjectRankRows || []).findIndex((row) => rankRowMatches(row, query));
    if (!target || targetIndex < 0) {
      this.setData({ rankSearchMessage: `没有在${this.data.selectedSubjectLabel}排行榜中找到“${query}”。` });
      return;
    }
    const targetPageIndex = Math.floor(targetIndex / (this.data.subjectRankPageSize || SUBJECT_RANK_PAGE_SIZE)) + 1;
    const rankSearchMessage = `已定位：${target.studentName} ${this.data.selectedSubjectLabel}第 ${target.rank} 名，${target.subjectScoreDisplay} 分。`;
    const resetRows = buildSubjectRankRows(
      filterScoreRowsByClass(buildScoreRows(this.data.scores, {}, this.data.selectedSubjectKey).rows, this.data.selectedClassCode),
      this.data.selectedSubjectKey,
      ""
    );
    this.setData({
      rankSearchQuery: query,
      rankSearchMessage,
      focusedSubjectRankKey: "",
      subjectRankRows: resetRows,
      ...buildSubjectRankPageState(resetRows, targetPageIndex, this.data.subjectRankPageSize || SUBJECT_RANK_PAGE_SIZE),
      rankPanelExpanded: true
    }, () => {
      wx.nextTick(() => {
        const focusedRows = buildSubjectRankRows(
          filterScoreRowsByClass(buildScoreRows(this.data.scores, {}, this.data.selectedSubjectKey).rows, this.data.selectedClassCode),
          this.data.selectedSubjectKey,
          target.rowKey
        );
        this.setData({
          focusedSubjectRankKey: target.rowKey,
          subjectRankRows: focusedRows,
          ...buildSubjectRankPageState(focusedRows, targetPageIndex, this.data.subjectRankPageSize || SUBJECT_RANK_PAGE_SIZE)
        }, () => {
          wx.pageScrollTo({
            selector: `#${target.anchorId}`,
            duration: 450,
            offsetTop: 120
          });
        });
      });
    });
  },

  toggleDetail(event) {
    const rowKey = event.currentTarget.dataset.key;
    if (!rowKey) {
      return;
    }
    const expandedMap = buildExpandedMap(this.data.scoreRows);
    expandedMap[rowKey] = !expandedMap[rowKey];
    const { rows: allRows, mergedCount } = buildScoreRows(
      this.data.scores,
      expandedMap,
      this.data.selectedSubjectKey
    );
    const visibleRows = filterScoreRows(allRows, this.data.searchQuery);
    const classVisibleRows = filterScoreRowsByClass(visibleRows, this.data.selectedClassCode);

    this.setData({
      scoreRows: classVisibleRows,
      ...buildScoreListPageState(classVisibleRows, this.data.scoreListPageIndex || 1),
      searchSummaryText: buildSearchSummary(filterScoreRowsByClass(allRows, this.data.selectedClassCode), classVisibleRows, this.data.searchQuery, mergedCount),
      totalScoreCount: filterScoreRowsByClass(allRows, this.data.selectedClassCode).length,
      deduplicatedCount: mergedCount
    });
  },

  onSearchInput(event) {
    const searchQuery = event.detail.value || "";
    const expandedMap = buildExpandedMap(this.data.scoreRows);
    const { rows: allRows, mergedCount } = buildScoreRows(
      this.data.scores,
      expandedMap,
      this.data.selectedSubjectKey
    );
    const visibleRows = filterScoreRows(allRows, searchQuery);
    const classVisibleRows = filterScoreRowsByClass(visibleRows, this.data.selectedClassCode);
    const classAllRows = filterScoreRowsByClass(allRows, this.data.selectedClassCode);

    this.setData({
      searchQuery,
      scoreRows: classVisibleRows,
      ...buildScoreListPageState(classVisibleRows, 1),
      searchSummaryText: buildSearchSummary(classAllRows, classVisibleRows, searchQuery, mergedCount),
      totalScoreCount: classAllRows.length,
      deduplicatedCount: mergedCount
    });
  },

  clearSearch() {
    const expandedMap = buildExpandedMap(this.data.scoreRows);
    const { rows: allRows, mergedCount } = buildScoreRows(
      this.data.scores,
      expandedMap,
      this.data.selectedSubjectKey
    );
    const classAllRows = filterScoreRowsByClass(allRows, this.data.selectedClassCode);

    this.setData({
      searchQuery: "",
      scoreRows: classAllRows,
      ...buildScoreListPageState(classAllRows, 1),
      searchSummaryText: buildSearchSummary(classAllRows, classAllRows, "", mergedCount),
      totalScoreCount: classAllRows.length,
      deduplicatedCount: mergedCount
    });
  },

  toggleSubjectRankPanel() {
    this.setData({
      rankPanelExpanded: !this.data.rankPanelExpanded
    });
  },

  changeSubjectRankPage(event) {
    const step = Number(event.currentTarget.dataset.step || 0);
    if (!step) {
      return;
    }
    this.setData({
      ...buildSubjectRankPageState(
        this.data.subjectRankRows || [],
        (this.data.subjectRankPageIndex || 1) + step,
        this.data.subjectRankPageSize || SUBJECT_RANK_PAGE_SIZE
      )
    }, () => {
      wx.pageScrollTo({
        selector: "#subjectRankCard",
        duration: 240,
        offsetTop: 96
      });
    });
  },

  changeScoreListPage(event) {
    const step = Number(event.currentTarget.dataset.step || 0);
    if (!step) {
      return;
    }
    this.setData({
      ...buildScoreListPageState(
        this.data.scoreRows || [],
        (this.data.scoreListPageIndex || 1) + step,
        this.data.scoreListPageSize || SCORE_LIST_PAGE_SIZE
      )
    }, () => {
      wx.pageScrollTo({
        selector: "#scoreListSummary",
        duration: 240,
        offsetTop: 96
      });
    });
  },

  toggleExportSubject(event) {
    const subjectKey = event.currentTarget.dataset.key;
    if (!subjectKey) {
      return;
    }
    const selected = new Set(this.data.exportSelectedSubjectKeys || []);
    if (selected.has(subjectKey)) {
      selected.delete(subjectKey);
    } else {
      selected.add(subjectKey);
    }
    const exportSelectedSubjectKeys = Array.from(selected);
    this.setData({
      exportSelectedSubjectKeys,
      exportSubjectOptions: buildExportSubjectOptions(exportSelectedSubjectKeys)
    });
  },

  setAllExportSubjects(event) {
    const selected = Boolean(Number(event.currentTarget.dataset.selected || 0));
    const exportSelectedSubjectKeys = selected ? SCORE_SUBJECT_OPTIONS.map((item) => item.key) : [];
    this.setData({
      exportSelectedSubjectKeys,
      exportSubjectOptions: buildExportSubjectOptions(exportSelectedSubjectKeys)
    });
  },

  toggleExportMetric(event) {
    const key = event.currentTarget.dataset.key;
    if (!key) {
      return;
    }
    const exportOptions = {
      ...this.data.exportOptions,
      [key]: !this.data.exportOptions[key]
    };
    this.setData({
      exportOptions,
      exportMetricOptions: buildExportMetricOptions(exportOptions)
    });
  },

  async exportRankTable() {
    if (gradeActionBusy(this.data)) {
      const message = "成绩相关操作进行中，请稍后再试";
      this.setData({ exportResultText: message });
      wx.showToast({ title: message, icon: "none" });
      return;
    }
    if (!this.data.selectedExam) {
      wx.showToast({ title: "请先选择考试", icon: "none" });
      return;
    }
    if (!this.data.scores.length) {
      wx.showToast({ title: "当前考试暂无成绩", icon: "none" });
      return;
    }
    this.setData({
      exportingRankTable: true,
      exportResultText: "正在整理导出表格..."
    });
    try {
      const profile = getApp().globalData.profile || {};
      let exportBaseRows = buildScoreRows(this.data.scores, {}, this.data.selectedSubjectKey).rows;
      let usedFullGradeRows = false;
      if (profile.role === "ADMIN" || profile.role === "DIRECTOR") {
        try {
          const allExamRows = await request(buildScoresPath(profile, this.data.selectedExam, "", this.data.selectedExamId));
          exportBaseRows = buildScoreRows(allExamRows, {}, this.data.selectedSubjectKey).rows;
          usedFullGradeRows = true;
        } catch (error) {
          usedFullGradeRows = false;
        }
      }

      const scopedRows = this.data.selectedClassCode
        ? filterScoreRowsByClass(exportBaseRows, this.data.selectedClassCode)
        : exportBaseRows;
      const exportRows = scopedRows.slice().sort(compareTotalDesc);
      if (!exportRows.length) {
        wx.showToast({ title: "当前筛选无可导出成绩", icon: "none" });
        this.setData({ exportResultText: "当前班级筛选下没有可导出的成绩。" });
        return;
      }

      const selectedSubjectKeys = new Set(this.data.exportSelectedSubjectKeys || []);
      const subjects = SCORE_SUBJECT_OPTIONS.filter((item) => selectedSubjectKeys.has(item.key));
      const exportOptions = this.data.exportOptions || DEFAULT_EXPORT_OPTIONS;
      const gradeRankLookups = new Map();
      const classRankLookups = new Map();
      ["total"].concat(subjects.map((item) => item.key)).forEach((subjectKey) => {
        gradeRankLookups.set(subjectKey, buildRankLookup(exportBaseRows, subjectKey));
        classRankLookups.set(subjectKey, buildClassRankLookup(exportBaseRows, subjectKey));
      });

      const headers = [
        "姓名",
        "本场考号",
        "班级",
        "考试"
      ];
      if (exportOptions.includeTotalScore) {
        headers.push("总分");
      }
      if (exportOptions.includeTotalClassRank) {
        headers.push("总分班级排名");
      }
      if (exportOptions.includeTotalGradeRank) {
        headers.push("总分年级排名");
      }
      subjects.forEach((subject) => {
        if (exportOptions.includeSubjectScores) {
          headers.push(`${subject.label}成绩`);
        }
        if (exportOptions.includeSubjectClassRanks) {
          headers.push(`${subject.label}班级排名`);
        }
        if (exportOptions.includeSubjectGradeRanks) {
          headers.push(`${subject.label}年级排名`);
        }
      });

      const bodyRows = exportRows.map((row) => {
        const item = [
          row.studentName,
          row.mergedCodes && row.mergedCodes.length > 1 ? row.mergedCodes.join(" / ") : row.studentCode,
          row.className,
          row.examName
        ];
        if (exportOptions.includeTotalScore) {
          item.push(displayValue(row.total));
        }
        if (exportOptions.includeTotalClassRank) {
          item.push(row.classRank || (classRankLookups.get("total") || new Map()).get(row.rowKey));
        }
        if (exportOptions.includeTotalGradeRank) {
          item.push(row.gradeRank || (gradeRankLookups.get("total") || new Map()).get(row.rowKey));
        }
        subjects.forEach((subject) => {
          if (exportOptions.includeSubjectScores) {
            item.push(displayValue(row[subject.key]));
          }
          if (exportOptions.includeSubjectClassRanks) {
            item.push((classRankLookups.get(subject.key) || new Map()).get(row.rowKey));
          }
          if (exportOptions.includeSubjectGradeRanks) {
            item.push((gradeRankLookups.get(subject.key) || new Map()).get(row.rowKey));
          }
        });
        return item;
      });

      const title = `${this.data.selectedExam}_${this.data.selectedClassLabel}_成绩排名表`;
      const bytes = await request("/grades/export", { method: "POST", data: { title, headers, rows: bodyRows }, responseType: "arraybuffer", timeout: 60000 });
      const filePath = `${wx.env.USER_DATA_PATH}/${safeFileName(title)}.xlsx`;
      await new Promise((resolve, reject) => wx.getFileSystemManager().writeFile({ filePath, data: bytes, success: resolve, fail: reject }));
      await new Promise((resolve, reject) => wx.openDocument({ filePath, fileType: "xlsx", showMenu: true, success: resolve, fail: reject }));
      this.setData({
        exportResultText: `已生成 ${exportRows.length} 名学生、${headers.length} 列，A4 横向，已嵌入成绩单水印。${usedFullGradeRows ? "年级排名按全量成绩计算。" : "年级排名按当前可访问成绩计算。"}`
      });
    } catch (error) {
      const message = error.message || error.errMsg || "导出失败";
      this.setData({ exportResultText: message });
      wx.showToast({ title: message, icon: "none" });
    } finally {
      this.setData({ exportingRankTable: false });
    }
  },

  onNoticeScopeChange(event) {
    const noticeScopeIndex = Number(event.detail.value || 0);
    const option = NOTIFICATION_SCOPE_OPTIONS[noticeScopeIndex] || NOTIFICATION_SCOPE_OPTIONS[0];
    this.setData({
      noticeScopeIndex,
      noticeScope: option.key
    });
  },

  onNoticeNoteInput(event) {
    this.setData({ noticeNote: event.detail.value || "" });
  },

  scrollToGradeNotice() {
    if (!this.data.canPublishGradeNotifications) {
      wx.showToast({ title: "当前账号没有通知权限", icon: "none" });
      return;
    }
    wx.pageScrollTo({
      selector: "#gradeNoticeCard",
      duration: 280,
      fail: () => {
        wx.showToast({ title: "请先选择考试和班级", icon: "none" });
      }
    });
  },

  scrollToPendingGradeNotice() {
    if (!this.data.pendingGradeNoticeScroll) {
      return;
    }
    if (!this.data.canPublishGradeNotifications) {
      this.setData({ pendingGradeNoticeScroll: false });
      return;
    }
    if (!this.data.examOptions.length || this.data.loading) {
      return;
    }
    this.setData({ pendingGradeNoticeScroll: false });
    wx.nextTick(() => {
      this.scrollToGradeNotice();
    });
  },

  async publishGradeNotification() {
    if (gradeActionBusy(this.data)) {
      this.setData({
        noticeResultText: "成绩相关操作进行中，请稍后再试。",
        noticeResultTone: "warning"
      });
      wx.showToast({ title: "成绩相关操作进行中", icon: "none" });
      return;
    }
    const profile = getApp().globalData.profile || {};
    if (!canPublishGradeNotifications(profile)) {
      wx.showToast({ title: "当前账号没有通知权限", icon: "none" });
      return;
    }
    if (!this.data.selectedExam) {
      this.setData({
        noticeResultText: "请先选择要通知的考试。",
        noticeResultTone: "warning"
      });
      wx.showToast({ title: "请先选择考试", icon: "none" });
      return;
    }
    if (!this.data.scores.length) {
      this.setData({
        noticeResultText: "当前考试暂无可通知的成绩。",
        noticeResultTone: "warning"
      });
      wx.showToast({ title: "当前暂无成绩", icon: "none" });
      return;
    }

    const scopeLabel = NOTIFICATION_SCOPE_OPTIONS[this.data.noticeScopeIndex]
      ? NOTIFICATION_SCOPE_OPTIONS[this.data.noticeScopeIndex].label
      : "家长";
    const confirmed = await new Promise((resolve) => {
      wx.showModal({
        title: "确认发布成绩通知",
        content: `${this.data.selectedExam} / ${this.data.selectedClassLabel} / ${this.data.selectedSubjectLabel}\n通知对象：${scopeLabel}`,
        confirmText: "发布",
        cancelText: "取消",
        success: (res) => resolve(Boolean(res.confirm)),
        fail: () => resolve(false)
      });
    });
    if (!confirmed) {
      this.setData({
        noticeResultText: "已取消发布成绩通知。",
        noticeResultTone: "info"
      });
      return;
    }

    this.setData({
      noticePublishing: true,
      noticeResultText: "正在生成成绩通知...",
      noticeResultTone: "info"
    });
    try {
      const result = await request("/grades/notifications/publish", {
        method: "POST",
        data: {
          examName: this.data.selectedExam,
          examId: this.data.selectedExamId,
          classCode: profile.role === "TEACHER" ? (profile.classCode || "") : (this.data.selectedClassCode || ""),
          subjectKey: this.data.selectedSubjectKey,
          recipientScope: this.data.noticeScope,
          note: String(this.data.noticeNote || "").trim() || null
        }
      });
      const templateText = result.templateConfigured ? "" : " 成绩服务通知模板未完整配置，站内通知已保留。";
      const logText = result.operationLogId ? ` 日志 #${result.operationLogId}` : "";
      this.setData({
        noticeResultText: `${result.message || "成绩通知已发布"}${templateText}${logText}`,
        noticeResultTone: "success"
      });
      wx.showToast({ title: "通知已发布", icon: "success" });
    } catch (error) {
      const message = error.message || "成绩通知发布失败";
      this.setData({
        noticeResultText: message,
        noticeResultTone: "failed"
      });
      wx.showToast({ title: message, icon: "none" });
    } finally {
      this.setData({ noticePublishing: false });
      this.loadOperationLogs();
    }
  },

  async toggleGradePublication() {
    if (gradeActionBusy(this.data)) {
      this.setData({ publicationMessage: "成绩相关操作进行中，请稍后再试。", publicationResultTone: "warning" });
      return;
    }
    const profile = getApp().globalData.profile || {};
    if (!canPublishGrades(profile)) {
      this.setData({ publicationMessage: "成绩发布权限需要管理员授权。", publicationResultTone: "warning" });
      wx.showToast({ title: "没有发布授权", icon: "none" });
      return;
    }
    const publication = (this.data.publicationItems || []).find((item) => item.examId === this.data.selectedExamId);
    if (!publication) {
      this.setData({ publicationMessage: "当前考试没有可发布的成绩记录。", publicationResultTone: "warning" });
      return;
    }
    const nextPublished = !publication.published;
    const confirmed = await new Promise((resolve) => {
      wx.showModal({
        title: nextPublished ? "发布成绩" : "取消发布成绩",
        content: `${publication.examName}\n${nextPublished ? "发布本场考试全部班级成绩。学生和家长仅能查看绑定学生的成绩。" : "撤回本场考试全部班级成绩。已发送的微信通知不能撤回。"}`,
        confirmText: nextPublished ? "发布" : "取消发布",
        cancelText: "返回",
        success: (res) => resolve(Boolean(res.confirm)),
        fail: () => resolve(false)
      });
    });
    if (!confirmed) {
      return;
    }
    this.setData({ publicationBusy: true, publicationMessage: nextPublished ? "正在发布成绩..." : "正在取消发布...", publicationResultTone: "info" });
    try {
      const items = nextPublished
        ? await request("/grades/publications", { method: "POST", data: { examId: publication.examId } })
        : await request(`/grades/publications/${publication.examId}`, { method: "DELETE" });
      const rows = items || [];
      this.setData({
        publicationItems: rows,
        selectedPublicationPublished: Boolean(rows.find(item => item.examId === this.data.selectedExamId)?.published),
        publicationMessage: nextPublished ? "成绩已发布，学生和家长现在可以查看。" : "成绩已取消发布，学生和家长将无法查看。",
        publicationResultTone: "success"
      });
      wx.showToast({ title: nextPublished ? "已发布" : "已取消发布", icon: "success" });
    } catch (error) {
      this.setData({ publicationMessage: error.message || "成绩发布操作失败", publicationResultTone: "failed" });
      wx.showToast({ title: error.message || "成绩发布操作失败", icon: "none" });
    } finally {
      this.setData({ publicationBusy: false });
    }
  },

  async exportChoiceDuplicateTable() {
    const pairs = (this.data.choiceDuplicateAnalysis && this.data.choiceDuplicateAnalysis.pairs) || [];
    if (!pairs.length) {
      wx.showToast({ title: "暂无可导出风险", icon: "none" });
      return;
    }
    this.setData({ exportingChoiceDuplicateTable: true });
    try {
      const subject = this.data.questionScoreForm.km || "当前科目";
      const examName = this.data.questionScoreForm.examName || this.data.selectedExam || "当前考试";
      const html = buildExcelHtml(
        choiceDuplicateExportHeaders(),
        choiceDuplicateExportRows(pairs, examName, subject)
      );
      await writeAndOpenExcel(`${examName}_${subject}_选择题查重风险表`, html);
      wx.showToast({ title: "风险表已生成", icon: "success" });
    } catch (error) {
      wx.showToast({ title: error.message || error.errMsg || "导出失败", icon: "none" });
    } finally {
      this.setData({ exportingChoiceDuplicateTable: false });
    }
  },

  onSyncRecentExamCountInput(event) {
    const value = Number(event.detail.value || 1);
    this.setData({
      syncRecentExamCount: Math.max(1, Math.min(20, value || 1))
    });
  },

  onSyncIncludeQuestionScoresChange(event) {
    this.setData({ syncIncludeQuestionScores: Boolean(event.detail.value) });
  },

  onSyncQuestionScoreSubjectsChange(event) {
    const selectedSubjects = Array.isArray(event.detail.value) ? event.detail.value : [];
    this.setData({
      syncQuestionScoreSubjects: selectedSubjects,
      syncQuestionSubjectOptions: QUESTION_SUBJECTS.map((subject) => ({
        label: subject,
        value: subject,
        checked: selectedSubjects.includes(subject)
      }))
    });
  },

  selectAllSyncQuestionSubjects() {
    this.setData({
      syncQuestionScoreSubjects: [...QUESTION_SUBJECTS],
      syncQuestionSubjectOptions: QUESTION_SUBJECTS.map((subject) => ({
        label: subject,
        value: subject,
        checked: true
      }))
    });
  },

  clearSyncQuestionSubjects() {
    this.setData({
      syncQuestionScoreSubjects: [],
      syncQuestionSubjectOptions: QUESTION_SUBJECTS.map((subject) => ({
        label: subject,
        value: subject,
        checked: false
      }))
    });
  },

  async syncSevenDayScores() {
    if (this.data.syncingScores) {
      wx.showToast({ title: "正在拉取中，请稍等", icon: "none" });
      return;
    }
    const profile = getApp().globalData.profile || {};
    if (!canSyncScores(profile)) {
      wx.showToast({
        title: "当前角色没有拉取权限",
        icon: "none"
      });
      return;
    }
    if (this.data.syncIncludeQuestionScores && !this.data.syncQuestionScoreSubjects.length) {
      this.setData({
        syncResultText: "已开启小题分拉取，请至少选择一个科目。",
        syncResultTone: "warning"
      });
      wx.showToast({ title: "请至少选择一个科目", icon: "none" });
      return;
    }

    this.stopSyncPolling();
    this.setData({
      syncingScores: true,
      syncResultText: "正在拉取七天成绩，请稍等...",
      syncResultTone: "info"
    });

    const generation = this.syncGeneration;
    try {
      const task = await request("/settings/seven-day-sync-tasks", {
        method: "POST",
        timeout: 15000,
        data: {
          classCode: profile.role === "TEACHER" ? (profile.classCode || "") : this.data.selectedClassCode,
          recentExamCount: this.data.syncRecentExamCount,
          includeUnpublished: true,
          includeQuestionScores: this.data.syncIncludeQuestionScores,
          questionScoreSubjects: this.data.syncIncludeQuestionScores
            ? this.data.syncQuestionScoreSubjects
            : []
        }
      });
      if (generation === this.syncGeneration) this.applyScoreSyncTask(task, generation);
    } catch (error) {
      if (generation !== this.syncGeneration) return;
      const recovered = await request("/settings/seven-day-sync-tasks/current", { timeout: 15000 }).catch(() => null);
      if (generation !== this.syncGeneration) return;
      if (recovered && recovered.status === "RUNNING") {
        this.applyScoreSyncTask(recovered, generation);
        return;
      }
      const message = error.message || "拉取失败";
      this.setData({
        syncingScores: false,
        syncResultText: message,
        syncResultTone: "failed"
      });
      wx.showToast({
        title: message,
        icon: "none"
      });
    }
  },

  onHide() { this.stopSyncPolling(); },
  onUnload() { this.stopSyncPolling(); },

  stopSyncPolling() {
    this.syncGeneration = (this.syncGeneration || 0) + 1;
    clearTimeout(this.syncPollTimer);
  },

  async resumeScoreSync() {
    const generation = this.syncGeneration;
    try {
      const task = await request("/settings/seven-day-sync-tasks/current", { timeout: 15000 });
      if (generation === this.syncGeneration) {
        if (task) this.applyScoreSyncTask(task, generation);
        else this.setData({ syncingScores: false });
      }
    } catch (error) {
      if (generation === this.syncGeneration) this.setData({ syncingScores: false, syncResultText: error.message || "同步状态加载失败", syncResultTone: "failed" });
    }
  },

  applyScoreSyncTask(task, generation) {
    if (generation !== this.syncGeneration) return;
    clearTimeout(this.syncPollTimer);
    const running = task.status === "RUNNING";
    const result = task.result;
    const exams = result && result.examNames && result.examNames.length ? `；考试：${result.examNames.join("、")}` : "";
    this.setData({
      syncingScores: running,
      syncResultText: `${task.message || "正在同步"}${exams}（日志 #${task.id}）`,
      syncResultTone: running ? "info" : task.status === "FAILED" ? "failed" : task.status === "SKIPPED" ? "warning" : "success"
    });
    if (running) this.syncPollTimer = setTimeout(() => this.pollScoreSyncTask(task.id, generation), 2000);
    else {
      if (task.status === "SUCCESS" || result && result.upsertedScoreCount > 0) this.loadExamOptions();
      this.loadOperationLogs();
    }
  },

  async pollScoreSyncTask(id, generation) {
    if (generation !== this.syncGeneration) return;
    try {
      const task = await request(`/settings/seven-day-sync-tasks/${id}`, { timeout: 15000 });
      if (generation === this.syncGeneration) this.applyScoreSyncTask(task, generation);
    } catch (error) {
      if (generation !== this.syncGeneration) return;
      this.setData({ syncResultText: `进度连接暂时中断，正在重连；同步任务仍在后台运行（日志 #${id}）`, syncResultTone: "warning" });
      this.syncPollTimer = setTimeout(() => this.pollScoreSyncTask(id, generation), 3000);
    }
  },

  // OrgCodes 默认值由后端按当前年级下发，升年级时小程序不需要改动。
  async loadDefaultOrgCodes() {
    const profile = this.data.profile || {};
    if (profile.role === "TEACHER" || !this.data.canQueryQuestionScores) {
      return;
    }
    if (this.data.questionScoreForm && this.data.questionScoreForm.orgCodesText) {
      return;
    }
    try {
      const status = await request("/settings/seven-day-status");
      const codes = (status && status.questionScoreOrgCodes) || [];
      if (codes.length === 0) {
        return;
      }
      this.setData({
        "questionScoreForm.orgCodesText": codes.join(",")
      });
    } catch (error) {
      // 拉取失败时保留空值，由用户手动填写。
    }
  },

  async loadOperationLogs() {
    const profile = getApp().globalData.profile || {};
    if (!canSyncScores(profile)) {
      return;
    }
    if (this.data.loadingOperationLogs) {
      return;
    }
    this.setData({
      loadingOperationLogs: true,
      operationLogErrorText: ""
    });
    try {
      const logs = await request("/settings/operation-logs?limit=30");
      this.setData({
        operationLogs: logs || [],
        operationLogRows: buildOperationLogRows(
          logs || [],
          this.data.operationLogDetail && this.data.operationLogDetail.id,
          this.data.loadingOperationLogId
        )
      });
    } catch (error) {
      this.setData({
        operationLogErrorText: error.message || "操作日志加载失败",
        operationLogs: [],
        operationLogRows: []
      });
    } finally {
      this.setData({ loadingOperationLogs: false });
    }
  },

  async showOperationRawLog(event) {
    const logId = Number(event.currentTarget.dataset.id || 0);
    if (!logId) {
      return;
    }
    if (this.data.loadingOperationLogId) {
      wx.showToast({ title: "正在读取日志", icon: "none" });
      return;
    }
    if (this.data.operationLogDetail && this.data.operationLogDetail.id === logId) {
      this.setData({
        operationLogDetail: null,
        operationRawLogText: "",
        operationLogRows: buildOperationLogRows(this.data.operationLogs, null, null)
      });
      return;
    }
    this.setData({
      loadingOperationLogId: logId,
      operationLogRows: buildOperationLogRows(this.data.operationLogs, null, logId)
    });
    try {
      const detail = await request(`/settings/operation-logs/${logId}`);
      const rawLog = detail.rawLog || detail.errorMessage || "暂无原始日志";
      this.setData({
        operationLogDetail: detail,
        operationRawLogText: rawLog,
        operationLogRows: buildOperationLogRows(this.data.operationLogs, logId, null)
      });
    } catch (error) {
      wx.showToast({
        title: error.message || "原始日志读取失败",
        icon: "none"
      });
      this.setData({
        operationLogDetail: null,
        operationRawLogText: "",
        operationLogRows: buildOperationLogRows(this.data.operationLogs, null, null)
      });
    } finally {
      this.setData({ loadingOperationLogId: null });
    }
  },

  onQuestionScoreInput(event) {
    const field = event.currentTarget.dataset.field;
    if (!field) {
      return;
    }
    this.setData({
      questionScoreForm: {
        ...this.data.questionScoreForm,
        [field]: event.detail.value
      }
    });
  },

  onQuestionSubjectChange(event) {
    const questionSubjectIndex = Number(event.detail.value || 0);
    const km = QUESTION_SUBJECTS[questionSubjectIndex] || QUESTION_SUBJECTS[0];
    this.setData({
      questionSubjectIndex,
      questionScoreForm: {
        ...this.data.questionScoreForm,
        km
      },
      questionPaperPreview: null
    });
  },

  onQuestionScoreNumberInput(event) {
    const field = event.currentTarget.dataset.field;
    if (!field) {
      return;
    }
    const fallback = field === "pageSize" ? 10 : 1;
    const max = field === "pageSize" ? 100 : 9999;
    const value = Math.max(1, Math.min(max, Number(event.detail.value || fallback)));
    this.setData({
      questionScoreForm: {
        ...this.data.questionScoreForm,
        [field]: value
      }
    });
  },

  toggleQuestionAdvanced() {
    this.setData({
      showQuestionAdvanced: !this.data.showQuestionAdvanced
    });
  },

  resetQuestionScoreForm() {
    this.setData({
      questionScoreForm: DEFAULT_QUESTION_SCORE_FORM,
      questionSubjectIndex: Math.max(0, QUESTION_SUBJECTS.indexOf(DEFAULT_QUESTION_SCORE_FORM.km)),
      questionScoreResultText: "",
      rawQuestionScoreRows: [],
      questionScoreRows: [],
      questionRateAnalysis: null,
      choiceDuplicateAnalysis: null,
      questionSortOptions: [],
      questionSortIndex: 0,
      questionSortDirectionIndex: 0,
      questionSortDirection: "desc",
      showQuestionAdvanced: false,
      questionPaperPreview: null,
      writingRankings: [],
      writingCategoryOptions: [],
      writingCategoryIndex: 0,
      activeWritingCategory: "",
      activeWritingRankings: [],
      showWritingEmptyHint: false,
      writingRankSummaryText: "",
      writingTrendPoints: [],
      writingTrendStudent: "",
      writingTrendSummaryText: "",
      writingTrendErrorText: ""
    });
  },

  onQuestionSortIndexChange(event) {
    const questionSortIndex = Number(event.detail.value || 0);
    this.setData({
      questionSortIndex,
      questionScoreRows: sortQuestionScoreRows(
        this.data.rawQuestionScoreRows,
        questionSortIndex,
        this.data.questionSortDirection
      ).slice(0, 20)
    });
  },

  onQuestionSortDirectionChange(event) {
    const questionSortDirectionIndex = Number(event.detail.value || 0);
    const questionSortDirection = questionSortDirectionIndex === 1 ? "asc" : "desc";
    this.setData({
      questionSortDirectionIndex,
      questionSortDirection,
      questionScoreRows: sortQuestionScoreRows(
        this.data.rawQuestionScoreRows,
        this.data.questionSortIndex,
        questionSortDirection
      ).slice(0, 20)
    });
  },

  async queryQuestionScores() {
    if (questionTaskBusy(this.data)) {
      wx.showToast({ title: "小题分相关任务进行中", icon: "none" });
      return;
    }
    const profile = getApp().globalData.profile || {};
    if (!canQueryQuestionScores(profile)) {
      wx.showToast({
        title: "当前角色没有查询权限",
        icon: "none"
      });
      return;
    }
    const form = this.data.questionScoreForm;
    if (!form.examName) {
      wx.showToast({
        title: "请填写考试名称",
        icon: "none"
      });
      return;
    }
    this.setData({
      queryingQuestionScores: true,
      questionScoreResultText: "",
      rawQuestionScoreRows: [],
      questionScoreRows: [],
      questionRateAnalysis: null,
      choiceDuplicateAnalysis: null,
      questionPaperPreview: null,
      writingRankings: [],
      writingCategoryOptions: [],
      writingCategoryIndex: 0,
      activeWritingCategory: "",
      activeWritingRankings: [],
      showWritingEmptyHint: false,
      writingRankSummaryText: "",
      writingTrendPoints: [],
      writingTrendStudent: "",
      writingTrendSummaryText: "",
      writingTrendErrorText: ""
    });
    try {
      const data = buildQuestionScoreRequestData(profile, form, this.data.selectedClassCode);
      const result = await request("/settings/seven-day-question-scores", {
        method: "POST",
        data
      });
      const rows = buildQuestionScoreRows(result.rows || []);
      const questionRateAnalysis = result.rateAnalysis ? buildQuestionRateAnalysis(result.rateAnalysis) : null;
      const choiceDuplicateAnalysis = buildChoiceDuplicateAnalysis(rows);
      const questionSortOptions = buildQuestionSortOptions(rows);
      const questionSortIndex = Math.min(this.data.questionSortIndex, Math.max(questionSortOptions.length - 1, 0));
      const subject = result.km || form.km || "语文";
      const writingRankings = buildWritingRankings(rows, subject);
      const writingState = buildWritingViewState(writingRankings, this.data.activeWritingCategory);
      this.setData({
        rawQuestionScoreRows: rows,
        questionScoreRows: sortQuestionScoreRows(rows, questionSortIndex, this.data.questionSortDirection).slice(0, 20),
        questionRateAnalysis,
        choiceDuplicateAnalysis,
        questionSortOptions,
        questionSortIndex,
        ...writingState,
        showWritingEmptyHint: Boolean(rows.length && !writingRankings.length && (subject === "语文" || subject === "英语")),
        questionScoreResultText: `${result.message || "查询完成"}，返回 ${result.rowCount || rows.length} 条${result.total ? ` / 总数 ${result.total}` : ""}`
      });
      wx.showToast({
        title: "查询完成",
        icon: "success"
      });
    } catch (error) {
      const message = error.message || "小题分查询失败";
      this.setData({ questionScoreResultText: message });
      wx.showToast({
        title: message,
        icon: "none"
      });
    } finally {
      this.setData({ queryingQuestionScores: false });
    }
  },

  onWritingCategoryChange(event) {
    const writingCategoryIndex = Number(event.detail.value || 0);
    const activeWritingCategory = this.data.writingCategoryOptions[writingCategoryIndex] || "";
    this.setData({
      ...buildWritingViewState(this.data.writingRankings, activeWritingCategory),
      writingTrendPoints: [],
      writingTrendStudent: "",
      writingTrendSummaryText: "",
      writingTrendErrorText: ""
    });
  },

  drawWritingTrend(points = []) {
    const query = wx.createSelectorQuery().in(this);
    query.select("#writingTrendCanvas")
      .fields({ node: true, size: true })
      .exec((result) => {
        const canvasInfo = result && result[0];
        if (!canvasInfo || !canvasInfo.node) {
          return;
        }
        const canvas = canvasInfo.node;
        const width = canvasInfo.width || 320;
        const height = canvasInfo.height || 170;
        const dpr = wx.getWindowInfo ? wx.getWindowInfo().pixelRatio : 1;
        canvas.width = width * dpr;
        canvas.height = height * dpr;
        const ctx = canvas.getContext("2d");
        ctx.scale(dpr, dpr);
        ctx.clearRect(0, 0, width, height);
        ctx.fillStyle = "rgba(255, 255, 255, 0.54)";
        ctx.fillRect(0, 0, width, height);

        const paddingX = 30;
        const paddingTop = 22;
        const paddingBottom = 40;
        const validScores = points
          .map((point) => point.score)
          .filter((score) => score !== null && score !== undefined);
        const maxFullScore = Math.max(1, ...points.map((point) => point.fullScore || 0), ...validScores);
        const plotWidth = Math.max(1, width - paddingX * 2);
        const plotHeight = Math.max(1, height - paddingTop - paddingBottom);
        const plotted = points.map((point, index) => {
          const x = points.length > 1 ? paddingX + (plotWidth / (points.length - 1)) * index : width / 2;
          const hasScore = point.score !== null && point.score !== undefined;
          const y = hasScore
            ? paddingTop + plotHeight - (point.score / maxFullScore) * plotHeight
            : paddingTop + plotHeight;
          return { ...point, x, y, hasScore };
        });

        ctx.strokeStyle = "rgba(86, 112, 137, 0.26)";
        ctx.lineWidth = 1;
        ctx.beginPath();
        ctx.moveTo(paddingX, paddingTop);
        ctx.lineTo(paddingX, paddingTop + plotHeight);
        ctx.lineTo(width - paddingX, paddingTop + plotHeight);
        ctx.stroke();

        const scored = plotted.filter((point) => point.hasScore);
        if (scored.length > 1) {
          ctx.strokeStyle = "#277f8f";
          ctx.lineWidth = 2.5;
          ctx.beginPath();
          scored.forEach((point, index) => {
            if (index === 0) {
              ctx.moveTo(point.x, point.y);
            } else {
              ctx.lineTo(point.x, point.y);
            }
          });
          ctx.stroke();
        } else if (scored.length === 1) {
          const point = scored[0];
          ctx.strokeStyle = "#277f8f";
          ctx.lineWidth = 2.5;
          ctx.lineCap = "round";
          ctx.beginPath();
          ctx.moveTo(point.x - 13, point.y);
          ctx.lineTo(point.x + 13, point.y);
          ctx.stroke();
        }

        ctx.font = "10px sans-serif";
        ctx.textAlign = "center";
        plotted.forEach((point) => {
          ctx.fillStyle = point.hasScore ? "#c4933d" : "rgba(86, 112, 137, 0.34)";
          ctx.beginPath();
          ctx.arc(point.x, point.y, 4, 0, Math.PI * 2);
          ctx.fill();
          ctx.fillStyle = "#5c7280";
          ctx.fillText(shortExamName(point.examName), point.x, height - 11);
          ctx.fillStyle = "#173241";
          ctx.font = "11px sans-serif";
          ctx.fillText(point.hasScore ? displayValue(point.score) : "-", point.x, Math.max(12, point.y - 8));
          ctx.font = "10px sans-serif";
        });
      });
  },

  async queryWritingTrend(event) {
    if (questionTaskBusy(this.data)) {
      wx.showToast({ title: "小题分相关任务进行中", icon: "none" });
      return;
    }
    const dataset = (event && event.currentTarget && event.currentTarget.dataset) || {};
    const profile = getApp().globalData.profile || {};
    const form = this.data.questionScoreForm;
    const activeWritingCategory = this.data.activeWritingCategory;
    const studentName = String(dataset.studentName || form.studentName || "").trim();
    const studentCode = String(dataset.studentCode || "").trim();
    if (!activeWritingCategory) {
      this.setData({ writingTrendErrorText: "当前结果里还没有识别到作文或读后续写。" });
      return;
    }
    if (!studentName && !studentCode) {
      this.setData({ writingTrendErrorText: "请先填写姓名，或在写作排行里选择一位学生。" });
      return;
    }
    const recentExams = (this.data.examOptions || []).slice(0, 6);
    if (!recentExams.length) {
      this.setData({ writingTrendErrorText: "当前还没有可用于趋势分析的考试。" });
      return;
    }

    this.setData({
      queryingWritingTrend: true,
      writingTrendPoints: [],
      writingTrendStudent: studentName || studentCode,
      writingTrendSummaryText: "",
      writingTrendErrorText: ""
    });

    try {
      const normalizedStudentCode = normalizeTrendIdentity(studentCode);
      const normalizedStudentName = normalizeTrendIdentity(studentName);
      const points = await Promise.all(recentExams.map(async (examName) => {
        const data = buildQuestionScoreRequestData(profile, form, this.data.selectedClassCode, {
          examName,
          studentName,
          examGuid: "",
          ruleGuid: "",
          km: form.km || "语文",
          pageIndex: 1,
          pageSize: 100
        });
        const result = await request("/settings/seven-day-question-scores", {
          method: "POST",
          data
        });
        const rows = buildQuestionScoreRows(result.rows || []);
        const target = rows.find((row) => (
          (normalizedStudentCode && normalizeTrendIdentity(row.studentCode) === normalizedStudentCode) ||
          (normalizedStudentName && normalizeTrendIdentity(row.studentName) === normalizedStudentName)
        ));
        const writingScore = pickWritingScore(target, result.km || form.km || "语文", activeWritingCategory);
        return {
          examName,
          examLabel: shortExamName(examName),
          category: writingScore ? writingScore.category : activeWritingCategory,
          score: writingScore ? writingScore.score : null,
          fullScore: writingScore ? writingScore.fullScore : null,
          scoreText: writingScore ? writingScore.scoreText : "-",
          matched: !!target
        };
      }));
      const validCount = points.filter((point) => point.score !== null && point.score !== undefined).length;
      const matchedCount = points.filter((point) => point.matched).length;
      const writingTrendSummaryText = validCount >= 2
        ? `已识别 ${validCount}/${points.length} 场写作分，连线展示变化。`
        : validCount === 1
          ? `已识别 1/${points.length} 场写作分，历史分数不足，暂不能连成折线。`
          : matchedCount
            ? `已匹配 ${matchedCount}/${points.length} 场学生记录，但未识别到${activeWritingCategory}分。`
            : "最近考试里暂未匹配到该学生记录，请核对姓名或考号。";
      this.setData({ writingTrendPoints: points, writingTrendSummaryText }, () => {
        this.drawWritingTrend(points);
      });
    } catch (error) {
      this.setData({ writingTrendErrorText: error.message || "作文趋势分析失败" });
    } finally {
      this.setData({ queryingWritingTrend: false });
    }
  },

  previewQuestionPaperImages() {
    const preview = this.data.questionPaperPreview;
    const urls = (preview && preview.imageUrls) || [];
    if (!urls.length) {
      wx.showToast({
        title: "当前没有可预览答题卡",
        icon: "none"
      });
      return;
    }
    wx.previewImage({
      current: urls[0],
      urls
    });
  },

  async queryQuestionPaperImages(event) {
    if (questionTaskBusy(this.data)) {
      wx.showToast({ title: "小题分相关任务进行中", icon: "none" });
      return;
    }
    const profile = getApp().globalData.profile || {};
    if (!canQueryQuestionScores(profile)) {
      wx.showToast({
        title: "当前角色没有查询权限",
        icon: "none"
      });
      return;
    }
    const form = this.data.questionScoreForm;
    const dataset = (event && event.currentTarget && event.currentTarget.dataset) || {};
    const studentName = String(dataset.studentName || form.studentName || "").trim();
    const studentCode = String(dataset.studentCode || "").trim();
    if (!form.examName) {
      wx.showToast({
        title: "请先选择考试",
        icon: "none"
      });
      return;
    }
    if (!studentName && !studentCode) {
      wx.showToast({
        title: "请先填写姓名或点学生卡片上的入口",
        icon: "none"
      });
      return;
    }
    this.setData({
      queryingQuestionPapers: true,
      questionPaperPreview: null
    });
    try {
      const data = {
        examName: form.examName,
        studentName,
        studentCode,
        examRuCode: form.examRuCode,
        examGuid: form.examGuid,
        ruleGuid: form.ruleGuid,
        km: form.km || "语文",
        startTime: form.startTime,
        endTime: form.endTime,
        classCode: profile.role === "TEACHER" ? (profile.classCode || "") : this.data.selectedClassCode
      };
      const orgCodes = splitOrgCodes(form.orgCodesText);
      if (profile.role !== "TEACHER" && orgCodes.length) {
        data.orgCodes = orgCodes;
      }
      const result = await request("/settings/seven-day-paper-images", {
        method: "POST",
        data
      });
      const imageUrls = result.imageUrls || [];
      if (!imageUrls.length) {
        wx.showToast({
          title: result.message || "未返回答题卡",
          icon: "none"
        });
        this.setData({ questionPaperPreview: null });
        return;
      }
      this.setData({
        questionPaperPreview: {
          studentName: result.studentName || studentName,
          studentCode: result.resolvedStudentCode || result.studentCode || studentCode,
          km: result.km || form.km || "语文",
          message: result.message || "查询完成",
          imageUrls
        }
      });
      wx.showToast({
        title: "答题卡已返回",
        icon: "success"
      });
    } catch (error) {
      wx.showToast({
        title: error.message || "答题卡查询失败",
        icon: "none"
      });
      this.setData({ questionPaperPreview: null });
    } finally {
      this.setData({ queryingQuestionPapers: false });
    }
  }
});
