import type { ReactNode } from 'react';
import type { Route } from '../hooks/useHashRoute';

interface NavItem {
  route: Route;
  label: string;
  icon: ReactNode;
}

const svgProps = {
  width: 22,
  height: 22,
  viewBox: '0 0 24 24',
  fill: 'none',
  stroke: 'currentColor',
  strokeWidth: 1.8,
  strokeLinecap: 'round' as const,
  strokeLinejoin: 'round' as const,
  'aria-hidden': true,
};

const ITEMS: NavItem[] = [
  {
    route: 'home',
    label: 'Home',
    icon: (
      <svg {...svgProps}>
        <path d="M4 11l8-7 8 7" />
        <path d="M6 10v10h12V10" />
      </svg>
    ),
  },
  {
    route: 'practice',
    label: 'Practice',
    icon: (
      <svg {...svgProps}>
        <path d="M5 4h11a3 3 0 0 1 3 3v13H8a3 3 0 0 1-3-3z" />
        <path d="M9 9h6M9 13h4" />
      </svg>
    ),
  },
  {
    route: 'profile',
    label: 'Profile',
    icon: (
      <svg {...svgProps}>
        <circle cx="12" cy="8" r="4" />
        <path d="M4 21c1-4 4-6 8-6s7 2 8 6" />
      </svg>
    ),
  },
];

const DEV_ITEM: NavItem = {
  route: 'dev',
  label: 'Dev',
  icon: (
    <svg {...svgProps}>
      <path d="M8 8l-4 4 4 4M16 8l4 4-4 4M13.5 5l-3 14" />
    </svg>
  ),
};

interface AppNavProps {
  route: Route;
  showDev: boolean;
}

export function AppNav({ route, showDev }: AppNavProps) {
  const items = showDev ? [...ITEMS, DEV_ITEM] : ITEMS;
  return (
    <nav className="app-nav" aria-label="Main">
      {items.map((item) => (
        <a
          key={item.route}
          href={`#/${item.route}`}
          className={`app-nav-link${route === item.route ? ' is-active' : ''}`}
          aria-current={route === item.route ? 'page' : undefined}
        >
          {item.icon}
          <span>{item.label}</span>
        </a>
      ))}
    </nav>
  );
}
