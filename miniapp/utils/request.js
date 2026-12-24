const app = getApp();

let handlingUnauthorized = false;

const AUTH_FREE_PATHS = [
  "/site-content",
  "/auth/login",
  "/auth/wechat/login",
  "/auth/wechat/phone-login"
];

function isAuthFreePath(url = "") {
  return AUTH_FREE_PATHS.some((path) => url === path || url.startsWith(`${path}?`));
}

function clearLoginState() {
  app.globalData.token = "";
  app.globalData.profile = null;
  wx.removeStorageSync("token");
  wx.removeStorageSync("profile");
}

function handleUnauthorized(url = "") {
  if (isAuthFreePath(url) || handlingUnauthorized) {
    return;
  }
  handlingUnauthorized = true;
  clearLoginState();
  wx.showToast({
    title: "登录已过期，请重新登录",
    icon: "none"
  });
  setTimeout(() => {
    wx.reLaunch({
      url: "/pages/login/index",
      complete: () => {
        handlingUnauthorized = false;
      }
    });
  }, 600);
}

function request(url, options = {}) {
  return new Promise((resolve, reject) => {
    wx.request({
      url: `${app.globalData.apiBaseUrl}${url}`,
      method: options.method || "GET",
      data: options.data,
      timeout: options.timeout,
      responseType: options.responseType || "text",
      header: {
        "Content-Type": "application/json",
        ...(app.globalData.token ? { Authorization: `Bearer ${app.globalData.token}` } : {}),
        ...(options.header || {})
      },
      success(res) {
        if (res.statusCode >= 200 && res.statusCode < 300) {
          resolve(res.data);
          return;
        }
        if (res.data instanceof ArrayBuffer) {
          try {
            const encoded = Array.from(new Uint8Array(res.data)).map(byte => `%${byte.toString(16).padStart(2, "0")}`).join("");
            res.data = JSON.parse(decodeURIComponent(encoded));
          } catch (_) { res.data = { message: "导出失败，请重试" }; }
        }
        const error = normalizeRequestError(res);
        if (res.statusCode === 401) {
          handleUnauthorized(url);
          if (!isAuthFreePath(url)) {
            error.message = "登录已过期，请重新登录";
          }
        }
        reject(error);
      },
      fail(err) {
        reject({
          ...err,
          message: normalizeNetworkError(err)
        });
      }
    });
  });
}

function normalizeRequestError(res = {}) {
  const data = res.data;
  const fallback = `请求失败（${res.statusCode || "未知状态"}）`;
  if (data && typeof data === "object") {
    return {
      ...data,
      message: data.message || data.error || fallback
    };
  }
  if (typeof data === "string" && data.trim()) {
    return { message: data.trim() };
  }
  return { message: fallback };
}

function normalizeNetworkError(err = {}) {
  const raw = err.errMsg || "";
  if (raw.includes("timeout")) {
    return "网络请求超时，请稍后重试";
  }
  if (raw.includes("fail") || raw.includes("request")) {
    return "网络连接失败，请检查网络后重试";
  }
  return raw || "网络请求失败";
}

module.exports = {
  request
};
