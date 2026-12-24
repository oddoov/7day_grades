const options = [
  { value: "GRADE_VIEW", label: "成绩与进退步查看" },
  { value: "DISCIPLINE_VIEW", label: "违纪查看" },
  { value: "USER_MANAGE", label: "用户与权限管理" },
  { value: "SETTINGS", label: "系统设置" },
  { value: "SCORE_SYNC", label: "成绩同步" },
  { value: "QUESTION_SCORES", label: "小题分与答题卡" },
  { value: "GROUP_ANALYSIS", label: "小组分析与班级对比" },
  { value: "AI_ANALYSIS", label: "AI 分析" },
  { value: "AI_REVIEW", label: "AI 阅卷" },
  { value: "DISCIPLINE_MANAGE", label: "违纪编辑" },
  { value: "GRADE_NOTIFY", label: "成绩通知" },
  { value: "GRADE_PUBLISH", label: "成绩发布与撤回" }
];

function availableFeatures(role) {
  return options.filter(item => role === "ADMIN" || (item.value !== "USER_MANAGE"
    && (["TEACHER", "DIRECTOR"].includes(role) || ["GRADE_VIEW", "DISCIPLINE_VIEW"].includes(item.value))));
}

function hasFeature(profile = {}, feature) {
  if (profile.role === "ADMIN") return true;
  if (!["DIRECTOR", "TEACHER", "STUDENT", "PARENT"].includes(profile.role)) return false;
  const allowed = availableFeatures(profile.role).map(item => item.value);
  const defaults = allowed.filter(code => code !== "GRADE_PUBLISH");
  return allowed.includes(feature) && (profile.featurePermissions === undefined ? defaults : profile.featurePermissions || []).includes(feature);
}

async function refreshPermissions() {
  const app = getApp();
  const token = app.globalData.token;
  if (!token) return null;
  const { request } = require("./request");
  const current = await request("/auth/permissions");
  if (token !== app.globalData.token) return null;
  app.globalData.profile = { ...app.globalData.profile, ...current };
  wx.setStorageSync("profile", app.globalData.profile);
  return app.globalData.profile;
}

module.exports = { availableFeatures, hasFeature, refreshPermissions };
