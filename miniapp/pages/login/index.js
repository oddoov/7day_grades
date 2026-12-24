const { request } = require("../../utils/request");

Page({
  copySourceUrl() { getApp().copySourceUrl(); },
  onLogoError() { this.setData({ "siteContent.logoUrl": "" }); },
  data: {
    username: "",
    password: "",
    loading: false,
    wechatLoading: false,
    error: "",
    siteContent: getApp().globalData.siteContent
  },

  onShow() {
    const app = getApp();
    this.setData({ siteContent: app.globalData.siteContent });
    app.loadSiteContent()
      .then((siteContent) => {
        this.setData({ siteContent });
      });
  },

  onUsernameChange(event) {
    this.setData({ username: event.detail.value, error: "" });
  },

  onPasswordChange(event) {
    this.setData({ password: event.detail.value, error: "" });
  },

  applyLoginResult(result) {
    const app = getApp();
    app.globalData.token = result.accessToken;
    app.globalData.profile = result;
    wx.setStorageSync("token", result.accessToken);
    wx.setStorageSync("profile", result);
  },

  requestWechatSubscriptions(result) {
    const templateIds = result.subscribeTemplateIds || [];
    if (!templateIds.length || !wx.requestSubscribeMessage) {
      return Promise.resolve();
    }
    return new Promise((resolve) => {
      wx.requestSubscribeMessage({
        tmplIds: templateIds,
        success: async (res) => {
          const disciplineTemplateId = result.disciplineSubscribeTemplateId || "";
          const gradeTemplateId = result.gradeSubscribeTemplateId || "";
          const disciplineAccepted = disciplineTemplateId
            ? res[disciplineTemplateId] === "accept"
            : false;
          const gradeAccepted = gradeTemplateId
            ? res[gradeTemplateId] === "accept"
            : false;
          const fallbackAccepted = !disciplineTemplateId && !gradeTemplateId
            ? templateIds.some((templateId) => res[templateId] === "accept")
            : false;
          const subscribeState = {};
          if (disciplineTemplateId) {
            subscribeState.disciplineNoticeEnabled = disciplineAccepted;
          }
          if (gradeTemplateId) {
            subscribeState.gradeNoticeEnabled = gradeAccepted;
          }
          if (!disciplineTemplateId && !gradeTemplateId) {
            subscribeState.disciplineNoticeEnabled = fallbackAccepted;
            subscribeState.gradeNoticeEnabled = fallbackAccepted;
          }
          try {
            await request("/auth/wechat/subscribe-state", {
              method: "POST",
              data: subscribeState
            });
          } catch (error) {}
          resolve();
        },
        fail: () => resolve()
      });
    });
  },

  phoneLoginErrorMessage(errMsg = "") {
    const message = String(errMsg || "");
    if (message.includes("network") || message.includes("网络") || message.includes("服务")) {
      return "手机号授权失败，请检查微信侧隐私声明和网络状态";
    }
    if (message.includes("deny") || message.includes("拒绝")) {
      return "你已拒绝手机号授权，请重新点击按钮";
    }
    if (message.includes("privacy") || message.includes("隐私")) {
      return "请先在微信中同意手机号授权";
    }
    return "需要授权手机号后才能快捷登录，请重新点击按钮授权";
  },

  async finishLogin(result) {
    this.applyLoginResult(result);
    await this.requestWechatSubscriptions(result);
    wx.reLaunch({ url: "/pages/grades/index" });
  },

  wxLoginCode() {
    return new Promise((resolve, reject) => {
      wx.login({
        success: (res) => {
          if (res.code) {
            resolve(res.code);
          } else {
            reject(new Error("登录凭证获取失败"));
          }
        },
        fail: (err) => {
          const message = err && err.errMsg ? String(err.errMsg) : "";
          if (message.includes("network") || message.includes("请求")) {
            reject(new Error("微信登录请求失败，请检查小程序网络与服务器配置"));
            return;
          }
          reject(new Error("登录失败，请稍后重试"));
        }
      });
    });
  },

  async submit() {
    if (this.data.loading || this.data.wechatLoading) {
      return;
    }
    if (!String(this.data.username || "").trim()) {
      this.setData({ error: "请输入用户名" });
      return;
    }
    if (!String(this.data.password || "").trim()) {
      this.setData({ error: "请输入密码" });
      return;
    }
    this.setData({ loading: true, error: "" });
    try {
      const result = await request("/auth/login", {
        method: "POST",
        data: {
          username: String(this.data.username || "").trim(),
          password: this.data.password
        }
      });
      await this.finishLogin(result);
    } catch (error) {
      this.setData({ error: error.message || "登录失败" });
    } finally {
      this.setData({ loading: false });
    }
  },

  async onWechatLogin() {
    if (this.data.loading || this.data.wechatLoading) {
      return;
    }
    this.setData({ wechatLoading: true, error: "" });
    try {
      const loginCode = await this.wxLoginCode();
      const result = await request("/auth/wechat/login", {
        method: "POST",
        data: { loginCode }
      });
      await this.finishLogin(result);
    } catch (error) {
      this.setData({ error: error.message || "当前账号未绑定，请使用手机号快捷登录" });
    } finally {
      this.setData({ wechatLoading: false });
    }
  },

  async onWechatPhoneLogin(event) {
    if (this.data.loading || this.data.wechatLoading) {
      return;
    }
    const phoneCode = event.detail && event.detail.code;
    if (!phoneCode) {
      this.setData({ error: this.phoneLoginErrorMessage(event.detail && event.detail.errMsg) });
      return;
    }
    this.setData({ wechatLoading: true, error: "" });
    try {
      const loginCode = await this.wxLoginCode();
      const result = await request("/auth/wechat/phone-login", {
        method: "POST",
        data: {
          loginCode,
          phoneCode
        }
      });
      await this.finishLogin(result);
    } catch (error) {
      this.setData({ error: error.message || "手机号登录失败，请检查是否已绑定账号" });
    } finally {
      this.setData({ wechatLoading: false });
    }
  }
});
