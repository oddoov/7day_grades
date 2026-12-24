const { request } = require("../../utils/request");

function uniqueByName(students = []) {
  const map = new Map();
  students.forEach((student) => {
    const key = `${(student.classCode || "").trim()}|${(student.studentName || "").trim()}`;
    if (!key) {
      return;
    }
    const current = map.get(key);
    if (!current || pickPreferredStudent(current, student) === student) {
      map.set(key, student);
    }
  });
  return Array.from(map.values()).sort((left, right) => left.studentName.localeCompare(right.studentName, "zh-CN"));
}

function pickPreferredStudent(left, right) {
  if (left.parentUserId != null && right.parentUserId == null) {
    return left;
  }
  if (right.parentUserId != null && left.parentUserId == null) {
    return right;
  }
  return String(left.studentCode || "").localeCompare(String(right.studentCode || ""), "zh-CN") <= 0
    ? left
    : right;
}

const SORT_OPTIONS = [
  { value: "averageTotal", label: "总均分" },
  { value: "averageChinese", label: "语文均分" },
  { value: "averageMath", label: "数学均分" },
  { value: "averageEnglish", label: "英语均分" },
  { value: "averagePhysics", label: "物理均分" },
  { value: "averageChemistry", label: "化学均分" },
  { value: "averageBiology", label: "生物均分" }
];

function decorateGroups(groups = []) {
  return groups.map((item) => ({
    ...item,
    originalRank: item.originalRank || item.rank,
    memberNamesText: item.memberNames && item.memberNames.length ? item.memberNames.join("、") : "",
    strengthSubjectsText: item.strengthSubjects && item.strengthSubjects.length ? item.strengthSubjects.join("、") : "待分析",
    weakSubjectsText: item.weakSubjects && item.weakSubjects.length ? item.weakSubjects.join("、") : "待分析"
  }));
}

function sortGroupsByMetric(groups = [], sortMetric = "averageTotal") {
  return [...groups]
    .sort((left, right) => {
      const leftValue = Number(left[sortMetric] || 0);
      const rightValue = Number(right[sortMetric] || 0);
      if (leftValue === rightValue) {
        return Number(left.originalRank || left.rank || 0) - Number(right.originalRank || right.rank || 0);
      }
      return rightValue - leftValue;
    })
    .map((item, index) => ({
      ...item,
      rank: index + 1
    }));
}

function buildSelectedMemberMap(selectedMembers = []) {
  const map = {};
  selectedMembers.forEach((item) => {
    if (item && item.id != null) {
      map[item.id] = true;
    }
  });
  return map;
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

Page({
  data: {
    profile: null,
    canManage: false,
    canSwitchClass: false,
    classOptions: [],
    classOptionLabels: [],
    classIndex: 0,
    classCode: "",
    className: "",
    classLabelText: "",
    loading: true,
    groupLoading: false,
    examOptions: [],
    examIndex: 0,
    selectedExam: "",
    sortOptions: SORT_OPTIONS.map((item) => item.label),
    sortIndex: 0,
    sortMetric: SORT_OPTIONS[0].value,
    sortLabelText: SORT_OPTIONS[0].label,
    rawGroups: [],
    groups: [],
    groupIndex: 0,
    selectedGroupName: "",
    editingGroupName: "",
    selectedMembers: [],
    selectedMembersText: "",
    selectedMemberMap: {},
    students: [],
    filteredStudents: [],
    memberQuery: "",
    importText: "",
    savingGroup: false,
    deletingGroup: false,
    importingStudents: false,
    messageText: "",
    messageTone: "info"
  },

  onShow() {
    const app = getApp();
    if (!app.globalData.token) {
      wx.reLaunch({ url: "/pages/login/index" });
      return;
    }

    const profile = app.globalData.profile || null;
    const canManage = profile && ["ADMIN", "DIRECTOR", "TEACHER"].includes(profile.role)
      && (profile.role === "ADMIN" || profile.featurePermissions === undefined || (profile.featurePermissions || []).includes("GROUP_ANALYSIS"));
    const initialClassCode = profile && profile.classCode ? profile.classCode : "";
    const initialClassName = profile && profile.className ? profile.className : initialClassCode;

    this.setData({
      profile,
      canManage,
      canSwitchClass: canSwitchClass(profile || {}),
      classCode: initialClassCode,
      className: initialClassName,
      classLabelText: initialClassName && initialClassCode ? `${initialClassName} (${initialClassCode})` : (initialClassName || initialClassCode || "")
    });

    if (!canManage) {
      this.setData({ loading: false });
      return;
    }

    this.loadBootstrap();
  },

  async loadBootstrap() {
    this.setData({ loading: true });
    const profile = this.data.profile || {};
    if (canSwitchClass(profile)) {
      try {
        const classes = await request("/users/classes");
        const classOptions = classes || [];
        const initialIndex = classOptions.findIndex((item) => item.classCode === this.data.classCode);
        const current = classOptions[initialIndex >= 0 ? initialIndex : 0] || {};
        this.setData({
          classOptions,
          classOptionLabels: classOptions.map((item) => classLabel(item)),
          classIndex: initialIndex >= 0 ? initialIndex : 0,
          classCode: current.classCode || "",
          className: current.className || "",
          classLabelText: classLabel(current)
        });
      } catch (error) {
        this.setData({
          messageText: error.message || "班级加载失败",
          messageTone: "failed"
        });
        wx.showToast({
          title: error.message || "班级加载失败",
          icon: "none"
        });
        this.setData({
          classOptions: [],
          classOptionLabels: [],
          classIndex: 0
        });
      }
    }
    await this.loadClassData();
  },

  async loadClassData() {
    if (!this.data.classCode) {
      this.setData({
        examOptions: [],
        examIndex: 0,
        selectedExam: "",
        students: [],
        filteredStudents: [],
        rawGroups: [],
        groups: [],
        selectedGroupName: "",
        editingGroupName: "",
        selectedMembers: [],
        selectedMembersText: "",
        selectedMemberMap: {},
        loading: false,
        groupLoading: false
      });
      return;
    }

    this.setData({ loading: true });
    try {
      const scores = await request(`/grades/scores?classCode=${encodeURIComponent(this.data.classCode)}`);
      const examOptions = Array.from(new Set((scores || []).map((item) => item.examName)))
        .sort((left, right) => right.localeCompare(left, "zh-CN"));
      const selectedExam = examOptions[0] || "";

      const students = uniqueByName(await request(`/users/students?classCode=${encodeURIComponent(this.data.classCode)}`));

      this.setData({
        examOptions,
        examIndex: 0,
        selectedExam,
        students,
        filteredStudents: students,
        rawGroups: [],
        groups: [],
        selectedGroupName: "",
        editingGroupName: "",
        selectedMembers: [],
        selectedMembersText: "",
        selectedMemberMap: {}
      });

      if (selectedExam) {
        await this.loadGroups(selectedExam);
      }
    } catch (error) {
      this.setData({
        messageText: error.message || "加载失败",
        messageTone: "failed"
      });
      wx.showToast({
        title: error.message || "加载失败",
        icon: "none"
      });
    } finally {
      this.setData({ loading: false });
    }
  },

  async loadGroups(examName, preferredGroupName) {
    if (!examName || !this.data.classCode) {
      this.syncGroups([], "", this.data.sortMetric);
      return;
    }
    this.setData({ groupLoading: true });
    try {
      const result = await request(
        `/group-analysis?classCode=${encodeURIComponent(this.data.classCode)}&examName=${encodeURIComponent(examName)}`
      );
      this.syncGroups(result.groups || [], preferredGroupName, this.data.sortMetric);
    } catch (error) {
      this.setData({
        messageText: error.message || "小组加载失败",
        messageTone: "failed"
      });
      wx.showToast({
        title: error.message || "小组加载失败",
        icon: "none"
      });
      this.syncGroups([], "", this.data.sortMetric);
    } finally {
      this.setData({ groupLoading: false });
    }
  },

  syncGroups(groups, preferredGroupName, sortMetric = "averageTotal") {
    const rawGroups = decorateGroups(groups);
    const decoratedGroups = sortGroupsByMetric(rawGroups, sortMetric);
    const targetName = preferredGroupName && decoratedGroups.some((item) => item.groupName === preferredGroupName)
      ? preferredGroupName
      : (decoratedGroups[0] ? decoratedGroups[0].groupName : "");
    const targetIndex = decoratedGroups.findIndex((item) => item.groupName === targetName);
    const current = decoratedGroups.find((item) => item.groupName === targetName);
    const selectedMembers = current && current.memberNames
      ? Array.from(new Set(current.memberNames))
        .map((name) => this.data.students.find((student) => student.studentName === name))
        .filter((student) => Boolean(student))
        .map((student) => ({ id: student.id, name: student.studentName }))
      : [];
    this.setData({
      rawGroups,
      groups: decoratedGroups,
      groupIndex: targetIndex >= 0 ? targetIndex : 0,
      selectedGroupName: targetName,
      editingGroupName: current ? current.groupName : "",
      selectedMembers,
      selectedMembersText: selectedMembers.map((item) => item.name).join("、"),
      selectedMemberMap: buildSelectedMemberMap(selectedMembers)
    });
  },

  onClassChange(event) {
    const classIndex = Number(event.detail.value || 0);
    const current = this.data.classOptions[classIndex] || {};
    this.setData({
      classIndex,
      classCode: current.classCode || "",
      className: current.className || "",
      classLabelText: classLabel(current),
      examOptions: [],
      examIndex: 0,
      selectedExam: "",
      rawGroups: [],
      groups: [],
      selectedGroupName: "",
      editingGroupName: "",
      selectedMembers: [],
      selectedMembersText: "",
      selectedMemberMap: {},
      students: [],
      filteredStudents: [],
      memberQuery: "",
      importText: ""
    });
    this.loadClassData();
  },

  onSortChange(event) {
    const sortIndex = Number(event.detail.value || 0);
    const option = SORT_OPTIONS[sortIndex] || SORT_OPTIONS[0];
    this.setData({
      sortIndex,
      sortMetric: option.value,
      sortLabelText: option.label
    });
    this.syncGroups(this.data.rawGroups, this.data.selectedGroupName, option.value);
  },

  onExamChange(event) {
    const examIndex = Number(event.detail.value || 0);
    const selectedExam = this.data.examOptions[examIndex] || "";
    this.setData({
      examIndex,
      selectedExam,
      selectedGroupName: "",
      editingGroupName: "",
      selectedMembers: [],
      selectedMembersText: "",
      selectedMemberMap: {}
    });
    this.loadGroups(selectedExam, "");
  },

  onGroupChange(event) {
    const groupIndex = Number(event.detail.value || 0);
    const current = this.data.groups[groupIndex];
    const selectedMembers = current && current.memberNames
      ? Array.from(new Set(current.memberNames))
        .map((name) => this.data.students.find((student) => student.studentName === name))
        .filter((student) => Boolean(student))
        .map((student) => ({ id: student.id, name: student.studentName }))
      : [];
    this.setData({
      groupIndex,
      selectedGroupName: current ? current.groupName : "",
      editingGroupName: current ? current.groupName : "",
      selectedMembers,
      selectedMembersText: selectedMembers.map((item) => item.name).join("、"),
      selectedMemberMap: buildSelectedMemberMap(selectedMembers)
    });
  },

  onGroupNameInput(event) {
    this.setData({ editingGroupName: event.detail.value || "" });
  },

  onMemberQueryInput(event) {
    const memberQuery = event.detail.value || "";
    const filteredStudents = memberQuery
      ? this.data.students.filter((student) => student.studentName.includes(memberQuery))
      : this.data.students;
    this.setData({
      memberQuery,
      filteredStudents
    });
  },

  onImportTextInput(event) {
    this.setData({ importText: event.detail.value || "" });
  },

  createGroup() {
    this.setData({
      selectedGroupName: "",
      editingGroupName: "",
      selectedMembers: [],
      selectedMembersText: "",
      selectedMemberMap: {},
      memberQuery: "",
      filteredStudents: this.data.students,
      groupIndex: 0,
      messageText: "已进入新建小组模式，填写名称并选择成员后保存。",
      messageTone: "info"
    });
    wx.showToast({
      title: "输入新小组名后保存",
      icon: "none"
    });
  },

  toggleMember(event) {
    const studentId = Number(event.currentTarget.dataset.id || 0);
    const name = event.currentTarget.dataset.name;
    if (!studentId || !name) {
      return;
    }
    const exists = this.data.selectedMembers.some((item) => item.id === studentId);
    const selectedMembers = exists
      ? this.data.selectedMembers.filter((item) => item.id !== studentId)
      : [...this.data.selectedMembers, { id: studentId, name }]
        .sort((left, right) => left.name.localeCompare(right.name, "zh-CN"));
    this.setData({
      selectedMembers,
      selectedMembersText: selectedMembers.map((item) => item.name).join("、"),
      selectedMemberMap: buildSelectedMemberMap(selectedMembers)
    });
  },

  async saveGroup() {
    if (this.data.savingGroup || this.data.deletingGroup || this.data.importingStudents) {
      return;
    }
    if (!this.data.classCode || !this.data.selectedExam) {
      this.setData({ messageText: "先选择班级和考试。", messageTone: "warning" });
      wx.showToast({
        title: "先选择班级和考试",
        icon: "none"
      });
      return;
    }
    const groupName = (this.data.editingGroupName || "").trim();
    if (!groupName) {
      this.setData({ messageText: "先输入小组名称。", messageTone: "warning" });
      wx.showToast({
        title: "先输入小组名称",
        icon: "none"
      });
      return;
    }

    this.setData({ savingGroup: true, messageText: "正在保存小组...", messageTone: "info" });
    try {
      const result = await request(
        `/group-analysis/groups?examName=${encodeURIComponent(this.data.selectedExam)}`,
        {
          method: "POST",
          data: {
            classCode: this.data.classCode,
            originalGroupName: this.data.selectedGroupName || "",
            groupName,
            memberIds: this.data.selectedMembers.map((item) => item.id),
            memberNames: this.data.selectedMembers.map((item) => item.name)
          }
        }
      );
      this.syncGroups(result.groups || [], groupName);
      this.setData({ messageText: "小组已保存，成绩对比已更新。", messageTone: "success" });
      wx.showToast({
        title: "已保存",
        icon: "success"
      });
    } catch (error) {
      this.setData({ messageText: error.message || "保存失败", messageTone: "failed" });
      wx.showToast({
        title: error.message || "保存失败",
        icon: "none"
      });
    } finally {
      this.setData({ savingGroup: false });
    }
  },

  async deleteGroup() {
    if (this.data.savingGroup || this.data.deletingGroup || this.data.importingStudents) {
      return;
    }
    if (!this.data.classCode || !this.data.selectedExam) {
      this.setData({ messageText: "先选择班级和考试。", messageTone: "warning" });
      wx.showToast({
        title: "先选择班级和考试",
        icon: "none"
      });
      return;
    }
    if (!this.data.selectedGroupName) {
      this.setData({ messageText: "当前没有可删除的小组。", messageTone: "warning" });
      wx.showToast({
        title: "当前没有可删除的小组",
        icon: "none"
      });
      return;
    }
    const confirm = await new Promise((resolve) => {
      wx.showModal({
        title: "删除小组",
        content: `确认删除“小组 ${this.data.selectedGroupName}”吗？`,
        success: (res) => resolve(res.confirm)
      });
    });
    if (!confirm) {
      return;
    }

    this.setData({ deletingGroup: true, messageText: "正在删除小组...", messageTone: "info" });
    try {
      const result = await request(
        `/group-analysis/groups?classCode=${encodeURIComponent(this.data.classCode)}&groupName=${encodeURIComponent(this.data.selectedGroupName)}&examName=${encodeURIComponent(this.data.selectedExam)}`,
        { method: "DELETE" }
      );
      this.syncGroups(result.groups || [], "");
      this.setData({ messageText: "小组已删除，排名已重新计算。", messageTone: "success" });
      wx.showToast({
        title: "已删除",
        icon: "success"
      });
    } catch (error) {
      this.setData({ messageText: error.message || "删除失败", messageTone: "failed" });
      wx.showToast({
        title: error.message || "删除失败",
        icon: "none"
      });
    } finally {
      this.setData({ deletingGroup: false });
    }
  },

  async importStudents() {
    if (this.data.savingGroup || this.data.deletingGroup || this.data.importingStudents) {
      return;
    }
    if (!this.data.classCode) {
      this.setData({ messageText: "先选择班级。", messageTone: "warning" });
      wx.showToast({
        title: "先选择班级",
        icon: "none"
      });
      return;
    }
    if (!(this.data.importText || "").trim()) {
      this.setData({ messageText: "先粘贴班级名单。", messageTone: "warning" });
      wx.showToast({
        title: "先粘贴班级名单",
        icon: "none"
      });
      return;
    }
    this.setData({ importingStudents: true, messageText: "正在导入班级学生名单...", messageTone: "info" });
    try {
      const result = await request("/users/students/import", {
        method: "POST",
        data: {
          classCode: this.data.classCode,
          gradeName: "高二",
          className: this.data.className || this.data.classCode,
          rosterText: this.data.importText
        }
      });
      const students = uniqueByName(result.students || []);
      this.setData({
        students,
        filteredStudents: students,
        importText: "",
        memberQuery: ""
      });
      this.setData({ messageText: `名单已导入，共 ${students.length} 名学生。`, messageTone: "success" });
      wx.showToast({
        title: "名单已导入",
        icon: "success"
      });
    } catch (error) {
      this.setData({ messageText: error.message || "导入失败", messageTone: "failed" });
      wx.showToast({
        title: error.message || "导入失败",
        icon: "none"
      });
    } finally {
      this.setData({ importingStudents: false });
    }
  }
});
