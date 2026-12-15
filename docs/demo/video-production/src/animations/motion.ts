import { Easing, interpolate, spring } from 'remotion';

export const SPRING_SMOOTH = {
  damping: 26,
  mass: 0.9,
  stiffness: 115,
} as const;

export const SPRING_GENTLE = {
  damping: 30,
  mass: 1.05,
  stiffness: 90,
} as const;

export function fadeIn(frame: number, start: number, duration = 20): number {
  return interpolate(frame, [start, start + duration], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.out(Easing.cubic),
  });
}

export function fadeOut(frame: number, start: number, duration = 18): number {
  return interpolate(frame, [start, start + duration], [1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: Easing.in(Easing.cubic),
  });
}

export function fadeInOut(
  frame: number,
  inStart: number,
  inDur: number,
  outStart: number,
  outDur: number,
): number {
  return Math.min(fadeIn(frame, inStart, inDur), fadeOut(frame, outStart, outDur));
}

export function slideUp(frame: number, fps: number, delay = 0, distance = 22): {
  opacity: number;
  transform: string;
} {
  const p = spring({
    frame: Math.max(0, frame - delay),
    fps,
    config: SPRING_SMOOTH,
  });
  const y = interpolate(p, [0, 1], [distance, 0]);
  return {
    opacity: interpolate(p, [0, 0.72], [0, 1], { extrapolateRight: 'clamp' }),
    transform: `translate3d(0, ${y.toFixed(2)}px, 0)`,
  };
}

/**
 * Exact Euclidean arc-length interpolation along an arbitrary polyline.
 * Guarantees animated signal packets travel at constant speed strictly along
 * every orthogonal corner of an SVG connector arrow—zero diagonal shortcuts,
 * zero teleporting.
 */
export function pointAlongPolyline(
  points: ReadonlyArray<readonly [number, number]>,
  progress: number,
): { x: number; y: number } {
  if (points.length === 0) return { x: 0, y: 0 };
  if (points.length === 1) return { x: points[0][0], y: points[0][1] };

  const t = Math.max(0, Math.min(1, progress));
  const segLengths: number[] = [];
  let total = 0;

  for (let i = 0; i < points.length - 1; i++) {
    const dx = points[i + 1][0] - points[i][0];
    const dy = points[i + 1][1] - points[i][1];
    const len = Math.hypot(dx, dy);
    segLengths.push(len);
    total += len;
  }

  if (total <= 0) return { x: points[0][0], y: points[0][1] };

  let target = t * total;
  for (let i = 0; i < segLengths.length; i++) {
    const len = segLengths[i];
    if (target <= len || i === segLengths.length - 1) {
      const localT = len > 0 ? target / len : 0;
      return {
        x: points[i][0] + (points[i + 1][0] - points[i][0]) * localT,
        y: points[i][1] + (points[i + 1][1] - points[i][1]) * localT,
      };
    }
    target -= len;
  }

  const last = points[points.length - 1];
  return { x: last[0], y: last[1] };
}
