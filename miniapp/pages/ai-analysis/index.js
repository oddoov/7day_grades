const { request } = require("../../utils/request");

const SUBJECTS = ["语文", "数学", "英语", "物理", "化学", "生物", "历史", "政治", "地理"];
const SCOPE_OPTIONS = ["班级分析", "学生分析"];

function classLabel(item = {}) {
  const className = String(item.className || "").trim();
  const classCode = String(item.classCode || "").trim();
  return className && classCode ? `${className} (${classCode})` : (className || classCode);
}

function formatValue(value) {
  if (value === null || value === undefined || value === "") {
    return "-";
  }
  const number = Number(value);
  if (!Number.isFinite(number)) {
    return value;
  }
  return Number.isInteger(number) ? `${number}` : number.toFixed(2).replace(/\.00$/, "");
}

function canUseAi(profile = {}) {
  return ["ADMIN", "DIRECTOR", "TEACHER"].includes(profile.role)
    && (profile.role === "ADMIN" || profile.featurePermissions === undefined || (profile.featurePermissions || []).includes("AI_ANALYSIS"));
}

function canSwitchClass(profile = {}) {
  return profile.role === "ADMIN" || profile.role === "DIRECTOR";
}

function splitMarkdown(markdown = "") {
  return String(markdown || "")
    .split(/\n(?=##\s+)/)
    .map((block) => {
      const lines = block.trim().split("\n").filter(Boolean);
      return {
        title: (lines[0] || "AI 建议").replace(/^##\s*/, ""),
        lines: lines.slice(1).map((line) => line.replace(/^[-*]\s*/, ""))
      };
    })
    .filter((block) => block.title || block.lines.length);
}

function mergeAnswerSheetNotes(answerSheets = [], currentNotes = {}) {
  const next = { ...(currentNotes || {}) };
  (answerSheets || []).forEach((item) => {
    const subject = String(item.subject || "").trim();
    if (!subject) {
      return;
    }
    if (!next[subject] && item.note) {
      next[subject] = String(item.note || "").trim();
    }
  });
  return next;
}

function compactAnswerSheetNotes(notes = {}) {
  return Object.keys(notes || {}).reduce((result, key) => {
    const value = String(notes[key] || "").trim();
    if (value) {
      result[key] = value;
    }
    return result;
  }, {});
}

function updateAnswerSheetInResult(result = {}, subject, patch = {}) {
  const evidence = result.evidence || {};
  return {
    ...result,
    evidence: {
      ...evidence,
      answerSheets: (evidence.answerSheets || []).map((item) => (
        item.subject === subject ? { ...item, ...patch } : item
      ))
    }
  };
}

function decorateResult(result = {}, notesBySubject = {}) {
  const evidence = result.evidence || {};
  return {
    ...result,
    markdownBlocks: splitMarkdown(result.markdown),
    classAverageText: formatValue(evidence.classTotalAverage),
    schoolAverageText: formatValue(evidence.schoolTotalAverage),
    studentCountText: evidence.studentCount || 0,
    classWeakSubjectsText: (evidence.classWeakSubjects || []).join("、"),
    selectedWeakSubjectsText: (evidence.selectedStudentWeakSubjects || []).join("、"),
    subjectEvaluations: (evidence.subjectEvaluations || []).map((item) => ({
      ...item,
      toneClass: `tone-${item.tone || "neutral"}`,
      focusClass: item.focus ? "focus" : ""
    })),
    subjectStats: (evidence.subjectStats || []).map((item) => ({
      ...item,
      averageText: formatValue(item.average),
      schoolAverageText: formatValue(item.schoolAverage),
      minText: formatValue(item.min),
      maxText: formatValue(item.max)
    })),
    weakQuestions: (((evidence.questionScores || {}).weakQuestions) || []).map((item) => ({
      ...item,
      scoreText: `${formatValue(item.averageScore)}/${formatValue(item.fullScore)}`,
      rateText: item.averageRate ? `${Math.round(Number(item.averageRate) * 100)}%` : "-"
    })),
    rateAnalysis: {
      ...((evidence.questionScores || {}).rateAnalysis || {}),
      weakQuestions: ((((evidence.questionScores || {}).rateAnalysis || {}).weakQuestions) || []).map((item) => ({
        ...item,
        toneClass: `tone-${item.tone || "neutral"}`,
        targetRateText: `${formatValue(item.targetRate)}%`,
        targetAvgText: `${formatValue(item.targetAvg)}/${formatValue(item.fullScore)}`,
        gapText: item.rateGap === null || item.rateGap === undefined
          ? "-"
          : `${Number(item.rateGap) > 0 ? "+" : ""}${formatValue(item.rateGap)}%`
      }))
    },
    answerSheets: (evidence.answerSheets || []).map((item) => ({
      ...item,
      firstImageUrl: (item.imageUrls || [])[0] || "",
      imageCount: (item.imageUrls || []).length,
      displayNote: notesBySubject[item.subject] !== undefined
        ? notesBySubject[item.subject]
        : (item.note || ""),
      aiVisionSummary: item.aiVisionSummary || "",
      aiVisionStatus: item.aiVisionStatus || ""
    })),
    warnings: evidence.dataWarnings || []
  };
}

Page({
  data: {
    profile: null,
    canUseAi: false,
    canSwitchClass: false,
    loading: true,
    analyzing: false,
    scopeOptions: SCOPE_OPTIONS,
    scopeIndex: 0,
    scope: "CLASS",
    classes: [],
    classLabels: [],
    classIndex: 0,
    classCode: "",
    exams: [],
    examIndex: 0,
    examName: "",
    students: [],
    studentLabels: [],
    studentIndex: 0,
    studentCode: "",
    studentName: "",
    subjects: SUBJECTS,
    subjectIndex: 0,
    questionSubject: "语文",
    includeQuestionScores: true,
    teacherFocus: "",
    answerSheetNote: "",
    answerSheetNotes: {},
    rawResult: null,
    result: null,
    resultMessage: "",
    resultTone: "info",
    visionAnalyzingSubject: ""
  },

  onLoad() {
    if (wx.showShareMenu) {
      wx.showShareMenu({
        withShareTicket: true,
        menus: ["shareAppMessage", "shareTimeline"]
      });
    }
  },

  onShareAppMessage() {
    return {
      title: "FUTSU AI 成绩分析",
      path: "/pages/ai-analysis/index"
    };
  },

  onShareTimeline() {
    return {
      title: "FUTSU AI 成绩分析",
      query: ""
    };
  },

  onShow() {
    const app = getApp();
    if (!app.globalData.token) {
      wx.reLaunch({ url: "/pages/login/index" });
      return;
    }
    const profile = app.globalData.profile || {};
    this.setData({
      profile,
      canUseAi: canUseAi(profile),
      canSwitchClass: canSwitchClass(profile),
      classCode: profile.role === "TEACHER" ? (profile.classCode || "") : this.data.classCode
    });
    this.loadOptions();
  },

  async loadOptions() {
    if (!this.data.canUseAi) {
      this.setData({ loading: false });
      return;
    }
    this.setData({ loading: true, resultMessage: "", resultTone: "info" });
    try {
      const path = this.data.classCode ? `/ai-analysis/options?classCode=${encodeURIComponent(this.data.classCode)}` : "/ai-analysis/options";
      const options = await request(path);
      const classes = options.classes || [];
      const classCode = this.data.classCode || (classes[0] || {}).classCode || "";
      const classIndex = Math.max(0, classes.findIndex((item) => item.classCode === classCode));
      const exams = options.examNames || [];
      const examName = this.data.examName && exams.includes(this.data.examName) ? this.data.examName : (exams[0] || "");
      const students = options.students || [];
      const subjects = options.subjects && options.subjects.length ? options.subjects : SUBJECTS;
      this.setData({
        classes,
        classLabels: classes.map(classLabel),
        classCode,
        classIndex,
        exams,
        examName,
        examIndex: Math.max(0, exams.indexOf(examName)),
        students,
        studentLabels: students.map((item) => `${item.studentName} / ${item.studentCode}`),
        subjects,
        questionSubject: subjects.includes(this.data.questionSubject) ? this.data.questionSubject : subjects[0],
        subjectIndex: Math.max(0, subjects.indexOf(this.data.questionSubject)),
        answerSheetNote: (this.data.answerSheetNotes || {})[subjects.includes(this.data.questionSubject) ? this.data.questionSubject : subjects[0]] || ""
      });
    } catch (error) {
      this.setData({
        resultMessage: error.message || "AI 分析选项加载失败",
        resultTone: "failed"
      });
    } finally {
      this.setData({ loading: false });
    }
  },

  onScopeChange(event) {
    const scopeIndex = Number(event.detail.value || 0);
    this.setData({
      scopeIndex,
      scope: scopeIndex === 1 ? "STUDENT" : "CLASS"
    });
  },

  onClassChange(event) {
    const classIndex = Number(event.detail.value || 0);
    const selected = this.data.classes[classIndex] || {};
    this.setData({
      classIndex,
      classCode: selected.classCode || "",
      students: [],
      studentLabels: [],
      studentCode: "",
      studentName: "",
      rawResult: null,
      result: null,
      resultMessage: "",
      resultTone: "info"
    });
    this.loadOptions();
  },

  onExamChange(event) {
    const examIndex = Number(event.detail.value || 0);
    this.setData({
      examIndex,
      examName: this.data.exams[examIndex] || "",
      rawResult: null,
      result: null,
      resultMessage: "",
      resultTone: "info"
    });
  },

  onStudentChange(event) {
    const studentIndex = Number(event.detail.value || 0);
    const selected = this.data.students[studentIndex] || {};
    this.setData({
      studentIndex,
      studentCode: selected.studentCode || "",
      studentName: selected.studentName || ""
    });
  },

  moveStudent(offset) {
    const students = this.data.students || [];
    if (!students.length) {
      return;
    }
    const currentIndex = students.findIndex((item) => item.studentCode === this.data.studentCode);
    const nextIndex = currentIndex < 0
      ? (offset > 0 ? 0 : students.length - 1)
      : (currentIndex + offset + students.length) % students.length;
    const selected = students[nextIndex] || {};
    this.setData({
      studentIndex: nextIndex,
      studentCode: selected.studentCode || "",
      studentName: selected.studentName || "",
      rawResult: null,
      result: null,
      resultMessage: "",
      resultTone: "info"
    });
  },

  previousStudent() {
    this.moveStudent(-1);
  },

  nextStudent() {
    this.moveStudent(1);
  },

  onSubjectChange(event) {
    const nextSubject = this.data.subjects[Number(event.detail.value || 0)] || "语文";
    const subjectIndex = Number(event.detail.value || 0);
    this.setData({
      subjectIndex,
      questionSubject: nextSubject,
      answerSheetNote: (this.data.answerSheetNotes || {})[nextSubject] || "",
      rawResult: null,
      result: null,
      resultMessage: "",
      resultTone: "info"
    });
  },

  onStudentNameInput(event) {
    this.setData({
      studentName: event.detail.value || "",
      studentCode: "",
      rawResult: null,
      result: null,
      resultMessage: "",
      resultTone: "info"
    });
  },

  onTeacherFocusInput(event) {
    this.setData({ teacherFocus: event.detail.value || "" });
  },

  onAnswerSheetNoteInput(event) {
    this.setAnswerSheetNote(this.data.questionSubject, event.detail.value || "");
  },

  onAnswerSheetItemNoteInput(event) {
    const subject = event.currentTarget.dataset.subject;
    if (!subject) {
      return;
    }
    this.setAnswerSheetNote(subject, event.detail.value || "");
  },

  setAnswerSheetNote(subject, note) {
    const trimmedSubject = String(subject || "").trim();
    if (!trimmedSubject) {
      return;
    }
    const answerSheetNotes = {
      ...(this.data.answerSheetNotes || {}),
      [trimmedSubject]: note
    };
    const rawResult = this.data.rawResult
      ? updateAnswerSheetInResult(this.data.rawResult, trimmedSubject, { note })
      : this.data.rawResult;
    const nextData = {
      answerSheetNotes,
      answerSheetNote: trimmedSubject === this.data.questionSubject ? note : this.data.answerSheetNote,
      rawResult
    };
    if (rawResult) {
      nextData.result = decorateResult(rawResult, answerSheetNotes);
    }
    this.setData(nextData);
  },

  previewAnswerSheet(event) {
    const subject = event.currentTarget.dataset.subject;
    const target = (this.data.result && this.data.result.answerSheets || []).find((item) => item.subject === subject);
    const urls = target && target.imageUrls ? target.imageUrls.filter(Boolean) : [];
    if (!urls.length) {
      wx.showToast({ title: "当前科目还没有答题卡图片", icon: "none" });
      return;
    }
    wx.previewImage({
      current: urls[0],
      urls
    });
  },

  async analyzeAnswerSheetVision(event) {
    const subject = event.currentTarget.dataset.subject;
    if (!subject || this.data.visionAnalyzingSubject || this.data.analyzing) {
      return;
    }
    const rawAnswerSheets = (((this.data.rawResult || {}).evidence || {}).answerSheets) || [];
    const target = rawAnswerSheets.find((item) => item.subject === subject);
    if (!target || !(target.imageUrls || []).length) {
      this.setData({ resultMessage: "当前科目还没有答题卡图片", resultTone: "warning" });
      wx.showToast({ title: "当前科目还没有答题卡图片", icon: "none" });
      return;
    }
    const note = ((this.data.answerSheetNotes || {})[subject] !== undefined
      ? this.data.answerSheetNotes[subject]
      : (target.note || "")) || "";
    const pendingRawResult = updateAnswerSheetInResult(this.data.rawResult, subject, {
      note,
      aiVisionSummary: "",
      aiVisionStatus: "图片识别中..."
    });
    this.setData({
      rawResult: pendingRawResult,
      result: decorateResult(pendingRawResult, this.data.answerSheetNotes || {}),
      resultMessage: `${subject}图片识别中...`,
      resultTone: "info",
      visionAnalyzingSubject: subject
    });
    try {
      const response = await request("/ai-analysis/vision", {
        method: "POST",
        data: {
          subject,
          studentCode: target.studentCode || "",
          studentName: target.studentName || "",
          imageUrls: target.imageUrls || [],
          note
        }
      });
      const nextRawResult = updateAnswerSheetInResult(pendingRawResult, subject, {
        note,
        aiVisionSummary: response.aiVisionSummary || "",
        aiVisionStatus: response.aiVisionStatus || response.message || (response.configured ? "图片识别完成" : "未配置 OpenAI 图片识别 Key")
      });
      this.setData({
        rawResult: nextRawResult,
        result: decorateResult(nextRawResult, this.data.answerSheetNotes || {}),
        resultMessage: response.message || "图片识别完成",
        resultTone: response.configured === false || (response.message || "").includes("失败") ? "warning" : "success",
        visionAnalyzingSubject: ""
      });
      if (!response.configured || (response.message || "").includes("失败")) {
        wx.showToast({ title: response.message || "图片识别失败", icon: "none" });
      }
    } catch (error) {
      const message = error.message || "图片识别失败";
      const failedRawResult = updateAnswerSheetInResult(pendingRawResult, subject, {
        note,
        aiVisionSummary: "",
        aiVisionStatus: `图片识别失败: ${message}`
      });
      this.setData({
        rawResult: failedRawResult,
        result: decorateResult(failedRawResult, this.data.answerSheetNotes || {}),
        resultMessage: `图片识别失败: ${message}`,
        resultTone: "failed",
        visionAnalyzingSubject: ""
      });
      wx.showToast({ title: message, icon: "none" });
    }
  },

  onIncludeQuestionScoresChange(event) {
    this.setData({ includeQuestionScores: Boolean(event.detail.value) });
  },

  async analyze() {
    if (this.data.analyzing || this.data.loading || this.data.visionAnalyzingSubject) {
      return;
    }
    if (!this.data.classCode || !this.data.examName) {
      this.setData({ resultMessage: "请选择班级和考试", resultTone: "warning" });
      wx.showToast({ title: "请选择班级和考试", icon: "none" });
      return;
    }
    if (this.data.scope === "STUDENT" && !this.data.studentCode && !this.data.studentName) {
      this.setData({ resultMessage: "请选择或填写学生", resultTone: "warning" });
      wx.showToast({ title: "请选择或填写学生", icon: "none" });
      return;
    }
    this.setData({
      analyzing: true,
      rawResult: null,
      result: null,
      resultMessage: "AI 分析中，请稍等...",
      resultTone: "info",
      visionAnalyzingSubject: ""
    });
    try {
      const answerSheetNotes = compactAnswerSheetNotes(this.data.answerSheetNotes || {});
      const result = await request("/ai-analysis", {
        method: "POST",
        data: {
          scope: this.data.scope,
          examName: this.data.examName,
          classCode: this.data.classCode,
          studentCode: this.data.studentCode,
          studentName: this.data.studentName,
          questionSubject: this.data.questionSubject,
          includeQuestionScores: this.data.includeQuestionScores,
          answerSheetNotes,
          teacherFocus: this.data.teacherFocus
        }
      });
      const mergedNotes = mergeAnswerSheetNotes((((result || {}).evidence || {}).answerSheets) || [], answerSheetNotes);
      this.setData({
        rawResult: result,
        result: decorateResult(result, mergedNotes),
        resultMessage: result.message || "AI 分析完成",
        resultTone: result.configured === false || (result.message || "").includes("失败") ? "warning" : "success",
        answerSheetNotes: mergedNotes,
        answerSheetNote: mergedNotes[this.data.questionSubject] || ""
      });
    } catch (error) {
      this.setData({
        resultMessage: error.message || "AI 分析失败",
        resultTone: "failed"
      });
      wx.showToast({ title: error.message || "AI 分析失败", icon: "none" });
    } finally {
      this.setData({ analyzing: false });
    }
  }
});
