import type { StoredProfile } from "./storage";

export const FEATURE_OPTIONS = [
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
  { value: "GRADE_PUBLISH", label: "成绩发布与撤回" },
];

export function availableFeatures(role: string) {
  return FEATURE_OPTIONS.filter(item => role === "ADMIN" || (item.value !== "USER_MANAGE"
    && (["TEACHER", "DIRECTOR"].includes(role) || ["GRADE_VIEW", "DISCIPLINE_VIEW"].includes(item.value))));
}

export function defaultFeatures(role: string) {
  return availableFeatures(role).filter(item => role === "ADMIN" || item.value !== "GRADE_PUBLISH").map(item => item.value);
}

export function hasFeature(profile: StoredProfile | null, permission: string) {
  if (!profile) return false;
  if (profile.role === "ADMIN") return true;
  return (profile.featurePermissions ?? defaultFeatures(profile.role)).includes(permission);
}
