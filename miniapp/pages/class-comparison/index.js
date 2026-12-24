const { request } = require("../../utils/request");
const { subjects, numberText } = require("../../utils/grade-analysis");

Page({
  data: { exams: [], examIndex: 0, subjects, subjectIndex: 0, classes: [], selected: [], expanded: false, rows: [], allRows: [], page: 1, pages: 1, loading: false, error: "", average: "—", highest: "—", count: 0, selectedCount: 0 },
  onLoad() {
    const profile = getApp().globalData.profile || {};
    const canUse = profile.role === "ADMIN" || profile.featurePermissions === undefined || (profile.featurePermissions || []).includes("GROUP_ANALYSIS");
    if (!["ADMIN", "DIRECTOR", "TEACHER"].includes(profile.role) || !canUse) {
      this.setData({ error: "仅老师、主任和管理员可以查看班级汇总对比" }); return;
    }
    this.load();
  },
  onUnload() { this.requestId = (this.requestId || 0) + 1; },
  onPullDownRefresh() { this.load().finally(() => wx.stopPullDownRefresh()); },
  async load() {
    if (this.data.loading) return;
    this.setData({ loading: true, error: "" });
    try {
      const exams = await request("/grades/comparison/exams");
      this.setData({ exams, examIndex: Math.min(this.data.examIndex, Math.max(0, exams.length - 1)) });
      if (exams.length) await this.loadExam();
      else this.setData({ classes: [], rows: [], allRows: [] });
    } catch (e) { this.setData({ error: e.message || "加载失败" }); }
    finally { this.setData({ loading: false }); }
  },
  async loadExam() {
    const id = this.requestId = (this.requestId || 0) + 1;
    this.setData({ loading: true, error: "", rows: [], allRows: [] });
    try {
      const data = await request(`/grades/comparison?examId=${this.data.exams[this.data.examIndex].id}`);
      if (id !== this.requestId) return;
      this.comparison = data;
      this.setData({ classes: data.classes.map(c => ({ ...c, checked: true })), selected: data.classes.map(c => c.classCode) });
      this.updateRows();
    } catch (e) { if (id === this.requestId) this.setData({ error: e.message || "统计失败" }); }
    finally { if (id === this.requestId) this.setData({ loading: false }); }
  },
  onExam(event) { this.setData({ examIndex: Number(event.detail.value) }, () => this.loadExam()); },
  onSubject(event) { this.setData({ subjectIndex: Number(event.detail.value) }, () => this.updateRows()); },
  toggleClasses() { this.setData({ expanded: !this.data.expanded }); },
  onClasses(event) { this.setData({ selected: event.detail.value, classes: this.data.classes.map(c => ({ ...c, checked: event.detail.value.includes(c.classCode) })) }); this.updateRows(); },
  selectAll() { this.onClasses({ detail: { value: this.data.classes.map(c => c.classCode) } }); },
  clearAll() { this.onClasses({ detail: { value: [] } }); },
  updateRows() {
    if (!this.comparison) return;
    const key = subjects[this.data.subjectIndex].key;
    const baseline = this.comparison.overall[key];
    let rank = 0;
    const ordered = this.comparison.classes.filter(c => this.data.selected.includes(c.classCode))
      .sort((a, b) => (b.subjects[key].average == null ? -Infinity : b.subjects[key].average) - (a.subjects[key].average == null ? -Infinity : a.subjects[key].average));
    const max = Math.max(1, ...ordered.map(c => c.subjects[key].average || 0));
    const allRows = ordered.map((c, index) => {
      const m = c.subjects[key];
      if (!index || m.average !== ordered[index - 1].subjects[key].average) rank = index + 1;
      const diff = m.average == null || baseline.average == null ? null : m.average - baseline.average;
      return { classCode: c.classCode, className: c.className, rank: m.average == null ? "—" : rank, average: numberText(m.average), highest: numberText(m.highest), lowest: numberText(m.lowest), count: m.count,
        diff: diff != null && diff > 0 ? `+${numberText(diff)}` : numberText(diff), tone: diff > 0 ? "positive" : diff < 0 ? "negative" : "", width: (m.average || 0) / max * 100,
        color: ["#238677", "#4c83b0", "#a77b38", "#98758b"][index % 4] };
    });
    this.setData({ allRows, selectedCount: ordered.length, count: ordered.reduce((sum, c) => sum + c.subjects[key].count, 0), average: numberText(baseline.average), highest: numberText(baseline.highest), page: 1, pages: Math.max(1, Math.ceil(allRows.length / 8)) });
    this.updatePage();
  },
  updatePage() { this.setData({ rows: this.data.allRows.slice((this.data.page - 1) * 8, this.data.page * 8) }); },
  previous() { if (this.data.page > 1) { this.setData({ page: this.data.page - 1 }); this.updatePage(); } },
  next() { if (this.data.page < this.data.pages) { this.setData({ page: this.data.page + 1 }); this.updatePage(); } }
});
