export type SiteContent = {
  logoUrl?: string | null;
  watermarkUrl?: string | null;
  brandNameZh: string;
  brandNameEn: string;
  sidebarSubtitle: string;
  loginEyebrow: string;
  loginTitle: string;
  loginDescription: string;
  dashboardEyebrow: string;
  dashboardTitle: string;
  dashboardDescription: string;
  overviewTitle: string;
  overviewDescription: string;
  authTitle: string;
  authDescription: string;
  notifyTitle: string;
  notifyDescription: string;
  miniappTitle: string;
  miniappDescription: string;
};

export const DEFAULT_SITE_CONTENT: SiteContent = {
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
  miniappDescription: "登录后按角色自动查看数据，同一个班级也可以绑定多位老师账号。",
};
