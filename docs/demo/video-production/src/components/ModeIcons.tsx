import React from 'react';

interface ModeIconProps {
  mode: 'road' | 'rail' | 'air' | 'water';
  color: string;
  size?: number;
}

/** Crisp minimal stroke icons matching MotionAtlas's transport iconography */
export const ModeIcon: React.FC<ModeIconProps> = ({ mode, color, size = 24 }) => {
  switch (mode) {
    case 'road':
      return (
        <svg width={size} height={size} viewBox="0 0 24 24" fill="none">
          <path d="M6 20L9 4M18 20L15 4" stroke={color} strokeWidth="2.1" strokeLinecap="round" />
          <path d="M12 6V9M12 12V15M12 18V20" stroke={color} strokeWidth="2.1" strokeLinecap="round" />
        </svg>
      );
    case 'rail':
      return (
        <svg width={size} height={size} viewBox="0 0 24 24" fill="none">
          <rect x="6" y="3.5" width="12" height="13.5" rx="3" stroke={color} strokeWidth="2" />
          <path d="M6 11H18" stroke={color} strokeWidth="1.9" />
          <circle cx="9.2" cy="14" r="1.1" fill={color} />
          <circle cx="14.8" cy="14" r="1.1" fill={color} />
          <path d="M8.5 17L6.5 21M15.5 17L17.5 21M8 19.5H16" stroke={color} strokeWidth="2" strokeLinecap="round" />
        </svg>
      );
    case 'air':
      return (
        <svg width={size} height={size} viewBox="0 0 24 24" fill="none">
          <path
            d="M12 3L14.2 10L21 12.2V14.5L14.2 13.4L14 18.2L17 20V21.5L12 20.3L7 21.5V20L10 18.2L9.8 13.4L3 14.5V12.2L9.8 10L12 3Z"
            stroke={color}
            strokeWidth="1.8"
            strokeLinejoin="round"
          />
        </svg>
      );
    case 'water':
      return (
        <svg width={size} height={size} viewBox="0 0 24 24" fill="none">
          <path d="M5 13L7 17.5H17L19 13L12 10.5L5 13Z" stroke={color} strokeWidth="2" strokeLinejoin="round" />
          <path d="M9 11.5V7H15V11.5M12 7V4.5" stroke={color} strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
          <path d="M3.5 20.5C5.5 19.2 7.5 19.2 9.5 20.5C11.5 21.8 13.5 21.8 15.5 20.5C17.5 19.2 19.5 19.2 21 20.5" stroke={color} strokeWidth="1.9" strokeLinecap="round" />
        </svg>
      );
  }
};
