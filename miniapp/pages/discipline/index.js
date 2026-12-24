const { request } = require("../../utils/request");
const { hasFeature, refreshPermissions } = require("../../utils/permissions");

const LEVELS = [
  { value: "MINOR", label: "轻微违纪", score: 1 },
  { value: "NORMAL", label: "一般违纪", score: 2 },
  { value: "SERIOUS", label: "严重违纪", score: 5 },
  { value: "MAJOR", label: "重大违纪", score: 10 }
];

function dateText(value = "") {
  return String(value || "").replace("T", " ").slice(0, 16);
}

function pad2(value) {
  return String(value).padStart(2, "0");
}

function currentDateTimeParts(source = new Date()) {
  return {
    date: `${source.getFullYear()}-${pad2(source.getMonth() + 1)}-${pad2(source.getDate())}`,
    time: `${pad2(source.getHours())}:${pad2(source.getMinutes())}`
  };
}

function dateTimeParts(value = "") {
  const normalized = dateText(value);
  if (!normalized || normalized === "-") {
    return currentDateTimeParts();
  }
  const [date, time = "00:00"] = normalized.split(" ");
  return {
    date,
    time: time.slice(0, 5)
  };
}

function buildOccurredAt(date, time) {
  const parts = currentDateTimeParts();
  const safeDate = date || parts.date;
  const safeTime = time || parts.time;
  return `${safeDate}T${safeTime.length === 5 ? `${safeTime}:00` : safeTime}`;
}

function scoreText(value) {
  const number = Number(value || 0);
  return number.toFixed(2).replace(/\.00$/, "");
}

function classLabel(item = {}) {
  return item.className && item.classCode ? `${item.className} (${item.classCode})` : (item.className || item.classCode || "全部班级");
}

Page({
  data: {
    profile: {},
    canManage: false,
    canSwitchClass: false,
    classes: [],
    classLabels: ["全部班级"],
    classIndex: 0,
    selectedClassCode: "",
    selectedClassLabel: "全部班级",
    students: [],
    studentLabels: ["选择违纪人"],
    studentIndex: 0,
    selectedStudentId: "",
    selectedStudentLabel: "",
    levelLabels: LEVELS.map((item) => item.label),
    levelIndex: 1,
    level: "NORMAL",
    deductScore: "2",
    occurredDate: currentDateTimeParts().date,
    occurredTime: currentDateTimeParts().time,
    content: "",
    editingRecordId: "",
    records: [],
    rankings: [],
    notifications: [],
    loading: false,
    bootstrapping: false,
    saving: false,
    messageText: "",
    messageTone: "info"
  },

  async onShow() {
    if (!getApp().globalData.token) {
      wx.reLaunch({ url: "/pages/login/index" });
      return;
    }
    this.setData({ canManage: false, records: [], rankings: [], notifications: [] });
    try { await refreshPermissions(); }
    catch (error) { this.setData({ messageText: error.message || "权限加载失败", messageTone: "failed" }); return; }
    const profile = getApp().globalData.profile || {};
    if (!hasFeature(profile, "DISCIPLINE_VIEW")) {
      this.setData({ messageText: "当前账号未获违纪查看权限", messageTone: "warning" });
      return;
    }
    this.setData({
      profile,
      canManage: hasFeature(profile, "DISCIPLINE_MANAGE"),
      canSwitchClass: ["ADMIN", "DIRECTOR"].includes(profile.role),
      selectedClassCode: profile.role === "TEACHER" ? profile.classCode || "" : this.data.selectedClassCode,
      selectedClassLabel: profile.role === "TEACHER" ? profile.className || profile.classCode || "当前班级" : this.data.selectedClassLabel
    });
    this.loadBootstrap();
  },

  async loadBootstrap() {
    if (this.data.bootstrapping) {
      return;
    }
    this.setData({
      bootstrapping: true,
      messageText: this.data.messageTone === "failed" ? "正在重新加载违纪数据..." : this.data.messageText,
      messageTone: this.data.messageTone === "failed" ? "info" : this.data.messageTone
    });
    try {
      let classLoadOk = true;
      if (this.data.canSwitchClass) {
        try {
          const classes = await request("/users/classes");
          const allClasses = [{ id: 0, classCode: "", className: "全部班级" }].concat(classes || []);
          this.setData({
            classes: allClasses,
            classLabels: allClasses.map(classLabel)
          });
        } catch (error) {
          classLoadOk = false;
          this.setData({
            messageText: error.message || "班级列表加载失败，可稍后重试。",
            messageTone: "failed"
          });
        }
      }
      const studentsOk = await this.loadStudents();
      const overviewOk = await this.loadOverview();
      if (classLoadOk && studentsOk && overviewOk && this.data.messageTone === "failed") {
        this.setData({ messageText: "", messageTone: "info" });
      }
    } finally {
      this.setData({ bootstrapping: false });
    }
  },

  async loadStudents() {
    if (!this.data.canManage) {
      return true;
    }
    const query = this.data.selectedClassCode ? `?classCode=${encodeURIComponent(this.data.selectedClassCode)}` : "";
    try {
      const students = await request(`/users/students${query}`);
      this.setData({
        students,
        studentLabels: ["选择违纪人"].concat((students || []).map((item) => `${item.studentName} / ${item.className}`))
      });
      return true;
    } catch (error) {
      this.setData({
        students: [],
        studentLabels: ["选择违纪人"],
        messageText: error.message || "学生列表加载失败，可稍后重试。",
        messageTone: "failed"
      });
      return false;
    }
  },

  async loadOverview() {
    this.setData({ loading: true });
    const params = [];
    if (this.data.selectedClassCode) {
      params.push(`classCode=${encodeURIComponent(this.data.selectedClassCode)}`);
    }
    try {
      const overview = await request(`/discipline/overview${params.length ? `?${params.join("&")}` : ""}`);
      this.setData({
        records: (overview.records || []).map((item) => ({
          ...item,
          deductScoreText: scoreText(item.deductScore),
          occurredAtText: dateText(item.occurredAt)
        })),
        rankings: (overview.rankings || []).map((item) => ({
          ...item,
          totalDeductScoreText: `${scoreText(item.totalDeductScore)} 分`
        })),
        notifications: (overview.notifications || []).map((item) => ({
          ...item,
          createdAtText: dateText(item.createdAt)
        }))
      });
      return true;
    } catch (error) {
      this.setData({
        messageText: error.message || "违纪记录加载失败。",
        messageTone: "failed"
      });
      wx.showToast({ title: error.message || "加载失败", icon: "none" });
      return false;
    } finally {
      this.setData({ loading: false });
    }
  },

  async onClassChange(event) {
    const index = Number(event.detail.value || 0);
    const selected = this.data.classes[index] || {};
    this.setData({
      classIndex: index,
      selectedClassCode: selected.classCode || "",
      selectedClassLabel: classLabel(selected),
      studentIndex: 0,
      selectedStudentId: "",
      selectedStudentLabel: ""
    });
    const studentsOk = await this.loadStudents();
    const overviewOk = await this.loadOverview();
    if (studentsOk && overviewOk && this.data.messageTone === "failed") {
      this.setData({ messageText: "", messageTone: "info" });
    }
  },

  onStudentChange(event) {
    const index = Number(event.detail.value || 0);
    const student = this.data.students[index - 1];
    this.setData({
      studentIndex: index,
      selectedStudentId: student ? String(student.id) : "",
      selectedStudentLabel: student ? `${student.studentName} / ${student.className}` : ""
    });
  },

  onLevelChange(event) {
    const index = Number(event.detail.value || 0);
    const level = LEVELS[index] || LEVELS[1];
    this.setData({ levelIndex: index, level: level.value, deductScore: String(level.score) });
  },

  onDeductScoreInput(event) {
    this.setData({ deductScore: event.detail.value });
  },

  onOccurredDateChange(event) {
    this.setData({ occurredDate: event.detail.value || currentDateTimeParts().date });
  },

  onOccurredTimeChange(event) {
    this.setData({ occurredTime: event.detail.value || currentDateTimeParts().time });
  },

  onContentInput(event) {
    this.setData({ content: event.detail.value });
  },

  async submitRecord() {
    if (!this.data.selectedStudentId) {
      this.setData({ messageText: "请选择违纪人。", messageTone: "warning" });
      wx.showToast({ title: "请选择违纪人", icon: "none" });
      return;
    }
    if (!String(this.data.content || "").trim()) {
      this.setData({ messageText: "请填写违纪内容。", messageTone: "warning" });
      wx.showToast({ title: "请填写违纪内容", icon: "none" });
      return;
    }
    this.setData({ saving: true, messageText: "正在保存违纪记录...", messageTone: "info" });
    try {
      const data = {
        studentId: Number(this.data.selectedStudentId),
        level: this.data.level,
        content: String(this.data.content || "").trim(),
        deductScore: Number(this.data.deductScore || 0),
        occurredAt: buildOccurredAt(this.data.occurredDate, this.data.occurredTime)
      };
      if (this.data.editingRecordId) {
        await request(`/discipline/records/${this.data.editingRecordId}`, {
          method: "PUT",
          data
        });
        this.setData({ messageText: "违纪记录已更新。", messageTone: "success" });
        wx.showToast({ title: "已更新", icon: "success" });
      } else {
        await request("/discipline/records", {
          method: "POST",
          data
        });
        this.setData({ messageText: "违纪记录已新增，已写入站内通知。", messageTone: "success" });
        wx.showToast({ title: "已通知", icon: "success" });
      }
      this.resetForm();
      await this.loadOverview();
    } catch (error) {
      this.setData({ messageText: error.message || "保存失败。", messageTone: "failed" });
      wx.showToast({ title: error.message || "保存失败", icon: "none" });
    } finally {
      this.setData({ saving: false });
    }
  },

  editRecord(event) {
    const recordId = Number(event.currentTarget.dataset.id || 0);
    const record = (this.data.records || []).find((item) => item.id === recordId);
    if (!record) {
      return;
    }
    const studentIndex = (this.data.students || []).findIndex((student) => student.id === record.studentId) + 1;
    const levelIndex = LEVELS.findIndex((item) => item.value === record.level);
    const occurred = dateTimeParts(record.occurredAt);
    this.setData({
      editingRecordId: String(record.id),
      selectedStudentId: String(record.studentId),
      selectedStudentLabel: `${record.studentName} / ${record.className}`,
      studentIndex: studentIndex > 0 ? studentIndex : 0,
      level: record.level,
      levelIndex: levelIndex >= 0 ? levelIndex : 1,
      deductScore: scoreText(record.deductScore),
      occurredDate: occurred.date,
      occurredTime: occurred.time,
      content: record.content || "",
      messageText: "正在编辑已有违纪记录。",
      messageTone: "info"
    });
    wx.pageScrollTo({ scrollTop: 0, duration: 200 });
  },

  cancelEdit() {
    this.resetForm();
  },

  resetForm() {
    const now = currentDateTimeParts();
    this.setData({
      editingRecordId: "",
      studentIndex: 0,
      selectedStudentId: "",
      selectedStudentLabel: "",
      levelIndex: 1,
      level: "NORMAL",
      deductScore: "2",
      occurredDate: now.date,
      occurredTime: now.time,
      content: ""
    });
  },

  deleteRecord(event) {
    const recordId = Number(event.currentTarget.dataset.id || 0);
    if (!recordId) {
      return;
    }
    wx.showModal({
      title: "删除违纪记录",
      content: "删除后会同步删除关联通知并重新计算排名。",
      confirmText: "删除",
      confirmColor: "#d64b4b",
      success: async (res) => {
        if (!res.confirm) {
          return;
        }
        try {
          await request(`/discipline/records/${recordId}`, { method: "DELETE" });
          if (String(recordId) === this.data.editingRecordId) {
            this.resetForm();
          }
          this.setData({ messageText: "违纪记录已删除，关联通知已同步删除。", messageTone: "success" });
          wx.showToast({ title: "已删除", icon: "success" });
          await this.loadOverview();
        } catch (error) {
          this.setData({ messageText: error.message || "删除失败。", messageTone: "failed" });
          wx.showToast({ title: error.message || "删除失败", icon: "none" });
        }
      }
    });
  }
});
