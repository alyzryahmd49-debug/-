export type DeviceCategory = 'router' | 'ap' | 'switch' | 'server' | 'endpoint';
export type DeviceStatus = 'online' | 'abnormal';
export type UserRole = 'admin' | 'technician';

export interface UserSession {
  username: string;
  role: UserRole;
}

export interface NetworkDevice {
  id: string;
  name: string;
  role: string;
  category: DeviceCategory;
  ip: string;
  mac: string;
  status: DeviceStatus;
  location: string;
  latencyMs: number | null;
  uptime: string;
  bandwidthMbps: number;
  lat: number;
  lng: number;
  geoLabel: string;
  discoveredFromLan?: boolean;
}

export interface NetworkSettings {
  networkName: string;
  gatewayIp: string;
  subnetMask: string;
  dnsPrimary: string;
  dhcpEnabled: boolean;
  dhcpRange: string;
  siteLat: number;
  siteLng: number;
}

export type ApprovalRequestType = 'add_device' | 'edit_device' | 'edit_network';
export type ApprovalStatus = 'pending' | 'approved' | 'rejected';

export interface ApprovalRequest {
  id: string;
  type: ApprovalRequestType;
  requestedBy: string;
  summary: string;
  details: string;
  createdAt: string;
  status: ApprovalStatus;
  deviceId?: string;
  deviceDraft?: Omit<NetworkDevice, 'id'>;
  deviceUpdates?: Partial<NetworkDevice>;
  networkUpdates?: Partial<NetworkSettings>;
}

export interface NetworkActivity {
  id: string;
  deviceName: string;
  description: string;
  timeAgo: string;
  severity: 'normal' | 'warning';
}

export interface PortScanResult {
  port: number;
  serviceName: string;
  open: boolean;
  latencyMs: number | null;
}

export function getMacVendor(mac: string): { vendor: string; color: string } {
  if (!mac || mac === '00:00:00:00:00:00') {
    return { vendor: 'Loopback / Host', color: 'bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-300' };
  }
  const clean = mac.toUpperCase().replace(/[:-]/g, '').slice(0, 6);
  if (clean.startsWith('001A2B') || clean.startsWith('000874')) {
    return { vendor: 'Cisco Systems', color: 'bg-blue-50 text-blue-700 dark:bg-blue-950/40 dark:text-blue-300 border-blue-200 dark:border-blue-800' };
  }
  if (clean.startsWith('42004E') || clean.startsWith('42004F')) {
    return { vendor: 'Google Cloud NIC', color: 'bg-indigo-50 text-indigo-700 dark:bg-indigo-950/40 dark:text-indigo-300 border-indigo-200 dark:border-indigo-800' };
  }
  if (clean.startsWith('F01898') || clean.startsWith('3C22FB') || clean.startsWith('A483E7') || clean.startsWith('BCD074')) {
    return { vendor: 'Apple Inc.', color: 'bg-zinc-100 text-zinc-800 dark:bg-zinc-800 dark:text-zinc-200 border-zinc-200 dark:border-zinc-700' };
  }
  if (clean.startsWith('704F57') || clean.startsWith('E45F01') || clean.startsWith('50C7BF')) {
    return { vendor: 'TP-Link', color: 'bg-teal-50 text-teal-700 dark:bg-teal-950/40 dark:text-teal-300 border-teal-200 dark:border-teal-800' };
  }
  if (clean.startsWith('24A43C') || clean.startsWith('B4FBE4') || clean.startsWith('788A20')) {
    return { vendor: 'Ubiquiti UniFi', color: 'bg-sky-50 text-sky-700 dark:bg-sky-950/40 dark:text-sky-300 border-sky-200 dark:border-sky-800' };
  }
  if (clean.startsWith('D850E6') || clean.startsWith('687DB4')) {
    return { vendor: 'MikroTik RouterOS', color: 'bg-amber-50 text-amber-700 dark:bg-amber-950/40 dark:text-amber-300 border-amber-200 dark:border-amber-800' };
  }
  if (clean.startsWith('342EB7') || clean.startsWith('5CE91E')) {
    return { vendor: 'Samsung Electronics', color: 'bg-cyan-50 text-cyan-700 dark:bg-cyan-950/40 dark:text-cyan-300 border-cyan-200 dark:border-cyan-800' };
  }
  if (clean.startsWith('001E67') || clean.startsWith('0026B9')) {
    return { vendor: 'Intel Network', color: 'bg-blue-50 text-blue-700 dark:bg-blue-950/40 dark:text-blue-300 border-blue-200 dark:border-blue-800' };
  }
  if (clean.startsWith('B827EB') || clean.startsWith('DCA632')) {
    return { vendor: 'Raspberry Pi', color: 'bg-rose-50 text-rose-700 dark:bg-rose-950/40 dark:text-rose-300 border-rose-200 dark:border-rose-800' };
  }
  return { vendor: 'معيار شبكي (IEEE)', color: 'bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-300 border-slate-200 dark:border-slate-700' };
}

export interface HostNetworkInfo {
  hostname: string;
  interfaces: Array<{
    iface: string;
    ip: string;
    mac: string;
    netmask: string;
  }>;
}

export const INITIAL_NETWORK_SETTINGS: NetworkSettings = {
  networkName: 'LAN-Main-Office',
  gatewayIp: '192.168.1.1',
  subnetMask: '255.255.255.0',
  dnsPrimary: '8.8.8.8',
  dhcpEnabled: true,
  dhcpRange: '192.168.1.10 - 192.168.1.200',
  siteLat: 31.9539,
  siteLng: 35.9106,
};

export const INITIAL_APPROVAL_REQUESTS: ApprovalRequest[] = [
  {
    id: 'req-1',
    type: 'edit_device',
    requestedBy: 'tech01',
    summary: 'تعديل عنوان IP لجهاز Printer-HR',
    details: 'تغيير IP إلى 192.168.1.50 ونقل الجهاز إلى مكتب الطابق الأول',
    createdAt: 'منذ 10 دقائق',
    status: 'pending',
    deviceId: 'dev-printer-hr',
    deviceUpdates: {
      ip: '192.168.1.50',
      location: 'مكتب الموارد البشرية — الطابق الأول',
    },
  },
];

export interface MikroTikConfig {
  routerIp: string;
  port: number;
  username: string;
  password?: string;
  configured: boolean;
  lastConnected?: string;
}

export const DEFAULT_MIKROTIK_CONFIG: MikroTikConfig = {
  routerIp: '',
  port: 8728,
  username: '',
  password: '',
  configured: false,
};

export const MOCK_DEVICES: NetworkDevice[] = [];


export const MOCK_ACTIVITIES: NetworkActivity[] = [
  {
    id: 'act-1',
    deviceName: 'Switch-2F',
    description: 'توقف استجابة الحزم في الطابق الثاني — يتطلب فحص الكابل أو الطاقة',
    timeAgo: 'منذ 4 دقائق',
    severity: 'warning',
  },
  {
    id: 'act-2',
    deviceName: 'Router-01',
    description: 'توجيه حركة البيانات مستقر بزمن استجابة 2 مللي ثانية',
    timeAgo: 'منذ 18 دقيقة',
    severity: 'normal',
  },
  {
    id: 'act-3',
    deviceName: 'AP-Lobby',
    description: 'تحديث قائمة الأجهزة المرتبطة بنجاح في بهو الاستقبال',
    timeAgo: 'منذ 45 دقيقة',
    severity: 'normal',
  },
];
