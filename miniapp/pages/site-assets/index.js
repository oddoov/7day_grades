const { request } = require("../../utils/request");
Page({
  data: { allowed: false, busy: false, error: "", message: "", siteContent: {}, logoDraft: "", watermarkDraft: "" },
  onLoad() {
    const allowed = (getApp().globalData.profile || {}).role === "ADMIN";
    this.setData({ allowed });
    if (allowed) this.refresh().catch(e => this.setData({ error: e.message || "加载失败" }));
  },
  async refresh() {
    const siteContent = await request("/site-content");
    this.applyContent(siteContent);
  },
  applyContent(content) {
    const app = getApp();
    ["logoUrl", "watermarkUrl"].forEach(key => { if (content[key] && content[key].startsWith("/api/")) content[key] = `${app.globalData.apiBaseUrl}${content[key].slice(4)}`; });
    app.globalData.siteContent = { ...app.globalData.siteContent, ...content };
    this.setData({ siteContent: app.globalData.siteContent });
  },
  choose(event) {
    if (this.data.busy) return;
    const kind = event.currentTarget.dataset.kind;
    wx.chooseMedia({ count: 1, mediaType: ["image"], sourceType: ["album", "camera"], sizeType: ["compressed"], success: result => {
      const file = result.tempFiles[0];
      if (file.size > 2 * 1024 * 1024) { this.setData({ error: "图片不能超过 2MB" }); return; }
      this.setData({ [`${kind}Draft`]: file.tempFilePath, error: "", message: "" });
    } });
  },
  async save(event) {
    if (this.data.busy) return;
    const kind = event.currentTarget.dataset.kind;
    const filePath = this.data[`${kind}Draft`];
    if (!filePath) return;
    this.setData({ busy: true, error: "", message: "" });
    try {
      const app = getApp();
      const result = await new Promise((resolve, reject) => wx.uploadFile({ url: `${app.globalData.apiBaseUrl}/settings/site-assets/${kind}`, filePath, name: "file", header: { Authorization: `Bearer ${app.globalData.token}` },
        success: res => {
          try { const body = JSON.parse(res.data); if (res.statusCode >= 200 && res.statusCode < 300) resolve(body); else reject(new Error(body.message || "上传失败")); }
          catch (_) { reject(new Error(res.statusCode === 413 ? "图片过大，请压缩后上传" : "上传失败，请检查服务状态")); }
        }, fail: () => reject(new Error("网络异常，图片未保存")) }));
      this.applyContent(result); this.setData({ [`${kind}Draft`]: "", message: "图片已保存" });
    } catch (e) { this.setData({ error: e.message || "保存失败" }); }
    finally { this.setData({ busy: false }); }
  },
  cancel(event) { this.setData({ [`${event.currentTarget.dataset.kind}Draft`]: "" }); },
  reset(event) {
    if (this.data.busy) return;
    const kind = event.currentTarget.dataset.kind;
    wx.showModal({ title: "恢复默认图片", content: "确认删除当前图片并恢复默认？", success: async res => {
      if (!res.confirm) return;
      this.setData({ busy: true, error: "", message: "" });
      try { this.applyContent(await request(`/settings/site-assets/${kind}`, { method: "DELETE" })); this.setData({ [`${kind}Draft`]: "", message: "已恢复默认图片" }); }
      catch (e) { this.setData({ error: e.message || "恢复失败" }); }
      finally { this.setData({ busy: false }); }
    } });
  }
});
