import React from 'react';
import { Easing, interpolate } from 'remotion';

interface MotionAtlasIconProps {
  size?: number;
  /** 0..1 animation progress for arc sweep, trajectory draw, and beacon glow */
  progress?: number;
  borderRadius?: number;
  style?: React.CSSProperties;
}

/**
 * Exact animated SVG recreation of MotionAtlas's native Android adaptive launcher icon
 * derived directly from:
 * - app/src/main/res/drawable/ic_launcher_background.xml
 * - app/src/main/res/drawable/ic_launcher_foreground.xml
 */
export const MotionAtlasIcon: React.FC<MotionAtlasIconProps> = ({
  size = 180,
  progress = 1,
  borderRadius = 40,
  style,
}) => {
  const arcProg = interpolate(progress, [0.05, 0.65], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.out(Easing.cubic),
  });
  const routeProg = interpolate(progress, [0.3, 0.85], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.out(Easing.cubic),
  });
  const beaconScale = interpolate(progress, [0.7, 1], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.out(Easing.back(1.6)),
  });

  // Approximate path lengths for crisp stroke-dasharray reveal
  const activeArcLength = 74;
  const routeLength = 54;

  return (
    <div
      style={{
        width: size,
        height: size,
        borderRadius,
        overflow: 'hidden',
        boxShadow: '0 22px 50px rgba(1, 33, 105, 0.22), 0 6px 16px rgba(23, 38, 61, 0.12)',
        ...style,
      }}
    >
      <svg
        width={size}
        height={size}
        viewBox="0 0 108 108"
        xmlns="http://www.w3.org/2000/svg"
      >
        <defs>
          <radialGradient id="maIconBg" cx="54" cy="46" r="78" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stopColor="#1D2E45" />
            <stop offset="62%" stopColor="#111C2B" />
            <stop offset="100%" stopColor="#0B111B" />
          </radialGradient>
          <linearGradient id="maSpeedSweep" x1="32" y1="68" x2="72" y2="38" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stopColor="#49D49D" />
            <stop offset="55%" stopColor="#5CA8FF" />
            <stop offset="100%" stopColor="#9BC2FF" />
          </linearGradient>
        </defs>

        {/* Background */}
        <rect x="0" y="0" width="108" height="108" fill="url(#maIconBg)" />

        {/* Atlas graticule rings & crosshairs */}
        <circle cx="54" cy="54" r="36" fill="none" stroke="#78A9FF" strokeOpacity="0.14" strokeWidth="0.9" />
        <circle cx="54" cy="54" r="28" fill="none" stroke="#FFFFFF" strokeOpacity="0.09" strokeWidth="0.65" />
        <path
          d="M54,14 L54,22 M54,86 L54,94 M14,54 L22,54 M86,54 L94,54"
          stroke="#78A9FF"
          strokeOpacity="0.18"
          strokeWidth="1"
          strokeLinecap="round"
        />

        {/* Outer 240-degree track arc */}
        <path
          d="M32.35,68.5 A25,25 0 1,1 75.65,68.5"
          fill="none"
          stroke="#FFFFFF"
          strokeOpacity="0.22"
          strokeWidth="4.2"
          strokeLinecap="round"
        />

        {/* Active speed progress sweep */}
        <path
          d="M32.35,68.5 A25,25 0 0,1 71.68,38.32"
          fill="none"
          stroke="url(#maSpeedSweep)"
          strokeWidth="4.6"
          strokeLinecap="round"
          strokeDasharray={activeArcLength}
          strokeDashoffset={activeArcLength * (1 - arcProg)}
        />

        {/* Dial ticks */}
        <path
          d="M54,36 L54,39.5 M35.5,56 L39,56 M69,56 L72.5,56 M40.9,42.9 L43.4,45.4"
          fill="none"
          stroke="#DCEBFF"
          strokeOpacity={0.55 * arcProg}
          strokeWidth="1.8"
          strokeLinecap="round"
        />

        {/* Stylized rising trajectory */}
        <path
          d="M36,70 L47,57.5 L54.5,63 L69.5,43.5"
          fill="none"
          stroke="#FFFFFF"
          strokeWidth="4.4"
          strokeLinecap="round"
          strokeLinejoin="round"
          strokeDasharray={routeLength}
          strokeDashoffset={routeLength * (1 - routeProg)}
        />

        {/* Origin emerald dot */}
        <circle cx="36" cy="70" r={3.4 * Math.min(1, routeProg * 2.5)} fill="#49D49D" />

        {/* Destination heading beacon */}
        <g transform={`translate(69.5, 43.5) scale(${beaconScale})`}>
          <circle cx="0" cy="0" r="7" fill="#78A9FF" fillOpacity="0.28" />
          <circle cx="0" cy="0" r="4.2" fill="#78A9FF" />
          <circle cx="0" cy="0" r="2.1" fill="#FFFFFF" />
        </g>

        {/* Baseline accent */}
        <path
          d="M45,76.5 L63,76.5"
          stroke="#78A9FF"
          strokeOpacity={0.42 * arcProg}
          strokeWidth="2.4"
          strokeLinecap="round"
        />
      </svg>
    </div>
  );
};
