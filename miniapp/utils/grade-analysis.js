const subjects = [
  { key: "total", label: "总分" }, { key: "chinese", label: "语文" }, { key: "math", label: "数学" },
  { key: "english", label: "英语" }, { key: "physics", label: "物理" }, { key: "chemistry", label: "化学" },
  { key: "biology", label: "生物" }, { key: "history", label: "历史" }, { key: "politics", label: "政治" }, { key: "geography", label: "地理" }
];
function numberText(value) { return value == null ? "—" : String(Number(Number(value).toFixed(2))); }
function changeText(value, rank) {
  if (value == null) return "暂无可比数据";
  if (value === 0) return "持平";
  return rank ? `${value > 0 ? "上升" : "下降"} ${Math.abs(value)} 名` : `${value > 0 ? "+" : ""}${numberText(value)} 分`;
}
module.exports = { subjects, numberText, changeText };
