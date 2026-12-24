const source = import.meta.env.VITE_SOURCE_URL || "https://github.com/oddoov/7day_grades";

export function SourceLinks() {
  return (
    <span className="source-links">
      <a href={source} target="_blank" rel="noopener noreferrer">查看源码</a>
      <span aria-hidden="true"> · </span>
      <a href="/LICENSE.txt" target="_blank" rel="noopener noreferrer">AGPL-3.0</a>
      <span aria-hidden="true"> · </span>
      <a href="/THIRD_PARTY_NOTICES.txt" target="_blank" rel="noopener noreferrer">第三方许可</a>
    </span>
  );
}
