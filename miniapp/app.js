let siteContentRequest = null;

App({
  copySourceUrl() {
    wx.setClipboardData({ data: this.globalData.sourceUrl });
  },

  globalData: {
    sourceUrl: "https://github.com/oddoov/7day_grades",
    apiBaseUrl: "https://grades.example.invalid/api",
    token: "",
    profile: null,
    siteContent: {
      brandNameZh: "付尚未来",
      brandNameEn: "FUTSU",
      sidebarSubtitle: "付尚未来成绩分析平台",
      loginEyebrow: "FUTSU Studio",
      loginTitle: "付尚未来成绩分析与通知入口",
      loginDescription: "围绕成绩、分组、通知与家校触达打造统一入口，支持管理员、主任、老师、学生、家长五类角色。",
      dashboardEyebrow: "FUTSU OS",
      dashboardTitle: "付尚未来成绩中台",
      dashboardDescription: "连接老师决策、学生成长与家校触达，让成绩分析、分组协同和通知能力统一落地。",
      overviewTitle: "平台基线",
      overviewDescription: "先把账号、成绩、通知和同步链路拉齐，后面才能稳定接小程序、短信和更多学校数据。",
      authTitle: "角色与权限",
      authDescription: "管理员负责全局配置，主任可查看全年级成绩，老师管理班级与小组，学生和家长只看与自己相关的数据。",
      notifyTitle: "通知通道",
      notifyDescription: "网页内切换腾讯云 SMTP / 阿里云 SMTP，并为短信、小程序订阅消息留扩展位。",
      miniappTitle: "FUTSU 小程序",
      miniappDescription: "登录后按角色自动查看数据，同一个班级也可以绑定多位老师账号。"
    }
  },

  onLaunch() {
    const token = wx.getStorageSync("token") || "";
    const profile = wx.getStorageSync("profile") || null;
    this.globalData.token = token;
    this.globalData.profile = profile;
    this.loadSiteContent();
  },

  loadSiteContent() {
    if (siteContentRequest) {
      return siteContentRequest;
    }
    siteContentRequest = new Promise((resolve) => {
      wx.request({
        url: `${this.globalData.apiBaseUrl}/site-content`,
        method: "GET",
        timeout: 5000,
        success: (res) => {
          if (res.statusCode >= 200 && res.statusCode < 300 && res.data && typeof res.data === "object") {
            this.globalData.siteContent = {
              ...this.globalData.siteContent,
              ...res.data
            };
            ["logoUrl", "watermarkUrl"].forEach(key => {
              const path = this.globalData.siteContent[key];
              if (path && path.startsWith("/api/")) this.globalData.siteContent[key] = `${this.globalData.apiBaseUrl}${path.slice(4)}`;
            });
          }
          resolve(this.globalData.siteContent);
        },
        fail: () => {
          resolve(this.globalData.siteContent);
        },
        complete: () => {
          siteContentRequest = null;
        }
      });
    });
    return siteContentRequest;
  }
});
