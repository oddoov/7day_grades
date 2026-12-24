const { request } = require("../../utils/request");
const { subjects, numberText, changeText } = require("../../utils/grade-analysis");
const metrics = subjects.concat([{ key: "gradeRank", label: "年级位次" }, { key: "classRank", label: "班级位次" }]);
Page({
  data: { students: [], classOptions: [], classIndex: 0, classCode: "", options: [], studentName: "", studentLabel: "选择学生", studentIndex: 0, search: "", counts: [3, 5, 10, 20], countIndex: 1, metrics, metricIndex: 0,
    loading: false, error: "", result: null, scoreRows: [], subjectRows: [], total: "—", totalChange: "暂无可比数据", classChange: "暂无可比数据", gradeChange: "暂无可比数据", chartWidth: 320 },
  onLoad(options) { this.initialClassCode = options.classCode || ""; this.initialStudentName = options.studentName || ""; this.load(); },
  onUnload() { this.requestId = (this.requestId || 0) + 1; },
  onPullDownRefresh() { this.load().finally(() => wx.stopPullDownRefresh()); },
  async load() {
    if (this.data.loading) return;
    this.setData({ loading: true, error: "" });
    try {
      const profile = getApp().globalData.profile || {};
      const staff = ["ADMIN", "DIRECTOR", "TEACHER"].includes(profile.role);
      const list = await request(staff ? "/users/students" : "/grades/scores");
      const visible = profile.role === "TEACHER" ? list.filter(item => item.classCode === profile.classCode) : list;
      const students = Array.from(new Map(visible.map(s => { const code = s.studentRecordCode || s.studentCode; return [`${s.classCode}|${s.studentName}|${code}`, { ...s, studentCode: code, label: `${s.studentName} · ${code}` }]; })).values());
      const classOptions = Array.from(new Map(students.map(s => [s.classCode, { classCode: s.classCode, className: s.className }])).values());
      const classCode = classOptions.some(item => item.classCode === this.initialClassCode) ? this.initialClassCode : (classOptions[0] || {}).classCode || "";
      this.setData({ students, classOptions, classCode, classIndex: Math.max(0, classOptions.findIndex(item => item.classCode === classCode)) }, () => {
        this.filterStudents(true);
      });
      await new Promise(resolve => setTimeout(resolve, 0));
      if (classCode && this.data.studentName) await this.loadProgress();
      else this.setData({ result: null, scoreRows: [], subjectRows: [] });
    } catch (e) { this.setData({ error: e.message || "加载失败" }); }
    finally { this.setData({ loading: false }); }
  },
  onSearch(event) { this.setData({ search: event.detail.value }, () => this.filterStudents()); },
  onClass(event) {
    const classIndex = Number(event.detail.value);
    this.setData({ classIndex, classCode: this.data.classOptions[classIndex].classCode, search: "" }, () => this.filterStudents());
  },
  filterStudents(initial = false) {
    const query = this.data.search.trim().toLowerCase();
    const inClass = this.data.students.filter(s => s.classCode === this.data.classCode && s.label.toLowerCase().includes(query));
    const options = Array.from(new Map(inClass.map(s => [s.studentName, s])).values());
    const preferred = initial ? this.initialStudentName : this.data.studentName;
    const selected = options.find(s => s.studentName === preferred) || options[0];
    this.setData({ options, studentIndex: Math.max(0, options.findIndex(s => s.studentName === selected?.studentName)), studentName: selected?.studentName || "", studentLabel: selected?.label || "选择学生" }, () => {
      if (selected && !initial && preferred !== selected.studentName) this.loadProgress();
    });
  },
  onStudent(event) {
    const selected = this.data.options[Number(event.detail.value)];
    if (!selected) return;
    this.setData({ studentName: selected.studentName, studentLabel: selected.label, studentIndex: Number(event.detail.value) }, () => this.loadProgress());
  },
  onCount(event) { this.setData({ countIndex: Number(event.detail.value) }, () => this.loadProgress()); },
  onMetric(event) { this.setData({ metricIndex: Number(event.detail.value) }, () => this.updateChart()); },
  async loadProgress() {
    if (!this.data.classCode || !this.data.studentName) return;
    const id = this.requestId = (this.requestId || 0) + 1;
    this.setData({ loading: true, error: "", result: null });
    try {
      const className = (this.data.classOptions.find(item => item.classCode === this.data.classCode) || {}).className || "";
      const result = await request(`/grades/student-progress?classCode=${encodeURIComponent(this.data.classCode)}&className=${encodeURIComponent(className)}&studentName=${encodeURIComponent(this.data.studentName)}&count=${this.data.counts[this.data.countIndex]}`);
      if (id !== this.requestId) return;
      const total = result.subjects.find(s => s.key === "total");
      const subjectRows = result.subjects.filter(s => s.validCount > 0).map(s => ({ ...s, firstText: numberText(s.first), latestText: numberText(s.latest), changeText: changeText(s.change), previousText: changeText(s.previousChange), tone: s.change > 0 ? "positive" : s.change < 0 ? "negative" : "" }));
      this.setData({ loading: false, result, subjectRows, total: numberText(total && total.latest), totalChange: changeText(total && total.change), classChange: changeText(result.classRankChange, true), gradeChange: changeText(result.gradeRankChange, true) }, () => this.updateChart());
    } catch (e) { if (id === this.requestId) this.setData({ error: e.message || "分析失败" }); }
    finally { if (id === this.requestId) this.setData({ loading: false }); }
  },
  updateChart() {
    const result = this.data.result;
    if (!result) return;
    const metric = metrics[this.data.metricIndex].key;
    const scores = result.scores;
    const system = wx.getWindowInfo ? wx.getWindowInfo() : wx.getSystemInfoSync();
    const width = Math.max(system.windowWidth - 48, scores.length * 60, 320);
    const scoreRows = scores.map((s, i) => ({ ...s, number: i + 1, value: numberText(s[metric]), classRankText: numberText(s.classRank), gradeRankText: numberText(s.gradeRank) }));
    this.setData({ scoreRows, chartWidth: width }, () => {
      wx.createSelectorQuery().in(this).select("#progressCanvas").fields({ node: true, size: true }).exec(res => {
        if (!res[0] || !res[0].node) return;
        const canvas = res[0].node;
        const ctx = canvas.getContext("2d");
        const height = 240, dpr = system.pixelRatio || 1;
        canvas.width = width * dpr; canvas.height = height * dpr; ctx.scale(dpr, dpr);
        ctx.clearRect(0, 0, width, height);
        const values = scores.map(s => s[metric]);
        const valid = values.filter(v => v != null && Number.isFinite(v));
        ctx.font = "12px sans-serif"; ctx.fillStyle = "#66736f";
        if (!valid.length) { ctx.fillText("所选指标暂无数据", 28, 110); return; }
        const rank = metric.endsWith("Rank");
        const low = rank ? Math.max(1, Math.min(...valid) - 2) : Math.max(0, Math.min(...valid) - 10);
        const high = Math.max(low + 1, Math.max(...valid) + (rank ? 2 : 10));
        const x = i => 45 + i / Math.max(1, values.length - 1) * (width - 76);
        const y = v => 25 + (rank ? v - low : high - v) / (high - low) * 165;
        for (let i = 0; i < 5; i++) {
          const value = low + (high - low) * i / 4;
          ctx.strokeStyle = "#dfe6e3"; ctx.lineWidth = 1; ctx.beginPath(); ctx.moveTo(42, y(value)); ctx.lineTo(width - 24, y(value)); ctx.stroke();
          ctx.textAlign = "right"; ctx.fillText(rank ? String(Math.round(value)) : numberText(value), 37, y(value) + 4);
        }
        ctx.beginPath(); ctx.strokeStyle = "#238677"; ctx.lineWidth = 2.5;
        let penDown = false;
        values.forEach((v, i) => { if (v == null) { penDown = false; return; } if (penDown) ctx.lineTo(x(i), y(v)); else ctx.moveTo(x(i), y(v)); penDown = true; }); ctx.stroke();
        ctx.textAlign = "center";
        values.forEach((v, i) => {
          ctx.fillStyle = "#66736f"; ctx.fillText(`第${i + 1}场`, x(i), 222);
          if (v == null) return;
          ctx.fillStyle = "#238677"; ctx.beginPath(); ctx.arc(x(i), y(v), 4, 0, Math.PI * 2); ctx.fill();
          ctx.fillStyle = "#16221f"; ctx.fillText(numberText(v), x(i), y(v) - 10);
        });
      });
    });
  }
});
