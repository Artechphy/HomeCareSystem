import type { RoleCode } from '@/types/domain';

interface BrandLogoProps {
  portal: RoleCode;
  size?: number;
  showWordmark?: boolean;
}

const PORTAL_COLORS: Record<RoleCode, { stroke: string; heart: string; text: string }> = {
  ELDER: { stroke: '#185E99', heart: '#E57958', text: '#153B58' },
  WORKER: { stroke: '#1F7083', heart: '#1F7083', text: '#163D49' },
  ADMIN: { stroke: '#FFFFFF', heart: '#FFFFFF', text: '#FFFFFF' },
};

/**
 * 统一屋顶爱心标志：三端共用同一几何轮廓，仅按门户主色换色。
 */
export function BrandLogo({ portal, size = 34, showWordmark = true }: BrandLogoProps) {
  const palette = PORTAL_COLORS[portal];
  return (
    <span className="hc-brand-lockup">
      <svg
        width={size}
        height={Math.round(size * 0.9)}
        viewBox="0 0 40 36"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
        aria-hidden="true"
        className="hc-brand-svg"
      >
        {/* Unified Roof + Side Walls outline */}
        <path
          d="M4.5 17.5L20 5.5L35.5 17.5"
          stroke={palette.stroke}
          strokeWidth="3.2"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
        <path
          d="M9.5 15.5V29C9.5 30.3807 10.6193 31.5 12 31.5H28C29.3807 31.5 30.5 30.3807 30.5 29V15.5"
          stroke={palette.stroke}
          strokeWidth="3"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
        {/* Centered Heart inside */}
        <path
          d="M20 26.8C20 26.8 14.3 23.1 14.3 19.3C14.3 17.5 15.65 16.2 17.35 16.2C18.45 16.2 19.42 16.82 20 17.72C20.58 16.82 21.55 16.2 22.65 16.2C24.35 16.2 25.7 17.5 25.7 19.3C25.7 23.1 20 26.8 20 26.8Z"
          stroke={palette.heart}
          strokeWidth="2.4"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      </svg>
      {showWordmark && (
        <span className="hc-brand-wordmark" style={{ color: palette.text }}>
          安居照护
        </span>
      )}
    </span>
  );
}

/** 暖杏色晨光图标（老人端问候栏） */
export function SunriseGreetingIcon({ size = 38 }: { size?: number }) {
  return (
    <svg
      width={size}
      height={Math.round(size * 0.72)}
      viewBox="0 0 44 32"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      aria-hidden="true"
    >
      <path d="M22 4V8.5" stroke="#F0A54B" strokeWidth="2.8" strokeLinecap="round" />
      <path d="M10.5 9.2L13.6 12.3" stroke="#F0A54B" strokeWidth="2.8" strokeLinecap="round" />
      <path d="M33.5 9.2L30.4 12.3" stroke="#F0A54B" strokeWidth="2.8" strokeLinecap="round" />
      <path d="M5.5 19H9.5" stroke="#F5C072" strokeWidth="2.6" strokeLinecap="round" />
      <path d="M34.5 19H38.5" stroke="#F5C072" strokeWidth="2.6" strokeLinecap="round" />
      <path
        d="M12.5 23.5C12.5 18.2533 16.7533 14 22 14C27.2467 14 31.5 18.2533 31.5 23.5"
        fill="#F8C678"
      />
      <path d="M5 24.5H39" stroke="#F0A54B" strokeWidth="2.6" strokeLinecap="round" />
      <path d="M10 28.5H34" stroke="#F7D59C" strokeWidth="2.2" strokeLinecap="round" />
    </svg>
  );
}
