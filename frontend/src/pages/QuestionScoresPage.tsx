import { useEffect, useMemo, useRef, useState } from "react";
import { SectionTitle } from "../components/SectionTitle";
import { LoadingState } from "../components/LoadingState";
import { apiFetch, apiPost } from "../lib/api";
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
  studentName: string;
  studentCode: string;
  classCode?: string;
  className?: string;
};

type ScoreItem = {
  examName: string;
};

type QuestionScoreForm = {
  examName: string;
  studentName: string;
  studentCode: string;
  examRuCode: string;
  examGuid: string;
  ruleGuid: string;
  classCode: string;
  orgCodesText: string;
  km: string;
  startTime: string;
  endTime: string;
  pageIndex: number;
  pageSize: number;
  orderBy: string;
};

type SevenDayStatus = {
  grade: string;
  questionScoreOrgCodes: string[] | null;
};

type QuestionScoreResponse = {
  configured: boolean;
  message: string;
  examName?: string;
  studentName?: string;
  examRuCode?: string;
  examGuid?: string;
  ruleGuid?: string;
  classCode?: string;
  orgCodes?: string[];
  km?: string;
  pageIndex?: number;
  pageSize?: number;
  rowCount?: number;
  total?: number | null;
  rows?: Array<Record<string, unknown>>;
  rateAnalysis?: SmallQuestionRateAnalysis | null;
  raw?: unknown;
};

type PaperQueryResponse = {
  configured: boolean;
  message: string;
  examName?: string;
  studentName?: string;
  studentCode?: string;
  resolvedStudentCode?: string;
  classCode?: string;
  km?: string;
  examRuCode?: string;
  examGuid?: string;
  ruleGuid?: string;
  imageUrls?: string[];
};

type SmallQuestionRateItem = {
  th?: string;
  no?: number | null;
  itemType?: string;
  fullScore?: number | null;
  difficulty?: number | null;
  discriminative?: number | null;
  schoolAvg?: number | null;
  schoolRate?: number | null;
  classAvg?: number | null;
  classRate?: number | null;
  targetAvg?: number | null;
  targetRate?: number | null;
  rateGap?: number | null;
  okAndRate?: string;
  errorAndRate?: string;
  level?: string;
  tone?: string;
  analysis?: string;
};

type SmallQuestionRateAnalysis = {
  message?: string;
  subject?: string;
  schoolColumnTitle?: string;
  classColumnTitle?: string;
  targetColumnTitle?: string;
  classMatched?: boolean;
  questionCount?: number | null;
  availableColumns?: string[];
  questions?: SmallQuestionRateItem[];
  weakQuestions?: SmallQuestionRateItem[];
};

type QuestionDetail = {
  type: string;
  score: string;
  fullScore: string;
  answer: string;
};

type QuestionScoreDisplayRow = {
  id: string;
  studentName: string;
  studentCode: string;
  className: string;
  fullScore: string;
  objectiveScore: string;
  subjectiveScore: string;
  questions: QuestionDetail[];
};

type ChoiceOutcome = "right" | "wrong" | "partial";

type ChoicePatternItem = {
  index: number;
  label: string;
  outcome: ChoiceOutcome;
};

type ChoiceDuplicatePair = {
  id: string;
  risk: "critical" | "high" | "watch";
  riskLabel: string;
  toneClass: string;
  leftName: string;
  rightName: string;
  leftMeta: string;
  rightMeta: string;
  similarityText: string;
  comparableCount: number;
  sameCount: number;
  sameNonRightCount: number;
  sameQuestionChips: string[];
  differentQuestionChips: string[];
};

type ChoiceDuplicateAnalysis = {
  hasEnoughQuestions: boolean;
  studentCount: number;
  questionCount: number;
  minQuestionCount: number;
  pairs: ChoiceDuplicatePair[];
  summary: string;
};

type WritingScoreRank = {
  id: string;
  rank: number;
  studentName: string;
  studentCode: string;
  className: string;
  category: string;
  questionLabel: string;
  questionIndex: number;
  score: number;
  fullScore: number | null;
};

type WritingTrendPoint = {
  examName: string;
  category: string;
  score: number | null;
  fullScore: number | null;
  matched: boolean;
};

type WritingTrendTarget = {
  studentName?: string;
  studentCode?: string;
};

type PaperPreview = {
  studentName: string;
  studentCode: string;
  subject: string;
  imageUrls: string[];
  message: string;
};

const DEFAULT_FORM: QuestionScoreForm = {
  examName: "",
  studentName: "",
  studentCode: "",
  examRuCode: "",
  examGuid: "",
  ruleGuid: "",
  classCode: "",
  orgCodesText: "",
  km: "语文",
  startTime: "2026-08-01",
  endTime: "2027-07-31",
  pageIndex: 1,
  pageSize: 100,
  orderBy: "",
};
const QUESTION_SUBJECTS = ["语文", "数学", "英语", "物理", "化学", "生物", "政治", "历史", "地理"];

function classLabel(item: ClassOption) {
  return `${item.className} (${item.classCode})`;
}

function splitOrgCodes(value: string) {
  return value
    .split(/[,，\s]+/)
    .map((item) => item.trim())
    .filter(Boolean);
}

function formatCell(value: unknown): string {
  if (value === null || value === undefined || value === "") {
    return "-";
  }
  if (Array.isArray(value)) {
    return value.map(formatCell).join(" / ");
  }
  if (typeof value === "object") {
    return JSON.stringify(value);
  }
  return String(value);
}

function valueText(value?: number | null) {
  return value === null || value === undefined ? "-" : Number(value).toFixed(2).replace(/\.00$/, "");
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
    .slice(0, 120) || "选择题查重风险表";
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
    @page { size: A4 landscape; margin: 10mm 8mm; }
    body {
      font-family: "Microsoft YaHei", "PingFang SC", Arial, sans-serif;
      font-size: 10pt;
      color: #111827;
      background:
        repeating-linear-gradient(-28deg, transparent 0 120px, rgba(39, 127, 143, 0.08) 120px 122px, transparent 122px 240px),
        url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='360' height='220' viewBox='0 0 360 220'><text x='180' y='112' text-anchor='middle' font-size='28' font-family='Microsoft YaHei,Arial' fill='rgba(20,45,60,0.12)' transform='rotate(-25 180 112)'>7DG成绩分析中心</text></svg>");
    }
    table { width: 100%; border-collapse: collapse; table-layout: fixed; mso-page-orientation: landscape; background: rgba(255, 255, 255, 0.76); }
    th, td { border: 1px solid #9ca3af; padding: 5px 6px; text-align: center; vertical-align: middle; mso-number-format: "\\@"; word-break: break-all; }
    th { background: #e8f0f5; font-weight: 700; }
    td:nth-child(10), td:nth-child(11) { text-align: left; }
  </style>
  <!--[if gte mso 9]>
  <xml>
    <x:ExcelWorkbook>
      <x:ExcelWorksheets>
        <x:ExcelWorksheet>
          <x:Name>选择题查重风险表</x:Name>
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

function signedPercentText(value?: number | null) {
  if (value === null || value === undefined) {
    return "-";
  }
  const prefix = value > 0 ? "+" : "";
  return `${prefix}${valueText(value)}%`;
}

function pickString(row: Record<string, unknown>, fields: string[]) {
  for (const field of fields) {
    const value = row[field];
    if (value !== null && value !== undefined && value !== "") {
      return formatCell(value);
    }
  }
  return "";
}

function parseQuestionDetails(value: unknown): QuestionDetail[] {
  const rawText = formatCell(value);
  if (!rawText || rawText === "-") {
    return [];
  }
  return rawText
    .split(/\s*\/\s*/)
    .map((item) => item.trim())
    .filter(Boolean)
    .map((item, index) => {
      try {
        const parsed = JSON.parse(item) as Record<string, unknown>;
        return {
          type: formatCell(parsed.QuestionType || parsed.questionType || `第 ${index + 1} 题`),
          score: formatCell(parsed.ScoreText || parsed.Score || parsed.score),
          fullScore: formatCell(parsed.FullScore || parsed.fullScore),
          answer: formatCell(parsed.Answer || parsed.answer),
        };
      } catch {
        return {
          type: `第 ${index + 1} 题`,
          score: item,
          fullScore: "-",
          answer: "-",
        };
      }
    });
}

function buildDisplayRows(rows: Array<Record<string, unknown>>): QuestionScoreDisplayRow[] {
  return rows.map((row, index) => {
    const studentName = pickString(row, ["StudentName", "studentName", "Name", "name"]) || `第 ${index + 1} 位学生`;
    const studentCode = pickString(row, ["StudentCode", "studentCode", "Code", "code"]);
    const className = pickString(row, ["ClassName", "className", "OrgName", "orgName"]);
    return {
      id: `${index}-${studentCode || studentName}`,
      studentName,
      studentCode,
      className,
      fullScore: pickString(row, ["FullScore", "fullScore", "TotalScore", "totalScore"]),
      objectiveScore: pickString(row, ["ObjectiveScore", "objectiveScore"]),
      subjectiveScore: pickString(row, ["SubjectiveScore", "subjectiveScore"]),
      questions: parseQuestionDetails(row.ThInfos || row.thInfos || row.QuestionInfos || row.questionInfos),
    };
  });
}

function numericQuestionScore(value: string) {
  const normalized = String(value || "").replace(/[^\d.-]/g, "");
  if (!normalized) {
    return null;
  }
  const score = Number(normalized);
  return Number.isFinite(score) ? score : null;
}

function outcomeLabel(outcome: ChoiceOutcome) {
  if (outcome === "right") {
    return "对";
  }
  if (outcome === "wrong") {
    return "错";
  }
  return "半对";
}

function isObjectiveQuestion(question: QuestionDetail) {
  const text = normalizeText(`${question.type} ${question.answer}`);
  const fullScore = numericQuestionScore(question.fullScore);
  const score = numericQuestionScore(question.score);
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

function questionOutcome(question: QuestionDetail): ChoiceOutcome | null {
  const score = numericQuestionScore(question.score);
  const fullScore = numericQuestionScore(question.fullScore);
  if (score === null) {
    return null;
  }
  if (fullScore !== null && fullScore > 0 && score >= fullScore - 0.0001) {
    return "right";
  }
  if (score <= 0.0001) {
    return "wrong";
  }
  return "partial";
}

function buildChoicePattern(row: QuestionScoreDisplayRow): ChoicePatternItem[] {
  return row.questions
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
        outcome,
      };
    })
    .filter((item): item is ChoicePatternItem => Boolean(item));
}

function summarizeQuestionChips(chips: string[], limit = 18) {
  if (chips.length <= limit) {
    return chips;
  }
  return chips.slice(0, limit).concat(`另 ${chips.length - limit} 题`);
}

function rowMeta(row: QuestionScoreDisplayRow) {
  return [row.className, row.studentCode ? `本场考号 ${row.studentCode}` : ""].filter(Boolean).join(" / ") || "学生信息未返回";
}

function buildChoiceDuplicateAnalysis(rows: QuestionScoreDisplayRow[]): ChoiceDuplicateAnalysis | null {
  if (!rows.length) {
    return null;
  }
  const minQuestionCount = 8;
  const patterns = rows
    .map((row) => ({ row, pattern: buildChoicePattern(row) }))
    .filter((item) => item.pattern.length > 0);
  const questionCount = Math.max(0, ...patterns.map((item) => item.pattern.length));
  const hasEnoughQuestions = questionCount >= minQuestionCount && patterns.length >= 2;

  if (!hasEnoughQuestions) {
    return {
      hasEnoughQuestions,
      studentCount: patterns.length,
      questionCount,
      minQuestionCount,
      pairs: [],
      summary: `当前仅识别到 ${questionCount} 道选择/客观题，至少需要 ${minQuestionCount} 道才做查重。`,
    };
  }

  const pairs: ChoiceDuplicatePair[] = [];
  for (let leftIndex = 0; leftIndex < patterns.length; leftIndex += 1) {
    for (let rightIndex = leftIndex + 1; rightIndex < patterns.length; rightIndex += 1) {
      const left = patterns[leftIndex];
      const right = patterns[rightIndex];
      const rightMap = new Map(right.pattern.map((item) => [item.index, item.outcome]));
      const sameQuestionChips: string[] = [];
      const differentQuestionChips: string[] = [];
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
          sameQuestionChips.push(`${item.label}${outcomeLabel(item.outcome)}`);
        } else {
          differentQuestionChips.push(`${item.label}：${outcomeLabel(item.outcome)} / ${outcomeLabel(rightOutcome)}`);
        }
      });

      if (comparableCount < minQuestionCount || sameNonRightCount < 2) {
        continue;
      }

      const similarity = sameCount / comparableCount;
      let risk: ChoiceDuplicatePair["risk"] | null = null;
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
        leftMeta: rowMeta(left.row),
        rightMeta: rowMeta(right.row),
        similarityText: `${Math.round(similarity * 1000) / 10}%`,
        comparableCount,
        sameCount,
        sameNonRightCount,
        sameQuestionChips: summarizeQuestionChips(sameQuestionChips),
        differentQuestionChips: summarizeQuestionChips(differentQuestionChips, 10),
      });
    }
  }

  const sortedPairs = pairs.sort((left, right) => {
    const weight = { critical: 3, high: 2, watch: 1 };
    if (weight[left.risk] !== weight[right.risk]) {
      return weight[right.risk] - weight[left.risk];
    }
    if (left.similarityText !== right.similarityText) {
      return Number.parseFloat(right.similarityText) - Number.parseFloat(left.similarityText);
    }
    return right.sameNonRightCount - left.sameNonRightCount;
  }).slice(0, 30);

  return {
    hasEnoughQuestions,
    studentCount: patterns.length,
    questionCount,
    minQuestionCount,
    pairs: sortedPairs,
    summary: sortedPairs.length
      ? `发现 ${sortedPairs.length} 组选择题对错高度相似组合，建议结合座位、答题卡和监考记录复核。`
      : `已比较 ${patterns.length} 名学生、${questionCount} 道选择/客观题，暂未发现高相似风险。`,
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
    "不同小题",
  ];
}

function choiceDuplicateExportRows(
  pairs: ChoiceDuplicatePair[],
  examName: string,
  subject: string
): Array<Array<string | number>> {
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
    pair.sameQuestionChips.join("、"),
    pair.differentQuestionChips.length ? pair.differentQuestionChips.join("、") : "完全一样",
  ]);
}

function normalizeText(value: string) {
  return String(value || "")
    .trim()
    .replace(/\s+/g, "")
    .toLowerCase();
}

function questionNumberLabel(index: number, question: QuestionDetail) {
  const type = question.type && question.type !== "-" ? question.type : "";
  return type ? `第 ${index + 1} 题 / ${type}` : `第 ${index + 1} 题`;
}

function explicitWritingCategory(question: QuestionDetail, subject: string) {
  const text = normalizeText(`${question.type} ${question.answer}`);
  const subjectText = normalizeText(subject);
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
  if (subjectText.includes("语文")) {
    if (text.includes("作文") || text.includes("写作") || text.includes("习作")) {
      return "语文作文";
    }
  }
  return "";
}

function fallbackWritingQuestions(row: QuestionScoreDisplayRow, subject: string): WritingScoreRank[] {
  const subjectText = normalizeText(subject);
  const scoredQuestions = row.questions
    .map((question, index) => ({
      question,
      index,
      score: numericQuestionScore(question.score),
      fullScore: numericQuestionScore(question.fullScore),
    }))
    .filter((item) => item.score !== null);

  if (!scoredQuestions.length) {
    return [];
  }

  if (subjectText.includes("语文")) {
    const candidate = [...scoredQuestions]
      .filter((item) => (item.fullScore ?? 0) >= 30)
      .sort((left, right) => (right.fullScore ?? 0) - (left.fullScore ?? 0) || right.index - left.index)[0]
      ?? scoredQuestions[scoredQuestions.length - 1];
    return [toWritingRank(row, candidate.question, candidate.index, "语文作文")];
  }

  if (subjectText.includes("英语")) {
    const writingLike = scoredQuestions.filter((item) => (item.fullScore ?? 0) >= 15);
    const candidates = writingLike.length ? writingLike : scoredQuestions.slice(-2);
    return candidates.slice(-2).map((item, offset, array) => {
      const category = array.length > 1 && offset === array.length - 1 ? "读后续写" : "英语作文";
      return toWritingRank(row, item.question, item.index, category);
    });
  }

  return [];
}

function toWritingRank(
  row: QuestionScoreDisplayRow,
  question: QuestionDetail,
  questionIndex: number,
  category: string
): WritingScoreRank {
  return {
    id: `${row.id}-${category}-${questionIndex}`,
    rank: 0,
    studentName: row.studentName,
    studentCode: row.studentCode,
    className: row.className,
    category,
    questionLabel: questionNumberLabel(questionIndex, question),
    questionIndex,
    score: numericQuestionScore(question.score) ?? 0,
    fullScore: numericQuestionScore(question.fullScore),
  };
}

function writingScoresForRow(row: QuestionScoreDisplayRow, subject: string) {
  const explicitScores = row.questions
    .map((question, index) => {
      const category = explicitWritingCategory(question, subject);
      return category ? toWritingRank(row, question, index, category) : null;
    })
    .filter((item): item is WritingScoreRank => Boolean(item));
  return explicitScores.length ? explicitScores : fallbackWritingQuestions(row, subject);
}

function buildWritingRankings(rows: QuestionScoreDisplayRow[], subject: string) {
  const grouped = new Map<string, WritingScoreRank[]>();
  rows.flatMap((row) => writingScoresForRow(row, subject)).forEach((item) => {
    const list = grouped.get(item.category) ?? [];
    list.push(item);
    grouped.set(item.category, list);
  });

  return Array.from(grouped.entries()).flatMap(([category, items]) => {
    let previousScore: number | null = null;
    let rank = 0;
    return [...items]
      .sort((left, right) => right.score - left.score || left.studentName.localeCompare(right.studentName, "zh-CN"))
      .map((item, index) => {
        if (previousScore === null || item.score !== previousScore) {
          rank = index + 1;
          previousScore = item.score;
        }
        return { ...item, category, rank };
      });
  });
}

function pickWritingScore(row: QuestionScoreDisplayRow | undefined, subject: string, category: string) {
  if (!row) {
    return null;
  }
  const scores = writingScoresForRow(row, subject);
  return scores.find((item) => item.category === category) ?? scores[0] ?? null;
}

function trendScoreText(point: WritingTrendPoint) {
  if (point.score === null || point.score === undefined) {
    return "-";
  }
  return point.fullScore ? `${valueText(point.score)}/${valueText(point.fullScore)}` : valueText(point.score);
}

function shortExamName(value: string) {
  const text = String(value || "").trim();
  const dateMatch = text.match(/^(\d{4})(\d{2})(\d{2})/);
  if (dateMatch) {
    return `${dateMatch[2]}/${dateMatch[3]}`;
  }
  return text.replace(/高[一二三]/g, "").slice(0, 8) || "-";
}

function sortQuestionScoreRows(
  rows: QuestionScoreDisplayRow[],
  questionIndex: number,
  direction: "asc" | "desc"
) {
  return [...rows].sort((left, right) => {
    const leftScore = numericQuestionScore(left.questions[questionIndex]?.score || "");
    const rightScore = numericQuestionScore(right.questions[questionIndex]?.score || "");
    if (leftScore === null && rightScore === null) {
      return `${left.studentName}${left.studentCode}`.localeCompare(`${right.studentName}${right.studentCode}`, "zh-CN");
    }
    if (leftScore === null) {
      return 1;
    }
    if (rightScore === null) {
      return -1;
    }
    if (leftScore !== rightScore) {
      return direction === "desc" ? rightScore - leftScore : leftScore - rightScore;
    }
    return `${left.studentName}${left.studentCode}`.localeCompare(`${right.studentName}${right.studentCode}`, "zh-CN");
  });
}

function buildPayload(form: QuestionScoreForm, profile: StoredProfile | null) {
  const payload: Record<string, unknown> = {
    examName: form.examName.trim(),
    studentName: form.studentName.trim(),
    studentCode: form.studentCode.trim(),
    studentNameOrCode: form.studentCode.trim() || form.studentName.trim(),
    examRuCode: form.examRuCode.trim(),
    examGuid: form.examGuid.trim(),
    ruleGuid: form.ruleGuid.trim(),
    classCode: form.classCode.trim(),
    km: form.km.trim() || "语文",
    startTime: form.startTime.trim(),
    endTime: form.endTime.trim(),
    pageIndex: form.pageIndex,
    pageSize: form.pageSize,
    orderBy: form.orderBy.trim(),
  };
  const orgCodes = splitOrgCodes(form.orgCodesText);
  if (profile?.role !== "TEACHER" && orgCodes.length) {
    payload.orgCodes = orgCodes;
  }
  return payload;
}

export function QuestionScoresPage({ token, profile }: Props) {
  const [form, setForm] = useState<QuestionScoreForm>(DEFAULT_FORM);
  const [classOptions, setClassOptions] = useState<ClassOption[]>([]);
  const [studentOptions, setStudentOptions] = useState<StudentOption[]>([]);
  const [examOptions, setExamOptions] = useState<string[]>([]);
  const [loading, setLoading] = useState(false);
  const [paperLoading, setPaperLoading] = useState(false);
  const [result, setResult] = useState<QuestionScoreResponse | null>(null);
  const [paperPreview, setPaperPreview] = useState<PaperPreview | null>(null);
  const [errorMessage, setErrorMessage] = useState("");
  const [sortQuestionIndex, setSortQuestionIndex] = useState(0);
  const [sortDirection, setSortDirection] = useState<"asc" | "desc">("desc");
  const [writingCategory, setWritingCategory] = useState("");
  const [writingTrend, setWritingTrend] = useState<WritingTrendPoint[]>([]);
  const [writingTrendStudent, setWritingTrendStudent] = useState("");
  const [writingTrendLoading, setWritingTrendLoading] = useState(false);
  const [writingTrendError, setWritingTrendError] = useState("");
  const questionTaskBusyRef = useRef(false);

  useEffect(() => {
    if (!token || (profile?.role !== "ADMIN" && profile?.role !== "DIRECTOR" && profile?.role !== "TEACHER")) {
      return;
    }
    apiFetch<ClassOption[]>("/users/classes", { token })
      .then(setClassOptions)
      .catch(() => setClassOptions([]));
  }, [token, profile?.role]);

  // OrgCodes 默认值由后端按当前年级下发，升年级时前端不需要改动。
  useEffect(() => {
    if (!token || profile?.role === "TEACHER") {
      return;
    }
    apiFetch<SevenDayStatus>("/settings/seven-day-status", { token })
      .then((status) => {
        const codes = status.questionScoreOrgCodes ?? [];
        if (codes.length === 0) {
          return;
        }
        setForm((current) =>
          current.classCode || current.orgCodesText
            ? current
            : { ...current, orgCodesText: codes.join(",") },
        );
      })
      .catch(() => undefined);
  }, [token, profile?.role]);

  useEffect(() => {
    if (profile?.role === "TEACHER" && profile.classCode) {
      setForm((current) => ({ ...current, classCode: profile.classCode ?? "", orgCodesText: "" }));
    }
  }, [profile?.role, profile?.classCode]);

  useEffect(() => {
    if (!token) {
      setStudentOptions([]);
      return;
    }
    const classCode = form.classCode || (profile?.role === "TEACHER" ? profile.classCode ?? "" : "");
    const query = classCode ? `?classCode=${encodeURIComponent(classCode)}` : "";
    apiFetch<StudentOption[]>(`/users/students${query}`, { token })
      .then((students) => setStudentOptions(students || []))
      .catch(() => setStudentOptions([]));
  }, [token, profile?.role, profile?.classCode, form.classCode]);

  useEffect(() => {
    if (!token) {
      setExamOptions([]);
      return;
    }
    const params = new URLSearchParams();
    if (profile?.role === "TEACHER" && profile.classCode) {
      params.set("classCode", profile.classCode);
    } else if ((profile?.role === "ADMIN" || profile?.role === "DIRECTOR") && form.classCode) {
      params.set("classCode", form.classCode);
    }

    let cancelled = false;
    apiFetch<ScoreItem[]>(`/grades/scores${params.toString() ? `?${params.toString()}` : ""}`, { token })
      .then((items) => {
        if (cancelled) {
          return;
        }
        const exams = Array.from(new Set(items.map((item) => item.examName).filter(Boolean))).sort((left, right) =>
          right.localeCompare(left, "zh-CN")
        );
        setExamOptions(exams);
        setForm((current) => ({
          ...current,
          examName: current.examName && exams.includes(current.examName) ? current.examName : exams[0] ?? current.examName,
        }));
      })
      .catch(() => {
        if (!cancelled) {
          setExamOptions([]);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [token, profile?.role, profile?.classCode, form.classCode]);

  const rows = result?.rows ?? [];
  const rateAnalysis = result?.rateAnalysis ?? null;
  const weakRateQuestions = rateAnalysis?.weakQuestions ?? [];
  const displayRows = useMemo(() => buildDisplayRows(rows), [rows]);
  const choiceDuplicateAnalysis = useMemo(() => buildChoiceDuplicateAnalysis(displayRows), [displayRows]);
  const maxQuestionCount = useMemo(
    () => displayRows.reduce((count, row) => Math.max(count, row.questions.length), 0),
    [displayRows]
  );
  const sortedDisplayRows = useMemo(
    () => sortQuestionScoreRows(displayRows, sortQuestionIndex, sortDirection),
    [displayRows, sortQuestionIndex, sortDirection]
  );
  const writingRankings = useMemo(
    () => buildWritingRankings(displayRows, result?.km || form.km),
    [displayRows, result?.km, form.km]
  );
  const writingCategories = useMemo(
    () => Array.from(new Set(writingRankings.map((item) => item.category))),
    [writingRankings]
  );
  const activeWritingCategory = writingCategories.includes(writingCategory)
    ? writingCategory
    : writingCategories[0] ?? "";
  const activeWritingRankings = writingRankings.filter((item) => item.category === activeWritingCategory);
  const canQuery = Boolean(token && form.examName.trim());
  const questionTaskBusy = loading || paperLoading || writingTrendLoading;

  function isQuestionTaskBusy() {
    return questionTaskBusyRef.current || questionTaskBusy;
  }

  function setQuestionTaskBusyError(target: "main" | "writing" = "main") {
    const message = "小题分相关任务进行中，请稍后再试。";
    if (target === "writing") {
      setWritingTrendError(message);
    } else {
      setErrorMessage(message);
    }
  }

  useEffect(() => {
    if (sortQuestionIndex >= maxQuestionCount) {
      setSortQuestionIndex(0);
    }
  }, [maxQuestionCount, sortQuestionIndex]);

  useEffect(() => {
    if (writingCategories.length && !writingCategories.includes(writingCategory)) {
      setWritingCategory(writingCategories[0]);
    }
  }, [writingCategories, writingCategory]);

  async function queryScores() {
    if (!token || !canQuery) {
      return;
    }
    if (isQuestionTaskBusy()) {
      setQuestionTaskBusyError();
      return;
    }
    questionTaskBusyRef.current = true;
    setLoading(true);
    setErrorMessage("");
    setResult(null);
    setWritingTrend([]);
    setWritingTrendError("");
    try {
      const response = await apiPost<QuestionScoreResponse>("/settings/seven-day-question-scores", buildPayload(form, profile), token);
      setResult(response);
      if (!response.configured || (response.message && response.message.includes("失败"))) {
        setErrorMessage(response.message);
      }
    } catch (error) {
      setErrorMessage(error instanceof Error ? error.message : "小题分查询失败");
    } finally {
      questionTaskBusyRef.current = false;
      setLoading(false);
    }
  }

  function clearQuestionResults() {
    setResult(null);
    setPaperPreview(null);
    setWritingTrend([]);
    setWritingTrendError("");
    setErrorMessage("");
  }

  function selectStudent(student: StudentOption) {
    setForm((current) => ({ ...current, studentName: student.studentName, studentCode: student.studentCode || "" }));
    clearQuestionResults();
  }

  function moveStudent(offset: number) {
    if (!studentOptions.length) {
      return;
    }
    const currentIndex = studentOptions.findIndex((student) => student.studentName === form.studentName);
    const nextIndex = currentIndex < 0
      ? (offset > 0 ? 0 : studentOptions.length - 1)
      : (currentIndex + offset + studentOptions.length) % studentOptions.length;
    selectStudent(studentOptions[nextIndex]);
  }

  async function queryWritingTrend(student?: WritingTrendTarget) {
    if (!token) {
      return;
    }
    if (isQuestionTaskBusy()) {
      setQuestionTaskBusyError("writing");
      return;
    }
    const subject = result?.km || form.km;
    const category = activeWritingCategory;
    const studentName = (student?.studentName || form.studentName).trim();
    const studentCode = (student?.studentCode || form.studentCode || "").trim();
    if (!studentName && !studentCode) {
      setWritingTrendError("请先填写姓名，或在作文排行里选择一位学生。");
      return;
    }
    if (!category) {
      setWritingTrendError("当前结果里还没有识别到作文或读后续写题。");
      return;
    }
    const recentExams = examOptions.slice(0, 6);
    if (!recentExams.length) {
      setWritingTrendError("当前还没有可用于趋势分析的考试。");
      return;
    }

    questionTaskBusyRef.current = true;
    setWritingTrendLoading(true);
    setWritingTrendError("");
    setWritingTrend([]);
    setWritingTrendStudent(studentName || studentCode);
    try {
      const normalizedStudentCode = normalizeText(studentCode);
      const normalizedStudentName = normalizeText(studentName);
      const points = await Promise.all(recentExams.map(async (examName) => {
        const trendForm: QuestionScoreForm = {
          ...form,
          examName,
          studentName,
          examGuid: "",
          ruleGuid: "",
          km: subject,
          pageIndex: 1,
          pageSize: 100,
        };
        const response = await apiPost<QuestionScoreResponse>(
          "/settings/seven-day-question-scores",
          buildPayload(trendForm, profile),
          token
        );
        const trendRows = buildDisplayRows(response.rows ?? []);
        const target = trendRows.find((row) => (
          (normalizedStudentCode && normalizeText(row.studentCode) === normalizedStudentCode) ||
          (normalizedStudentName && normalizeText(row.studentName) === normalizedStudentName)
        ));
        const writingScore = pickWritingScore(target, response.km || subject, category);
        return {
          examName,
          category: writingScore?.category || category,
          score: writingScore?.score ?? null,
          fullScore: writingScore?.fullScore ?? null,
          matched: Boolean(target),
        };
      }));
      setWritingTrend(points);
    } catch (error) {
      setWritingTrendError(error instanceof Error ? error.message : "作文趋势分析失败");
    } finally {
      questionTaskBusyRef.current = false;
      setWritingTrendLoading(false);
    }
  }

  async function queryPaperImages(student?: { studentName?: string; studentCode?: string }) {
    if (!token || !form.examName.trim()) {
      return;
    }
    if (isQuestionTaskBusy()) {
      setQuestionTaskBusyError();
      return;
    }
    const studentName = (student?.studentName ?? form.studentName).trim();
    const studentCode = (student?.studentCode ?? form.studentCode ?? "").trim();
    if (!studentName && !studentCode) {
      setErrorMessage("请先填写姓名，或在结果列表中点击某位学生的答题卡");
      return;
    }
    questionTaskBusyRef.current = true;
    setPaperLoading(true);
    setErrorMessage("");
    try {
      const response = await apiPost<PaperQueryResponse>("/settings/seven-day-paper-images", {
        examName: form.examName.trim(),
        studentName,
        studentCode,
        examRuCode: result?.examRuCode || form.examRuCode.trim(),
        examGuid: result?.examGuid || form.examGuid.trim(),
        ruleGuid: result?.ruleGuid || form.ruleGuid.trim(),
        classCode: form.classCode.trim(),
        orgCodes: splitOrgCodes(form.orgCodesText),
        km: form.km.trim() || "语文",
        startTime: form.startTime.trim(),
        endTime: form.endTime.trim(),
      }, token);
      const imageUrls = response.imageUrls ?? [];
      if (!imageUrls.length) {
        setErrorMessage(response.message || "七天未返回该学生该科答题卡图片");
        setPaperPreview(null);
        return;
      }
      setPaperPreview({
        studentName: response.studentName || studentName,
        studentCode: response.resolvedStudentCode || response.studentCode || studentCode,
        subject: response.km || form.km || "语文",
        imageUrls,
        message: response.message || "查询完成",
      });
    } catch (error) {
      setErrorMessage(error instanceof Error ? error.message : "答题卡查询失败");
      setPaperPreview(null);
    } finally {
      questionTaskBusyRef.current = false;
      setPaperLoading(false);
    }
  }

  function exportChoiceDuplicateTable() {
    const pairs = choiceDuplicateAnalysis?.pairs ?? [];
    if (!pairs.length) {
      setErrorMessage("当前没有可导出的选择题查重风险记录。");
      return;
    }
    const subject = result?.km || form.km || "-";
    const examName = result?.examName || form.examName || "-";
    downloadExcelTable(
      `${examName}_${subject}_选择题查重风险表`,
      choiceDuplicateExportHeaders(),
      choiceDuplicateExportRows(pairs, examName, subject)
    );
  }

  return (
    <div className="page-stack">
      <section className="glass section">
        <SectionTitle
          eyebrow="Question Scores"
          title="七天小题分查询"
          description={result ? `${form.examName} · 共 ${result.rowCount ?? rows.length} 条结果` : `可选考试 ${examOptions.length} 场`}
        />

        <div className="question-score-editor glass-subtle">
          <label>
            考试名称
            <select value={form.examName} onChange={(event) => { setForm({ ...form, examName: event.target.value, examGuid: "", ruleGuid: "", studentCode: "" }); clearQuestionResults(); }}>
              {examOptions.length ? null : <option value={form.examName}>{form.examName || "暂无考试"}</option>}
              {examOptions.map((examName) => (
                <option key={examName} value={examName}>{examName}</option>
              ))}
            </select>
          </label>
          <label>
            班级
            <select
              value={form.classCode}
              onChange={(event) => { setForm({ ...form, classCode: event.target.value, orgCodesText: event.target.value ? "" : form.orgCodesText, studentName: "", studentCode: "", examGuid: "", ruleGuid: "" }); clearQuestionResults(); }}
              disabled={profile?.role === "TEACHER"}
            >
              <option value="">{profile?.role === "TEACHER" ? "当前老师班级" : "全年级 / 全部"}</option>
              {classOptions.map((item) => (
                <option key={item.id} value={item.classCode}>{classLabel(item)}</option>
              ))}
            </select>
          </label>
          <label>
            学生
            <select
              value={form.studentName}
              onChange={(event) => {
                const student = studentOptions.find((item) => item.studentName === event.target.value);
                if (student) {
                  selectStudent(student);
                } else {
                  setForm({ ...form, studentName: event.target.value, studentCode: "" });
                  clearQuestionResults();
                }
              }}
            >
              <option value="">全部学生 / 可手动输入</option>
              {studentOptions.map((student, index) => (
                <option key={`${student.studentCode || student.studentName}-${index}`} value={student.studentName}>
                  {student.studentName}{student.studentCode ? ` / ${student.studentCode}` : ""}
                </option>
              ))}
            </select>
            <input value={form.studentName} onChange={(event) => { setForm({ ...form, studentName: event.target.value, studentCode: "" }); clearQuestionResults(); }} placeholder="输入姓名" />
          </label>
	          <label>
	            科目
            <select value={form.km} onChange={(event) => { setForm({ ...form, km: event.target.value }); clearQuestionResults(); }}>
	              {QUESTION_SUBJECTS.map((subject) => (
	                <option key={subject} value={subject}>{subject}</option>
	              ))}
	            </select>
	          </label>
	          <details className="question-score-advanced">
	            <summary>高级参数</summary>
	            <div className="question-score-advanced-grid">
	              <label>
	                页码
                <input
                  type="number"
                  value={form.pageIndex}
                  onChange={(event) => setForm({ ...form, pageIndex: Math.max(1, Number(event.target.value || 1)) })}
                />
              </label>
              <label>
                每页条数
                <input
                  type="number"
                  value={form.pageSize}
                  onChange={(event) => setForm({ ...form, pageSize: Math.max(1, Math.min(100, Number(event.target.value || 10))) })}
                />
              </label>
              <label>
                examRuCode
                <input value={form.examRuCode} onChange={(event) => setForm({ ...form, examRuCode: event.target.value })} placeholder="默认使用学校代码" />
              </label>
              <label>
                examGuid
                <input value={form.examGuid} onChange={(event) => setForm({ ...form, examGuid: event.target.value })} placeholder="留空按考试名称自动查找" />
              </label>
              <label>
                ruleGuid
                <input value={form.ruleGuid} onChange={(event) => setForm({ ...form, ruleGuid: event.target.value })} placeholder="留空自动取原始分规则" />
              </label>
              <label>
                OrgCodes
                <input
                  value={form.orgCodesText}
                  onChange={(event) => setForm({ ...form, orgCodesText: event.target.value, classCode: "" })}
                  disabled={profile?.role === "TEACHER"}
                  placeholder="G119,G125,G122"
                />
              </label>
              <label>
                开始日期
                <input value={form.startTime} onChange={(event) => setForm({ ...form, startTime: event.target.value })} placeholder="2026-08-01" />
              </label>
              <label>
                结束日期
                <input value={form.endTime} onChange={(event) => setForm({ ...form, endTime: event.target.value })} placeholder="2027-07-31" />
              </label>
              <label>
                排序
                <input value={form.orderBy} onChange={(event) => setForm({ ...form, orderBy: event.target.value })} placeholder="可留空" />
              </label>
            </div>
          </details>
          <div className="question-score-actions">
            <button type="button" className="ghost-action" onClick={() => moveStudent(-1)} disabled={!studentOptions.length || questionTaskBusy}>上一位</button>
            <button type="button" className="ghost-action" onClick={() => moveStudent(1)} disabled={!studentOptions.length || questionTaskBusy}>下一位</button>
            <button type="button" onClick={queryScores} disabled={!canQuery || questionTaskBusy}>
              {loading ? "查询中..." : "查询小题分"}
            </button>
            <button
              type="button"
              className="ghost-action"
              onClick={() => void queryPaperImages()}
              disabled={!token || questionTaskBusy || (!form.studentName.trim() && !displayRows.length)}
            >
              {paperLoading ? "查询答题卡中..." : "查询答题卡"}
            </button>
            <button type="button" className="ghost-action" onClick={() => setForm(DEFAULT_FORM)} disabled={questionTaskBusy}>
              恢复示例
            </button>
          </div>
          {errorMessage ? <div className="error-text">{errorMessage}</div> : null}
          {result ? (
            <small className="search-summary">
              {result.message} / 考试 {result.examName || form.examName} / 科目 {result.km || form.km} / OrgCodes {(result.orgCodes || []).join("、") || "-"}
              {result.total ? ` / 总数 ${result.total}` : ""}
            </small>
          ) : null}
          {paperPreview ? (
            <div className="question-paper-preview glass-subtle">
              <div className="question-paper-head">
	                <div>
	                  <strong>{paperPreview.studentName}</strong>
	                  <span>{[paperPreview.studentCode ? `本场考号 ${paperPreview.studentCode}` : "", paperPreview.subject].filter(Boolean).join(" / ")}</span>
	                </div>
                <small>{paperPreview.message}</small>
              </div>
              <div className="question-paper-links">
                {paperPreview.imageUrls.map((url, index) => (
                  <a key={`${url}-${index}`} href={url} target="_blank" rel="noreferrer">
                    答题卡 {index + 1}
                  </a>
                ))}
              </div>
              <div className="question-paper-grid">
                {paperPreview.imageUrls.map((url, index) => (
                  <a key={`${url}-preview-${index}`} href={url} target="_blank" rel="noreferrer" className="question-paper-image">
                    <img src={url} alt={`${paperPreview.studentName} ${paperPreview.subject} 答题卡 ${index + 1}`} loading="lazy" />
                  </a>
                ))}
              </div>
            </div>
          ) : null}
        </div>

        {displayRows.length || rateAnalysis ? (
          <div className="question-score-results">
            {rateAnalysis ? (
              <section className="question-rate-panel glass-subtle">
                <div className="question-rate-head">
                  <div>
                    <h3>得分率分析</h3>
                    <p>{rateAnalysis.message || "已拉取七天小题得分率。"}</p>
                  </div>
                  <div className="question-rate-meta">
                    <span>{rateAnalysis.subject || result?.km || form.km}</span>
                    <span>{rateAnalysis.targetColumnTitle || "全校"}</span>
                    <span>{rateAnalysis.questionCount ?? rateAnalysis.questions?.length ?? 0} 题</span>
                  </div>
                </div>
                {weakRateQuestions.length ? (
                  <div className="question-rate-grid">
                    {weakRateQuestions.map((item, index) => (
                      <article className={`question-rate-card tone-${item.tone || "neutral"}`} key={`${item.th || item.no || index}-${index}`}>
                        <div className="question-rate-card-head">
                          <strong>第 {item.th || item.no || index + 1} 题</strong>
                          <em>{item.level || "得分率"}</em>
                        </div>
                        <div className="question-rate-value">{valueText(item.targetRate)}%</div>
                        <div className="question-rate-data">
                          <span>均分 {valueText(item.targetAvg)} / {valueText(item.fullScore)}</span>
                          <span>全校 {valueText(item.schoolRate)}%</span>
                          {rateAnalysis.classMatched ? <span>差值 {signedPercentText(item.rateGap)}</span> : null}
                        </div>
                        <p>{item.analysis}</p>
                      </article>
                    ))}
                  </div>
                ) : (
                  <div className="muted">七天暂未返回可排序的得分率题目。</div>
                )}
              </section>
            ) : null}

            {choiceDuplicateAnalysis ? (
              <section className="choice-duplicate-panel glass-subtle">
                <div className="choice-duplicate-head">
                  <div>
                    <h3>选择题对错查重</h3>
                    <p>{choiceDuplicateAnalysis.summary}</p>
                  </div>
                  <div className="choice-duplicate-side">
                    <div className="question-rate-meta">
                      <span>{choiceDuplicateAnalysis.studentCount} 人</span>
                      <span>{choiceDuplicateAnalysis.questionCount} 题</span>
                      <span>{result?.km || form.km}</span>
                    </div>
                    <button
                      type="button"
                      className="ghost-action choice-export-button"
                      onClick={exportChoiceDuplicateTable}
                      disabled={!choiceDuplicateAnalysis.pairs.length}
                    >
                      导出风险表
                    </button>
                  </div>
                </div>
                {choiceDuplicateAnalysis.hasEnoughQuestions ? (
                  choiceDuplicateAnalysis.pairs.length ? (
                    <div className="choice-risk-list">
                      {choiceDuplicateAnalysis.pairs.map((pair) => (
                        <article className={`choice-risk-card ${pair.toneClass}`} key={pair.id}>
                          <div className="choice-risk-top">
                            <em>{pair.riskLabel}</em>
                            <strong>{pair.leftName} / {pair.rightName}</strong>
                            <span>相似度 {pair.similarityText}</span>
                          </div>
                          <div className="choice-risk-meta">
                            <span>{pair.leftMeta}</span>
                            <span>{pair.rightMeta}</span>
                            <span>同对错 {pair.sameCount}/{pair.comparableCount} 题</span>
                            <span>同错/半对 {pair.sameNonRightCount} 题</span>
                          </div>
                          <div className="choice-risk-questions">
                            <strong>相似小题</strong>
                            <div>
                              {pair.sameQuestionChips.map((chip) => <span className="match" key={`${pair.id}-${chip}`}>{chip}</span>)}
                            </div>
                          </div>
                          {pair.differentQuestionChips.length ? (
                            <div className="choice-risk-questions muted-questions">
                              <strong>不同小题</strong>
                              <div>
                                {pair.differentQuestionChips.map((chip) => <span key={`${pair.id}-${chip}`}>{chip}</span>)}
                              </div>
                            </div>
                          ) : (
                            <div className="choice-risk-questions muted-questions">
                              <strong>不同小题</strong>
                              <div><span>完全一样</span></div>
                            </div>
                          )}
                        </article>
                      ))}
                    </div>
                  ) : (
                    <div className="muted">本次未发现选择题对错高度相似组合。</div>
                  )
                ) : (
                  <div className="muted">选择/客观题数量不足，暂不生成风险判断。</div>
                )}
              </section>
            ) : null}

            {writingRankings.length ? (
              <section className="writing-score-panel glass-subtle">
                <div className="writing-score-head">
                  <div>
                    <h3>作文与读后续写排行</h3>
                    <p>从当前小题分明细中识别写作题，按本班得分自动排名；英语会优先识别作文和读后续写。</p>
                  </div>
                  <div className="writing-score-tabs" role="tablist" aria-label="写作题分类">
                    {writingCategories.map((category) => (
                      <button
                        type="button"
                        className={category === activeWritingCategory ? "active" : ""}
                        key={category}
                        onClick={() => setWritingCategory(category)}
                      >
                        {category}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="writing-score-summary">
                  <span>{activeWritingCategory || "写作题"}</span>
                  <strong>{activeWritingRankings.length}</strong>
                  <small>{activeWritingRankings[0] ? `最高 ${valueText(activeWritingRankings[0].score)} 分` : "等待数据"}</small>
                  <button
                    type="button"
                    className="ghost-action"
                    onClick={() => void queryWritingTrend()}
                    disabled={questionTaskBusy}
                  >
                    {writingTrendLoading ? "分析中..." : "按姓名看趋势"}
                  </button>
                </div>

                <div className="writing-rank-list">
                  {activeWritingRankings.slice(0, 60).map((item) => (
                    <article className="writing-rank-row" key={item.id}>
                      <div className="writing-rank-no">#{item.rank}</div>
                      <div className="writing-rank-main">
                        <strong>{item.studentName}</strong>
                        <span>{[item.className, item.studentCode ? `本场考号 ${item.studentCode}` : "", item.questionLabel].filter(Boolean).join(" / ")}</span>
                      </div>
                      <div className="writing-rank-score">
                        <strong>{valueText(item.score)}</strong>
                        <span>{item.fullScore ? `/${valueText(item.fullScore)}` : ""}</span>
                      </div>
                      <button
                        type="button"
                        className="ghost-action"
                        onClick={() => void queryWritingTrend({
                          studentName: item.studentName,
                          studentCode: item.studentCode,
                        })}
                        disabled={questionTaskBusy}
                      >
                        趋势
                      </button>
                    </article>
                  ))}
                </div>

                {writingTrendError ? <div className="error-text">{writingTrendError}</div> : null}
                {writingTrend.length ? (
                  <WritingTrendChart
                    points={writingTrend}
                    studentName={writingTrendStudent}
                    category={activeWritingCategory}
                  />
                ) : null}
              </section>
            ) : displayRows.length && (form.km.includes("语文") || form.km.includes("英语")) ? (
              <div className="writing-score-panel glass-subtle">
                <div className="muted">当前返回的小题明细里暂未识别到作文或读后续写；可查看原始响应确认题型字段。</div>
              </div>
            ) : null}

            {maxQuestionCount ? (
              <div className="question-score-sorter glass-subtle">
                <label>
                  排序小题
                  <select value={sortQuestionIndex} onChange={(event) => setSortQuestionIndex(Number(event.target.value || 0))}>
                    {Array.from({ length: maxQuestionCount }, (_, index) => (
                      <option key={index} value={index}>第 {index + 1} 题</option>
                    ))}
                  </select>
                </label>
                <label>
                  名单排序
                  <select value={sortDirection} onChange={(event) => setSortDirection(event.target.value === "asc" ? "asc" : "desc")}>
                    <option value="desc">高到低</option>
                    <option value="asc">低到高</option>
                  </select>
                </label>
                <span>按第 {sortQuestionIndex + 1} 题得分排序，未返回该题分数的学生排在后面。</span>
              </div>
            ) : null}
            {sortedDisplayRows.map((row) => (
              <article className="question-score-card glass-subtle" key={row.id}>
                <div className="question-score-card-head">
	                <div>
	                  <strong>{row.studentName}</strong>
	                  <span>{[row.className, row.studentCode ? `本场考号 ${row.studentCode}` : ""].filter(Boolean).join(" / ") || "学生信息未返回"}</span>
	                </div>
                  <div className="question-score-total">{row.fullScore || "-"}</div>
                </div>
                <div className="question-score-metrics">
                  <span>客观分 {row.objectiveScore || "-"}</span>
                  <span>主观分 {row.subjectiveScore || "-"}</span>
                </div>
                <div className="question-score-inline-actions">
                  <button type="button" className="ghost-action" onClick={() => void queryPaperImages(row)} disabled={questionTaskBusy}>
                    {paperLoading ? "查询答题卡中..." : "查看答题卡"}
                  </button>
                </div>
                {row.questions.length ? (
                  <div className="question-detail-grid">
                    {row.questions.map((item, index) => (
                      <div className="question-detail-item" key={`${row.id}-${index}`}>
                        <strong>{index + 1}</strong>
                        <span>{item.score}/{item.fullScore}</span>
                        <small>{item.type}{item.answer !== "-" ? ` / 答案 ${item.answer}` : ""}</small>
                      </div>
                    ))}
                  </div>
                ) : (
                  <div className="muted">七天接口没有返回可拆分的小题详情。</div>
                )}
              </article>
            ))}
          </div>
        ) : (
          <div className="glass-subtle empty-state">
            {loading ? <LoadingState label="小题分查询中" /> : result ? "七天接口没有返回可展示的行数据，可展开 raw 响应继续核对字段。" : "填写参数后点击查询。"}
          </div>
        )}

        {result?.raw ? (
          <details className="raw-json glass-subtle">
            <summary>查看七天原始响应</summary>
            <pre>{JSON.stringify(result.raw, null, 2)}</pre>
          </details>
        ) : null}
      </section>
    </div>
  );
}

function WritingTrendChart({
  points,
  studentName,
  category,
}: {
  points: WritingTrendPoint[];
  studentName: string;
  category: string;
}) {
  const validScores = points
    .map((point) => point.score)
    .filter((score): score is number => score !== null && score !== undefined);
  const matchedCount = points.filter((point) => point.matched).length;
  const trendHint = validScores.length >= 2
    ? `已识别 ${validScores.length}/${points.length} 场写作分，连线展示变化。`
    : validScores.length === 1
      ? `已识别 1/${points.length} 场写作分，历史分数不足，暂不能连成折线。`
      : matchedCount
        ? `已匹配 ${matchedCount}/${points.length} 场学生记录，但未识别到${category}分。`
        : "最近考试里暂未匹配到该学生记录，请核对姓名或考号。";
  const maxFullScore = Math.max(
    ...points.map((point) => point.fullScore ?? 0),
    ...validScores,
    1
  );
  const width = 720;
  const height = 240;
  const paddingX = 46;
  const paddingTop = 30;
  const paddingBottom = 44;
  const step = points.length > 1 ? (width - paddingX * 2) / (points.length - 1) : 0;
  const plotted = points.map((point, index) => {
    const x = points.length > 1 ? paddingX + index * step : width / 2;
    const score = point.score ?? 0;
    const y = height - paddingBottom - (score / maxFullScore) * (height - paddingTop - paddingBottom);
    return { ...point, x, y, hasScore: point.score !== null && point.score !== undefined };
  });
  const scoredPoints = plotted.filter((point) => point.hasScore);
  const path = scoredPoints.length > 1 ? scoredPoints
    .map((point, index) => `${index === 0 ? "M" : "L"} ${point.x.toFixed(1)} ${point.y.toFixed(1)}`)
    .join(" ") : "";

  return (
    <div className="writing-trend-card">
      <div className="writing-trend-head">
        <div>
          <strong>{studentName || "个人"} {category}趋势</strong>
          <span>{trendHint}</span>
        </div>
        <small>满分参考 {valueText(maxFullScore)}</small>
      </div>
      <svg className="writing-trend-chart" viewBox={`0 0 ${width} ${height}`} role="img" aria-label={`${studentName}${category}趋势折线图`}>
        <line x1={paddingX} y1={height - paddingBottom} x2={width - paddingX} y2={height - paddingBottom} />
        <line x1={paddingX} y1={paddingTop} x2={paddingX} y2={height - paddingBottom} />
        {path ? <path d={path} /> : null}
        {plotted.map((point) => (
          <g key={point.examName}>
            <title>{point.examName}</title>
            {point.hasScore && scoredPoints.length === 1 ? (
              <line className="single-score-marker" x1={point.x - 16} y1={point.y} x2={point.x + 16} y2={point.y} />
            ) : null}
            <circle className={point.hasScore ? "" : "empty"} cx={point.x} cy={point.hasScore ? point.y : height - paddingBottom} r={5} />
            <text className="exam-label" x={point.x} y={height - 14} textAnchor="middle">{shortExamName(point.examName)}</text>
            <text className="score-label" x={point.x} y={(point.hasScore ? point.y : height - paddingBottom) - 11} textAnchor="middle">{trendScoreText(point)}</text>
          </g>
        ))}
      </svg>
    </div>
  );
}
