const { hasFeature, refreshPermissions } = require("../../utils/permissions");

Page({
  copySourceUrl() { getApp().copySourceUrl(); },
  goUserPermissions() { wx.navigateTo({ url: "/pages/user-permissions/index" }); },
  data: {
    profile: null,
    siteContent: getApp().globalData.siteContent,
    loggingOut: false,
    canPublishGradeNotifications: false,
    canViewGrades: false,
    canViewDiscipline: false,
    canUseGroupAnalysis: false,
    profileInitial: "7"
  },

  onShareAppMessage() {
    const siteContent = this.data.siteContent || getApp().globalData.siteContent || {};
    return {
      title: `${siteContent.brandNameEn || "FUTSU"} 成绩平台`,
      path: "/pages/login/index"
    };
  },

  onShareTimeline() {
    const siteContent = this.data.siteContent || getApp().globalData.siteContent || {};
    return {
      title: `${siteContent.brandNameEn || "FUTSU"} 成绩平台`,
      query: ""
    };
  },

  async onShow() {
    const app = getApp();
    if (!app.globalData.token) { wx.reLaunch({ url: "/pages/login/index" }); return; }
    try { await refreshPermissions(); }
    catch (error) { wx.showToast({ title: error.message || "权限加载失败", icon: "none" }); }
    this.setData({
      profile: app.globalData.profile,
      siteContent: app.globalData.siteContent,
      canPublishGradeNotifications: hasFeature(app.globalData.profile || {}, "GRADE_NOTIFY") && hasFeature(app.globalData.profile || {}, "GRADE_VIEW"),
      canViewGrades: hasFeature(app.globalData.profile || {}, "GRADE_VIEW"),
      canViewDiscipline: hasFeature(app.globalData.profile || {}, "DISCIPLINE_VIEW"),
      canUseGroupAnalysis: hasFeature(app.globalData.profile || {}, "GROUP_ANALYSIS"),
      profileInitial: String(app.globalData.profile?.displayName || "7").slice(0, 1)
    });
    app.loadSiteContent()
      .then((siteContent) => {
        this.setData({ siteContent });
      });
  },

  logout() {
    if (this.data.loggingOut) {
      return;
    }
    wx.showModal({
      title: "退出登录",
      content: "确认退出当前账号吗？",
      confirmText: "退出",
      confirmColor: "#d14343",
      success: (res) => {
        if (!res.confirm || this.data.loggingOut) {
          return;
        }
        this.setData({ loggingOut: true });
        this.clearLoginState();
      }
    });
  },

  clearLoginState() {
    const app = getApp();
    app.globalData.token = "";
    app.globalData.profile = null;
    wx.removeStorageSync("token");
    wx.removeStorageSync("profile");
    wx.reLaunch({
      url: "/pages/login/index",
      fail: () => {
        this.setData({ loggingOut: false });
        wx.showToast({ title: "退出失败，请重试", icon: "none" });
      }
    });
  },

  goGroups() {
    wx.navigateTo({ url: "/pages/groups/index" });
  },

  goSiteAssets() { wx.navigateTo({ url: "/pages/site-assets/index" }); },
  goComparison() { wx.navigateTo({ url: "/pages/class-comparison/index" }); },
  goProgress() { wx.navigateTo({ url: "/pages/student-progress/index" }); },
  onLogoError() { this.setData({ "siteContent.logoUrl": "" }); },

  goGradeNotice() {
    wx.redirectTo({
      url: "/pages/grades/index?notice=grade",
      fail: () => {
        wx.reLaunch({ url: "/pages/grades/index?notice=grade" });
      }
    });
  },

  goDiscipline() {
    wx.navigateTo({ url: "/pages/discipline/index" });
  }
});
