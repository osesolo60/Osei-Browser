interface OseiLogoProps {
  size?: number;
  incognito?: boolean;
  className?: string;
}

export function OseiLogo({ size = 40, incognito = false, className = '' }: OseiLogoProps) {
  const outerFill = incognito ? '#334155' : '#1A56DB';
  const accentFill = incognito ? '#CBD5E1' : '#93C5FD';

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 108 108"
      fill="none"
      aria-label="Osei Browser logo"
      className={className}
    >
      <circle cx="54" cy="54" r="44" fill={outerFill} />
      <circle cx="54" cy="54" r="25" stroke="#FFFFFF" strokeWidth="7" />
      <path d="M54 36L63 54L54 72L45 54Z" fill={accentFill} />
      <path d="M54 36L63 54L54 54Z" fill="#FFFFFF" />
      <path d="M54 54L54 72L45 54Z" fill="#DBEAFE" />
    </svg>
  );
}
