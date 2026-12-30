import { useT } from '../i18n/useT';
import { toBanglaDigits } from '../domain';

interface Props {
  percent: number;
  size?: number;
  strokeWidth?: number;
  darkSurface?: boolean;
  showSubLabel?: boolean;
}

export function CircularThresholdGauge({
  percent,
  size = 116,
  strokeWidth = 10,
  darkSurface = true,
  showSubLabel = true,
}: Props) {
  const { isBn } = useT();
  const clamped = Math.min(100, Math.max(0, Math.round(percent)));
  const isOnTarget = clamped >= 80;

  const r = (size - strokeWidth) / 2;
  const cx = size / 2;
  const cy = size / 2;
  const circumference = 2 * Math.PI * r;
  const dashOffset = circumference - (clamped / 100) * circumference;

  const strokeColor = darkSurface
    ? isOnTarget
      ? '#6EE7B7'
      : '#FCA5A5'
    : isOnTarget
    ? '#0B6B53'
    : '#B91C1C';

  const trackColor = darkSurface ? 'rgba(255,255,255,0.22)' : '#E5ECE9';
  const numColor = darkSurface
    ? isOnTarget
      ? '#6EE7B7'
      : '#FCA5A5'
    : isOnTarget
    ? '#074E3C'
    : '#B91C1C';
  const subColor = darkSurface ? 'rgba(255,255,255,0.82)' : '#5C6460';

  // 80% threshold marker tick position
  const tickAngle = (-90 + 0.8 * 360) * (Math.PI / 180);
  const tickR1 = r - strokeWidth * 0.6;
  const tickR2 = r + strokeWidth * 0.6;
  const tx1 = cx + tickR1 * Math.cos(tickAngle);
  const ty1 = cy + tickR1 * Math.sin(tickAngle);
  const tx2 = cx + tickR2 * Math.cos(tickAngle);
  const ty2 = cy + tickR2 * Math.sin(tickAngle);

  const label = isBn ? `${toBanglaDigits(clamped)}%` : `${clamped}%`;

  return (
    <div className="relative inline-flex items-center justify-center shrink-0" style={{ width: size, height: size }}>
      <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} aria-label={`${clamped}%`}>
        <circle cx={cx} cy={cy} r={r} fill="none" stroke={trackColor} strokeWidth={strokeWidth} />
        <circle
          cx={cx}
          cy={cy}
          r={r}
          fill="none"
          stroke={strokeColor}
          strokeWidth={strokeWidth}
          strokeLinecap="round"
          strokeDasharray={circumference}
          strokeDashoffset={dashOffset}
          transform={`rotate(-90 ${cx} ${cy})`}
          style={{ transition: 'stroke-dashoffset 320ms ease, stroke 240ms ease' }}
        />
        <line
          x1={tx1}
          y1={ty1}
          x2={tx2}
          y2={ty2}
          stroke={darkSurface ? 'rgba(255,255,255,0.75)' : '#5C6460'}
          strokeWidth={2}
          strokeLinecap="round"
        />
      </svg>
      <div className="absolute inset-0 flex flex-col items-center justify-center text-center leading-tight">
        <span className="font-extrabold tracking-tight" style={{ color: numColor, fontSize: size * 0.23 }}>
          {label}
        </span>
        {showSubLabel && (
          <span className="font-medium mt-0.5" style={{ color: subColor, fontSize: Math.max(9.5, size * 0.095) }}>
            {isBn ? '১০০% লক্ষ্য' : '100% Goal'}
          </span>
        )}
      </div>
    </div>
  );
}
