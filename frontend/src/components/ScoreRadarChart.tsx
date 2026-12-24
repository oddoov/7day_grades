import { useId, useMemo } from "react";

export type ScoreRadarSubject = {
  key: string;
  label: string;
  score: number | null | undefined;
  maxScore: number;
};

type NormalizedSubject = ScoreRadarSubject & {
  scoreValue: number;
  maxValue: number;
  ratio: number;
};

type Point = {
  x: number;
  y: number;
};

type Props = {
  subjects: ScoreRadarSubject[];
  title?: string;
  className?: string;
};

const WIDTH = 360;
const HEIGHT = 344;
const CENTER_X = 180;
const CENTER_Y = 166;
const RADIUS = 112;
const RING_LEVELS = [0.25, 0.5, 0.75, 1];

function finiteScore(value: number | null | undefined) {
  if (value === null || value === undefined) {
    return null;
  }
  const numeric = Number(value);
  return Number.isFinite(numeric) ? numeric : null;
}

function finiteMaxScore(value: number) {
  const numeric = Number(value);
  return Number.isFinite(numeric) && numeric > 0 ? numeric : 100;
}

function pointFor(index: number, count: number, ratio: number, radius = RADIUS): Point {
  const angle = -Math.PI / 2 + (Math.PI * 2 * index) / count;
  return {
    x: CENTER_X + Math.cos(angle) * radius * ratio,
    y: CENTER_Y + Math.sin(angle) * radius * ratio,
  };
}

function polygonPoints(count: number, ratio: number) {
  return Array.from({ length: count }, (_, index) => pointFor(index, count, ratio))
    .map((point) => `${point.x.toFixed(2)},${point.y.toFixed(2)}`)
    .join(" ");
}

function formatScore(value: number) {
  return Number.isInteger(value) ? String(value) : value.toFixed(1).replace(/\.0$/, "");
}

export function ScoreRadarChart({ subjects, title = "各学科表现", className = "" }: Props) {
  const titleId = useId();
  const descriptionId = useId();
  const gradientId = useId().replace(/:/g, "");
  const normalizedSubjects = useMemo<NormalizedSubject[]>(() => subjects.flatMap((subject) => {
    const scoreValue = finiteScore(subject.score);
    if (scoreValue === null) {
      return [];
    }
    const configuredMax = finiteMaxScore(subject.maxScore);
    // Keep percentages meaningful when an imported exam uses a larger full score.
    const maxValue = Math.max(configuredMax, scoreValue);
    return [{
      ...subject,
      scoreValue: Math.max(0, scoreValue),
      maxValue,
      ratio: Math.min(Math.max(scoreValue / maxValue, 0), 1),
    }];
  }), [subjects]);

  const count = normalizedSubjects.length;
  const axisPoints = count > 0
    ? normalizedSubjects.map((_, index) => pointFor(index, count, 1))
    : [];
  const valuePoints = count > 0
    ? normalizedSubjects.map((subject, index) => pointFor(index, count, subject.ratio))
    : [];
  const valuePointText = valuePoints.map((point) => `${point.x.toFixed(2)},${point.y.toFixed(2)}`).join(" ");
  const axisLabelPoints = count > 0
    ? normalizedSubjects.map((_, index) => pointFor(index, count, 1.18))
    : [];
  const hasPolygon = count >= 3;
  const classNames = ["score-radar-chart", className].filter(Boolean).join(" ");

  if (!count) {
    return (
      <section className={`${classNames} score-radar-chart--empty`} aria-label={`${title}，暂无数据`}>
        <div className="score-radar-empty-mark" aria-hidden="true">◇</div>
        <strong>{title}</strong>
        <span>暂无足够的科目成绩</span>
      </section>
    );
  }

  return (
    <section className={classNames} aria-labelledby={titleId}>
      <div className="score-radar-heading">
        <div>
          <h4 id={titleId}>{title}</h4>
          <p>{count} 个科目已录入，按各科满分归一化</p>
        </div>
        <span className="score-radar-scale">满分 = 100%</span>
      </div>
      <svg
        className="score-radar-svg"
        viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
        role="img"
        aria-labelledby={`${titleId} ${descriptionId}`}
      >
        <title id={descriptionId}>{normalizedSubjects.map((subject) => `${subject.label}${formatScore(subject.scoreValue)}分`).join("，")}</title>
        <defs>
          <linearGradient id={gradientId} x1="0" y1="0" x2="1" y2="1">
            <stop offset="0%" stopColor="var(--ui-primary, #277f8f)" stopOpacity="0.46" />
            <stop offset="100%" stopColor="var(--ui-accent, #e19b52)" stopOpacity="0.2" />
          </linearGradient>
        </defs>
        {RING_LEVELS.map((level) => (
          <polygon
            className="score-radar-ring"
            key={level}
            points={polygonPoints(count, level)}
          />
        ))}
        {axisPoints.map((point, index) => {
          const labelPoint = axisLabelPoints[index];
          const subject = normalizedSubjects[index];
          const anchor = labelPoint.x < CENTER_X - 8 ? "end" : labelPoint.x > CENTER_X + 8 ? "start" : "middle";
          return (
            <g key={subject.key}>
              <line className="score-radar-axis" x1={CENTER_X} y1={CENTER_Y} x2={point.x} y2={point.y} />
              <text className="score-radar-label" x={labelPoint.x} y={labelPoint.y} textAnchor={anchor}>
                {subject.label}
              </text>
              <text className="score-radar-value" x={labelPoint.x} y={labelPoint.y + 16} textAnchor={anchor}>
                {formatScore(subject.scoreValue)} / {formatScore(subject.maxValue)}
              </text>
            </g>
          );
        })}
        {hasPolygon ? (
          <polygon className="score-radar-area" points={valuePointText} fill={`url(#${gradientId})`} />
        ) : null}
        {valuePoints.map((point, index) => (
          <circle
            className="score-radar-point"
            key={normalizedSubjects[index].key}
            cx={point.x}
            cy={point.y}
            r="4.5"
          >
            <title>{`${normalizedSubjects[index].label} ${formatScore(normalizedSubjects[index].scoreValue)} / ${formatScore(normalizedSubjects[index].maxValue)}`}</title>
          </circle>
        ))}
        {!hasPolygon ? (
          <text className="score-radar-hint" x={CENTER_X} y={CENTER_Y + 5} textAnchor="middle">
            录入 3 个以上科目后显示区域
          </text>
        ) : null}
      </svg>
      <div className="score-radar-legend" aria-label="科目得分明细">
        {subjects.map((subject) => {
          const score = finiteScore(subject.score);
          return (
            <span key={subject.key} className={score === null ? "is-missing" : ""}>
              <i aria-hidden="true" />
              <b>{subject.label}</b>
              {score === null ? "暂无" : `${formatScore(score)} / ${formatScore(Math.max(finiteMaxScore(subject.maxScore), score))}`}
            </span>
          );
        })}
      </div>
    </section>
  );
}
