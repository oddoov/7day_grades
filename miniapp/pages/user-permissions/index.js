const { request } = require("../../utils/request");
const { availableFeatures, refreshPermissions } = require("../../utils/permissions");

Page({
  data: { users: [], visibleUsers: [], keyword: "", page: 1, pages: 1, loading: false, saving: false, error: "", message: "", editing: null, options: [], selected: [] },
  onShow() { this.load(); },
  onPullDownRefresh() { this.load().finally(() => wx.stopPullDownRefresh()); },
  async load() {
    this.setData({ loading: true, error: "" });
    try {
      const profile = await refreshPermissions();
      if (!profile || profile.role !== "ADMIN") throw new Error("只有管理员可以配置用户权限");
      const users = await request("/users");
      this.setData({ users });
      this.filter();
    } catch (error) { this.setData({ error: error.message, users: [], visibleUsers: [] }); }
    finally { this.setData({ loading: false }); }
  },
  search(event) { this.setData({ keyword: event.detail.value, page: 1 }); this.filter(); },
  filter() {
    const keyword = this.data.keyword.trim().toLowerCase();
    const rows = this.data.users.filter(user => `${user.username} ${user.displayName}`.toLowerCase().includes(keyword));
    const pages = Math.max(1, Math.ceil(rows.length / 15));
    const page = Math.min(this.data.page, pages);
    this.setData({ visibleUsers: rows.slice((page - 1) * 15, page * 15), page, pages });
  },
  changePage(event) { this.setData({ page: this.data.page + Number(event.currentTarget.dataset.step) }); this.filter(); },
  edit(event) {
    const user = this.data.users.find(item => item.id === Number(event.currentTarget.dataset.id));
    if (!user) return;
    const selected = user.featurePermissions || [];
    this.setData({ editing: user, selected, options: availableFeatures(user.roleType).map(item => ({ ...item, checked: selected.includes(item.value) })), error: "", message: "" });
    wx.pageScrollTo({ scrollTop: 0, duration: 200 });
  },
  changePermissions(event) { this.setData({ selected: event.detail.value }); },
  cancel() { if (!this.data.saving) this.setData({ editing: null }); },
  async save() {
    if (this.data.saving || !this.data.editing) return;
    this.setData({ saving: true, error: "", message: "" });
    try {
      const saved = await request(`/users/${this.data.editing.id}/permissions`, { method: "PUT", data: { featurePermissions: this.data.selected } });
      this.setData({ users: this.data.users.map(user => user.id === saved.id ? saved : user), editing: null, message: `${saved.displayName} 的权限已保存` });
      this.filter();
    } catch (error) { this.setData({ error: error.message || "权限保存失败" }); }
    finally { this.setData({ saving: false }); }
  }
});
