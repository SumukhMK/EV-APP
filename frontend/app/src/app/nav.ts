import type { SvgIconComponent } from '@mui/icons-material';
import { matchPath } from 'react-router-dom';
import type { UserRole } from '../types';
import SpeedIcon from '@mui/icons-material/SpeedOutlined';
import TodayIcon from '@mui/icons-material/TodayOutlined';
import TwoWheelerIcon from '@mui/icons-material/TwoWheelerOutlined';
import HandymanIcon from '@mui/icons-material/HandymanOutlined';
import PeopleIcon from '@mui/icons-material/PeopleOutlineOutlined';
import PersonAddIcon from '@mui/icons-material/PersonAddAltOutlined';
import ReceiptIcon from '@mui/icons-material/ReceiptLongOutlined';
import TodayMoneyIcon from '@mui/icons-material/EventAvailableOutlined';
import AdminIcon from '@mui/icons-material/ManageAccountsOutlined';
import HistoryIcon from '@mui/icons-material/HistoryOutlined';

/**
 * Single source of truth for navigation. The router builds from the same
 * paths, so a screen cannot exist without a way to reach it, and a nav item
 * cannot point at a route that was never built.
 *
 * `owner` records who is building the screen — SMK has the shell, the
 * dashboard and the vehicle flow; Abhiram has the rider flow. Anything marked
 * `unassigned` still needs a name against it.
 */
export type ScreenOwner = 'smk' | 'abhiram' | 'unassigned';

export interface NavItem {
  label: string;
  path: string;
  icon: SvgIconComponent;
  owner: ScreenOwner;
  /**
   * Artboard number in the signed-off wireframe. Absent for the few screens
   * that were never drawn — tooling, not product.
   */
  artboard?: number;
}

export interface NavSection {
  heading: string;
  items: NavItem[];
  /**
   * Which roles see this section. The rail hides a section a role has no
   * business in — a service manager never sees Money, a fleet hand never sees
   * Admin — so nobody scans past screens they cannot use. This mirrors the
   * server-side rules that will gate the same routes for real once auth lands;
   * it is a convenience here, not a control.
   */
  roles: UserRole[];
}

const STAFF_ROLES: UserRole[] = ['SUPER_ADMIN', 'FLEET_ADMIN', 'FLEET_STAFF', 'SERVICE_MANAGER'];

export const NAV: NavSection[] = [
  {
    heading: 'My rental',
    roles: ['RIDER'],
    items: [
      { label: 'Home', path: '/rider/home', icon: SpeedIcon, owner: 'unassigned' },
      { label: 'My Vehicle', path: '/rider/vehicle', icon: TwoWheelerIcon, owner: 'unassigned' },
      { label: 'Service', path: '/rider/service', icon: HandymanIcon, owner: 'unassigned' },
      { label: 'Payments', path: '/rider/payments', icon: ReceiptIcon, owner: 'unassigned' },
      { label: 'Profile', path: '/rider/profile', icon: PeopleIcon, owner: 'unassigned' },
    ],
  },
  {
    heading: 'Operations',
    roles: STAFF_ROLES,
    items: [
      { label: "Today's operations", path: '/operations/today', icon: TodayIcon, owner: 'smk', artboard: 21 },
    ],
  },
  {
    heading: 'Fleet',
    roles: STAFF_ROLES,
    items: [
      { label: 'Dashboard', path: '/dashboard', icon: SpeedIcon, owner: 'smk', artboard: 2 },
      { label: 'Vehicles', path: '/vehicles', icon: TwoWheelerIcon, owner: 'smk', artboard: 3 },
    ],
  },
  {
    heading: 'Service management',
    roles: STAFF_ROLES,
    items: [
      // QC queue and Help desk were the same jobs again; Job cards searches and filters all of them.
      { label: 'Job cards', path: '/service/queues', icon: HandymanIcon, owner: 'smk', artboard: 22 },
    ],
  },
  {
    heading: 'Riders',
    // The workshop role (service manager) works bikes, not riders.
    roles: ['SUPER_ADMIN', 'FLEET_ADMIN', 'FLEET_STAFF'],
    items: [
      { label: 'Riders', path: '/riders', icon: PeopleIcon, owner: 'abhiram', artboard: 7 },
      { label: 'Onboard rider', path: '/riders/onboard', icon: PersonAddIcon, owner: 'abhiram', artboard: 9 },
    ],
  },
  {
    heading: 'Money',
    // Money is an admin responsibility; staff and workshop never touch it.
    roles: ['SUPER_ADMIN', 'FLEET_ADMIN'],
    items: [
      { label: 'Collections', path: '/payments/collections', icon: ReceiptIcon, owner: 'smk', artboard: 15 },
      { label: 'Payments received', path: '/payments/today', icon: TodayMoneyIcon, owner: 'smk', artboard: 17 },
    ],
  },
  {
    heading: 'Admin',
    roles: ['SUPER_ADMIN', 'FLEET_ADMIN'],
    items: [
      { label: 'Users & roles', path: '/users', icon: AdminIcon, owner: 'smk', artboard: 18 },
      { label: 'Audit log', path: '/audit', icon: HistoryIcon, owner: 'smk', artboard: 19 },
    ],
  },
];

export const ALL_NAV_ITEMS = NAV.flatMap((s) => s.items);

/** The sections a role is allowed to see, in rail order. */
export function navForRole(role: UserRole): NavSection[] {
  return NAV.filter((section) => section.roles.includes(role));
}

/**
 * The screens that are not nav items but still belong to a role.
 *
 * A nav item carries its section's roles, so the table below only has to name
 * what the rail never links to directly: a detail route reached by clicking a
 * row, and the vehicle screens that sit under an unrestricted section but are
 * not open to everyone who can see the list. RBAC.md §1 is the specification.
 */
const EXTRA_ROUTE_ROLES: Array<[string, UserRole[]]> = [
  // Reached from the riders list, which the workshop role never sees.
  ['/riders/:riderId', ['SUPER_ADMIN', 'FLEET_ADMIN', 'FLEET_STAFF']],
  // Reached from Collections; money is admin work.
  ['/payments/riders/:riderId', ['SUPER_ADMIN', 'FLEET_ADMIN']],
  // Old addresses that now redirect into Collections.
  ['/payments/run', ['SUPER_ADMIN', 'FLEET_ADMIN']],
  ['/payments/run/:riderId', ['SUPER_ADMIN', 'FLEET_ADMIN']],
  ['/payments/overdue', ['SUPER_ADMIN', 'FLEET_ADMIN']],
  // Fleet is an unrestricted section — every role reads the list and a bike's
  // record — but inducting a bike is fleet work (RBAC.md §4 conflict 1) and
  // correcting the record is not fleet-staff work.
  ['/vehicles/new', ['SUPER_ADMIN', 'FLEET_ADMIN', 'FLEET_STAFF']],
  ['/vehicles/bulk-upload', ['SUPER_ADMIN', 'FLEET_ADMIN', 'FLEET_STAFF']],
  ['/vehicles/:vehicleId/edit', ['SUPER_ADMIN', 'FLEET_ADMIN']],
  // Started from the rider record with the rider filled in, so not in the rail.
  ['/assignments/assign', ['SUPER_ADMIN', 'FLEET_ADMIN', 'FLEET_STAFF']],
  ['/assignments/exchange', ['SUPER_ADMIN', 'FLEET_ADMIN', 'FLEET_STAFF']],
  ['/assignments/deboard', ['SUPER_ADMIN', 'FLEET_ADMIN', 'FLEET_STAFF']],
  // Design tooling: not in the rail, but not for every role either.
  ['/flows', ['SUPER_ADMIN', 'FLEET_ADMIN']],
  ['/design-tokens', ['SUPER_ADMIN', 'FLEET_ADMIN']],
];

const GATED_ROUTES: Array<[string, UserRole[]]> = [
  ...NAV.flatMap(
    (section) => section.items.map((item) => [item.path, section.roles] as [string, UserRole[]]),
  ),
  ...EXTRA_ROUTE_ROLES,
].sort((a, b) => b[0].split('/').length - a[0].split('/').length);

/**
 * Staff-only detail routes inherit staff access. Rider routes always opt in explicitly.
 *
 * Patterns are matched with the router's own matcher, so `:riderId` here means
 * what it means in the route table and the two cannot drift on a technicality.
 */
export function rolesForPath(pathname: string): UserRole[] {
  if (pathname === '/') return [...STAFF_ROLES, 'RIDER'];
  for (const [pattern, roles] of GATED_ROUTES) {
    if (matchPath({ path: pattern, end: true }, pathname)) return roles;
  }
  return STAFF_ROLES;
}
