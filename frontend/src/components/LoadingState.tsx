type Props = {
  label?: string;
  compact?: boolean;
};

export function LoadingState({ label = "加载中", compact = false }: Props) {
  return (
    <div className={compact ? "loading-state compact" : "loading-state"} aria-live="polite">
      <span className="loading-ring" aria-hidden="true">
        <span />
      </span>
      <span className="loading-label">{label}</span>
      {!compact ? (
        <span className="loading-dots" aria-hidden="true">
          <i />
          <i />
          <i />
        </span>
      ) : null}
    </div>
  );
}

export function InlineLoading({ label = "处理中" }: Props) {
  return <LoadingState label={label} compact />;
}
