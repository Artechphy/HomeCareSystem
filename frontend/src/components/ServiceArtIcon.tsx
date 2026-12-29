import type { ServiceItem } from '@/types/domain';

type CategoryKind = ServiceItem['category'] | string;

/**
 * 老人端“常用服务”柔和生活风插画图标，按服务分类与名称动态匹配。
 */
export function ServiceArtIcon({ category, name }: { category: CategoryKind; name: string }) {
  const lower = `${category} ${name}`;

  if (lower.includes('做饭') || lower.includes('餐') || lower.includes('烹饪')) {
    return (
      <svg viewBox="0 0 88 88" className="elder-svc-svg" aria-hidden="true">
        <circle cx="44" cy="46" r="36" fill="#FFF2E0" />
        {/* Steam lines */}
        <path d="M36 22C34.5 19 37.5 16.5 36 13.5" stroke="#D99457" strokeWidth="2.6" strokeLinecap="round" fill="none" />
        <path d="M44 20C42.5 17 45.5 14.5 44 11.5" stroke="#D99457" strokeWidth="2.6" strokeLinecap="round" fill="none" />
        <path d="M52 22C50.5 19 53.5 16.5 52 13.5" stroke="#D99457" strokeWidth="2.6" strokeLinecap="round" fill="none" />
        {/* Handles */}
        <path d="M22 44H17C15.5 44 14.5 45.5 15 47C15.5 48.5 17 49 18.5 49H22" stroke="#C86A36" strokeWidth="3.5" strokeLinecap="round" fill="none" />
        <path d="M66 44H71C72.5 44 73.5 45.5 73 47C72.5 48.5 71 49 69.5 49H66" stroke="#C86A36" strokeWidth="3.5" strokeLinecap="round" fill="none" />
        {/* Pot body */}
        <path d="M23 39H65V56C65 62.6 59.6 68 53 68H35C28.4 68 23 62.6 23 56V39Z" fill="#DF8149" />
        <path d="M23 39H65V44H23V39Z" fill="#C96B36" />
        {/* Lid */}
        <path d="M21 38C21 33 27 29.5 44 29.5C61 29.5 67 33 67 38H21Z" fill="#EC9A62" />
        <circle cx="44" cy="28" r="3.8" fill="#C96B36" />
        {/* Soft shine */}
        <path d="M29 48V57" stroke="#F7C79E" strokeWidth="3" strokeLinecap="round" />
      </svg>
    );
  }

  if (lower.includes('衣') || lower.includes('洗')) {
    return (
      <svg viewBox="0 0 88 88" className="elder-svc-svg" aria-hidden="true">
        <circle cx="44" cy="46" r="36" fill="#EBF4FF" />
        {/* Folded clothes */}
        <rect x="26" y="29" width="36" height="11" rx="5.5" fill="#F8FAFC" stroke="#C9D8E8" strokeWidth="1.5" />
        <path d="M35 25C35 22.8 37 21 44 21C51 21 53 22.8 53 25V30H35V25Z" fill="#FFFFFF" stroke="#D6E2EE" strokeWidth="1.5" />
        {/* Blue towel draped */}
        <path d="M24 37C24 34 27 32 32 32H43C46 32 48 34 48 37V56C48 58 46.5 59.5 44.5 59.5H31.5C29.5 59.5 28 58 28 56V43L24 41V37Z" fill="#639CD6" />
        <path d="M32 38H44" stroke="#8FBCED" strokeWidth="2.2" strokeLinecap="round" />
        {/* Woven basket */}
        <path d="M20 40H68L63.5 65C63 67.5 60.8 69 58.2 69H29.8C27.2 69 25 67.5 24.5 65L20 40Z" fill="#E5BE8A" />
        <path d="M18 39.5C18 37.8 19.3 36.5 21 36.5H67C68.7 36.5 70 37.8 70 39.5C70 41.2 68.7 42.5 67 42.5H21C19.3 42.5 18 41.2 18 39.5Z" fill="#D5A66C" />
        {/* Basket weave texture */}
        <path d="M25 50H63M27 58H61" stroke="#C69458" strokeWidth="2" strokeLinecap="round" />
        <path d="M34 43L36 67M44 43V67M54 43L52 67" stroke="#C69458" strokeWidth="1.8" strokeLinecap="round" opacity="0.7" />
        {/* Towel overlap front */}
        <path d="M27 36H41V52C41 53.5 39.8 54.5 38.2 54.5H29.8C28.2 54.5 27 53.5 27 52V36Z" fill="#5A94CE" />
      </svg>
    );
  }

  if (lower.includes('散步') || lower.includes('陪同') || lower.includes('协助') || lower.includes('代购')) {
    return (
      <svg viewBox="0 0 88 88" className="elder-svc-svg" aria-hidden="true">
        <circle cx="44" cy="46" r="36" fill="#EAF7EC" />
        {/* Ground leaf tint */}
        <ellipse cx="44" cy="65" rx="26" ry="6" fill="#C7E6CB" />
        {/* Back sneaker */}
        <path d="M32 39C36 39 40 34 43 32L51 39C55 41 62 42 64 46C65 48 64 51 61 51H31C29 51 28 49 28 47V42C28 40 30 39 32 39Z" fill="#EE9E91" />
        <rect x="28" y="49.5" width="37" height="4.5" rx="2.2" fill="#FFFFFF" />
        {/* Front sneaker */}
        <path d="M23 48C27 48 31 43 34 41L42 48C46 50 53 51 55 55C56 57 55 60 52 60H22C20 60 19 58 19 56V51C19 49 21 48 23 48Z" fill="#F2ACA0" />
        <path d="M35 46L39 49M38 49L42 52" stroke="#FFFFFF" strokeWidth="2.2" strokeLinecap="round" />
        <rect x="19" y="58.5" width="37" height="4.8" rx="2.4" fill="#FFFFFF" />
        <path d="M19 62H55" stroke="#DCE5EE" strokeWidth="1.5" strokeLinecap="round" />
      </svg>
    );
  }

  // Default: 保洁整理 (warm sunlit broom + sparkles)
  return (
    <svg viewBox="0 0 88 88" className="elder-svc-svg" aria-hidden="true">
      <circle cx="44" cy="46" r="36" fill="#E8F4FF" />
      {/* Sparkles */}
      <path d="M24 31L25.5 35.5L30 37L25.5 38.5L24 43L22.5 38.5L18 37L22.5 35.5L24 31Z" fill="#F4C553" />
      <path d="M33 25L34 27.5L36.5 28.5L34 29.5L33 32L32 29.5L29.5 28.5L32 27.5L33 25Z" fill="#F7D57E" />
      {/* Handle */}
      <path d="M62 18L44 45" stroke="#C5884E" strokeWidth="5.5" strokeLinecap="round" />
      {/* Binding band */}
      <path d="M38 42L49 49L46.5 53L35.5 46L38 42Z" fill="#6AA1D5" />
      {/* Straw bristles */}
      <path d="M36 47L47 54L39 71C37 72 22 65 20 62L36 47Z" fill="#EAB862" />
      <path d="M38 49L26 64M41 51L31 67M44 53L36 69" stroke="#C88D38" strokeWidth="1.8" strokeLinecap="round" />
    </svg>
  );
}

/** 暖杏色合同/待确认文档图标 */
export function PendingDocIcon() {
  return (
    <svg viewBox="0 0 56 56" className="elder-pending-svg" aria-hidden="true">
      <circle cx="28" cy="28" r="26" fill="#FCECD2" />
      <rect x="17" y="14" width="22" height="28" rx="4" fill="#FFF9EE" stroke="#E5984B" strokeWidth="2.6" />
      <path d="M22 22H34M22 28H34M22 34H29" stroke="#E5984B" strokeWidth="2.5" strokeLinecap="round" />
    </svg>
  );
}
