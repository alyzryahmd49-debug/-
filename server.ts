import express from 'express';
import fs from 'fs';
import os from 'os';
import path from 'path';
import net from 'net';
import { exec } from 'child_process';
import { promisify } from 'util';
import dotenv from 'dotenv';

dotenv.config();

const execAsync = promisify(exec);
const PORT = 3000;
const DATA_DIR = path.resolve(process.cwd(), 'data');
const DATA_FILE = path.join(DATA_DIR, 'lan-state.json');

interface DeviceRecord {
  id: string;
  name: string;
  role: string;
  category: 'router' | 'ap' | 'switch' | 'server' | 'endpoint';
  ip: string;
  mac: string;
  status: 'online' | 'abnormal';
  location: string;
  latencyMs: number | null;
  uptime: string;
  bandwidthMbps: number;
  lat: number;
  lng: number;
  geoLabel: string;
  discoveredFromLan?: boolean;
}

interface NetworkSettingsRecord {
  networkName: string;
  gatewayIp: string;
  subnetMask: string;
  dnsPrimary: string;
  dhcpEnabled: boolean;
  dhcpRange: string;
  siteLat: number;
  siteLng: number;
}

interface ApprovalRequestRecord {
  id: string;
  type: 'add_device' | 'edit_device' | 'edit_network';
  requestedBy: string;
  summary: string;
  details: string;
  createdAt: string;
  status: 'pending' | 'approved' | 'rejected';
  deviceId?: string;
  deviceDraft?: Omit<DeviceRecord, 'id'>;
  deviceUpdates?: Partial<DeviceRecord>;
  networkUpdates?: Partial<NetworkSettingsRecord>;
}

interface ActivityRecord {
  id: string;
  deviceName: string;
  description: string;
  timeAgo: string;
  severity: 'normal' | 'warning';
}

interface UserAccount {
  username: string;
  role: 'admin' | 'technician';
  password: string;
  lastLogin?: string;
}

interface MikroTikConfig {
  routerIp: string;
  port: number;
  username: string;
  password?: string;
  configured: boolean;
  lastConnected?: string;
  deviceCoordinates?: Record<string, { lat: number; lng: number }>;
}

interface LanState {
  devices: DeviceRecord[];
  networkSettings: NetworkSettingsRecord;
  approvalRequests: ApprovalRequestRecord[];
  activities: ActivityRecord[];
  users: Record<string, UserAccount>;
  mikrotik: MikroTikConfig;
}

const DEFAULT_STATE: LanState = {
  devices: [],
  networkSettings: {
    networkName: 'MikroTik-Network',
    gatewayIp: '192.168.88.1',
    subnetMask: '255.255.255.0',
    dnsPrimary: '192.168.88.1',
    dhcpEnabled: true,
    dhcpRange: '192.168.88.10 - 192.168.88.254',
    siteLat: 31.9539,
    siteLng: 35.9106,
  },
  approvalRequests: [],
  activities: [
    {
      id: 'act-init',
      deviceName: 'MikroTik RouterOS',
      description: 'بانتظار تهيئة الاتصال براوتر MikroTik عبر شاشة الإعدادات.',
      timeAgo: 'الآن',
      severity: 'normal',
    },
  ],
  users: {
    admin: { username: 'admin', role: 'admin', password: '123456' },
    tech01: { username: 'tech01', role: 'technician', password: '123456' },
  },
  mikrotik: {
    routerIp: '',
    port: 8728,
    username: 'admin',
    password: '',
    configured: false,
    deviceCoordinates: {},
  },
};

function loadState(): LanState {
  try {
    if (!fs.existsSync(DATA_DIR)) {
      fs.mkdirSync(DATA_DIR, { recursive: true });
    }
    if (!fs.existsSync(DATA_FILE)) {
      fs.writeFileSync(DATA_FILE, JSON.stringify(DEFAULT_STATE, null, 2), 'utf-8');
      return JSON.parse(JSON.stringify(DEFAULT_STATE));
    }
    const raw = fs.readFileSync(DATA_FILE, 'utf-8');
    const parsed = JSON.parse(raw) as LanState;
    if (!parsed.users || Object.keys(parsed.users).length === 0) {
      parsed.users = JSON.parse(JSON.stringify(DEFAULT_STATE.users));
    }
    if (!parsed.mikrotik) {
      parsed.mikrotik = JSON.parse(JSON.stringify(DEFAULT_STATE.mikrotik));
    }
    if (!parsed.mikrotik.deviceCoordinates) {
      parsed.mikrotik.deviceCoordinates = {};
    }
    return parsed;
  } catch {
    return JSON.parse(JSON.stringify(DEFAULT_STATE));
  }
}

function saveState(state: LanState): void {
  try {
    if (!fs.existsSync(DATA_DIR)) {
      fs.mkdirSync(DATA_DIR, { recursive: true });
    }
    fs.writeFileSync(DATA_FILE, JSON.stringify(state, null, 2), 'utf-8');
  } catch {
    // Ignore disk write issues in read-only environments
  }
}

function getHostNetworkInfo() {
  const interfaces = os.networkInterfaces();
  const active: Array<{ iface: string; ip: string; mac: string; netmask: string }> = [];
  for (const [name, addrs] of Object.entries(interfaces)) {
    if (!addrs) continue;
    for (const addr of addrs) {
      if (addr.family === 'IPv4' && !addr.internal) {
        active.push({
          iface: name,
          ip: addr.address,
          mac: addr.mac || '00:00:00:00:00:00',
          netmask: addr.netmask || '255.255.255.0',
        });
      }
    }
  }
  return {
    hostname: os.hostname(),
    interfaces: active,
  };
}

function tcpProbe(ip: string, port: number, timeoutMs = 400): Promise<number | null> {
  return new Promise((resolve) => {
    const start = Date.now();
    const socket = new net.Socket();
    let settled = false;

    const done = (ok: boolean) => {
      if (settled) return;
      settled = true;
      socket.destroy();
      resolve(ok ? Math.max(1, Date.now() - start) : null);
    };

    socket.setTimeout(timeoutMs);
    socket.on('connect', () => done(true));
    socket.on('timeout', () => done(false));
    socket.on('error', () => done(false));
    socket.connect(port, ip);
  });
}

async function readRealArpNeighbors(): Promise<Array<{ ip: string; mac: string; iface: string }>> {
  const results: Array<{ ip: string; mac: string; iface: string }> = [];
  try {
    if (fs.existsSync('/proc/net/arp')) {
      const content = fs.readFileSync('/proc/net/arp', 'utf-8');
      const lines = content.split('\n').slice(1);
      for (const line of lines) {
        const parts = line.trim().split(/\s+/);
        if (parts.length >= 6) {
          const ip = parts[0];
          const mac = parts[3].toUpperCase();
          const iface = parts[5];
          if (ip && mac && mac !== '00:00:00:00:00:00') {
            results.push({ ip, mac, iface });
          }
        }
      }
      return results;
    }
    const { stdout } = await execAsync('arp -a');
    for (const line of stdout.split('\n')) {
      const ipMatch = line.match(/\((\d+\.\d+\.\d+\.\d+)\)/);
      const macMatch = line.match(/([0-9a-fA-F]{1,2}[:-]){5}[0-9a-fA-F]{1,2}/);
      if (ipMatch && macMatch) {
        results.push({
          ip: ipMatch[1],
          mac: macMatch[0].replace(/-/g, ':').toUpperCase(),
          iface: 'lan',
        });
      }
    }
  } catch {
    // ARP command unavailable in restricted containers
  }
  return results;
}

function getRequestRole(req: express.Request): 'admin' | 'technician' {
  const roleHeader = String(req.headers['x-user-role'] || '').toLowerCase();
  return roleHeader === 'admin' ? 'admin' : 'technician';
}

async function startServer() {
  const app = express();
  app.use(express.json());

  let state = loadState();

  app.get('/api/config/maps-key', (_req, res) => {
    const apiKey =
      process.env.VITE_GOOGLE_MAPS_API_KEY ||
      process.env.GOOGLE_MAPS_API_KEY ||
      '';
    res.json({ apiKey });
  });

  app.get('/api/state', (_req, res) => {
    res.json({
      ...state,
      hostInfo: getHostNetworkInfo(),
    });
  });

async function probeAnyCommonPort(ip: string): Promise<number | null> {
  const ports = [80, 443, 22, 445, 9100];
  for (const port of ports) {
    const ms = await tcpProbe(ip, port, 140);
    if (ms !== null) return ms;
  }
  return null;
}

function isPrivateLanIpv4(ip: string): boolean {
  if (ip.startsWith('192.168.') || ip.startsWith('10.')) return true;
  if (ip.startsWith('172.')) {
    const second = Number(ip.split('.')[1]);
    return second >= 16 && second <= 31;
  }
  return false;
}

  app.post('/api/network/scan', async (_req, res) => {
    const hostInfo = getHostNetworkInfo();
    const siteLat = state.networkSettings.siteLat;
    const siteLng = state.networkSettings.siteLng;

    // Actively probe primary private LAN /24 subnet in bounded batches to wake ARP table & discover live nodes
    const activeLanIface = hostInfo.interfaces.find((i) => isPrivateLanIpv4(i.ip));
    const liveProbeMap: Record<string, number> = {};
    if (activeLanIface) {
      const prefix = activeLanIface.ip.split('.').slice(0, 3).join('.');
      const ipsToProbe = Array.from({ length: 254 }, (_, idx) => `${prefix}.${idx + 1}`).filter(
        (ip) => ip !== activeLanIface.ip
      );
      const batchSize = 64;
      for (let i = 0; i < ipsToProbe.length; i += batchSize) {
        const batch = ipsToProbe.slice(i, i + batchSize);
        await Promise.all(
          batch.map(async (ip) => {
            const ms = await probeAnyCommonPort(ip);
            if (ms !== null) {
              liveProbeMap[ip] = ms;
            }
          })
        );
      }
    }

    const arpNeighbors = await readRealArpNeighbors();
    const arpMap = new Map(arpNeighbors.map((n) => [n.ip, n]));

    // Refresh status of previously discovered LAN devices
    state.devices = state.devices.map((d) => {
      if (!d.discoveredFromLan) return d;
      const isHostIface = hostInfo.interfaces.some((i) => i.ip === d.ip);
      const probedMs = liveProbeMap[d.ip];
      const arpEntry = arpMap.get(d.ip);
      if (isHostIface || probedMs !== undefined || arpEntry) {
        return {
          ...d,
          status: 'online',
          latencyMs: probedMs ?? d.latencyMs ?? 2,
          mac: arpEntry?.mac || d.mac,
        };
      }
      return d;
    });

    const existingIps = new Set(state.devices.map((d) => d.ip));
    const discovered: DeviceRecord[] = [];

    for (const iface of hostInfo.interfaces) {
      if (!existingIps.has(iface.ip)) {
        existingIps.add(iface.ip);
        discovered.push({
          id: `lan-host-${iface.ip}`,
          name: `${hostInfo.hostname} (${iface.iface})`,
          role: 'الجهاز المستضيف للخادم',
          category: 'server',
          ip: iface.ip,
          mac: iface.mac.toUpperCase(),
          status: 'online',
          location: 'الشبكة المحلية الفعلية',
          latencyMs: 1,
          uptime: 'نشط الآن',
          bandwidthMbps: 1000,
          lat: siteLat,
          lng: siteLng,
          geoLabel: `${siteLat.toFixed(4)}° N, ${siteLng.toFixed(4)}° E`,
          discoveredFromLan: true,
        });
      }
    }

    for (const neighbor of arpNeighbors) {
      if (!existingIps.has(neighbor.ip)) {
        existingIps.add(neighbor.ip);
        const latency = liveProbeMap[neighbor.ip] ?? (await tcpProbe(neighbor.ip, 80, 200));
        discovered.push({
          id: `lan-arp-${neighbor.ip}`,
          name: `LAN-Node-${neighbor.ip.split('.').pop()}`,
          role: `جهاز مكتشف عبر ARP (${neighbor.iface})`,
          category: 'endpoint',
          ip: neighbor.ip,
          mac: neighbor.mac,
          status: 'online',
          location: 'الشبكة المحلية الفعلية',
          latencyMs: latency ?? 3,
          uptime: 'مكتشف حديثاً',
          bandwidthMbps: 100,
          lat: siteLat + 0.0002,
          lng: siteLng + 0.0002,
          geoLabel: `${(siteLat + 0.0002).toFixed(4)}° N, ${(siteLng + 0.0002).toFixed(4)}° E`,
          discoveredFromLan: true,
        });
      }
    }

    for (const [ip, ms] of Object.entries(liveProbeMap)) {
      if (!existingIps.has(ip)) {
        existingIps.add(ip);
        discovered.push({
          id: `lan-tcp-${ip}`,
          name: `LAN-Host-${ip.split('.').pop()}`,
          role: 'جهاز مستجيب على الشبكة المحلية',
          category: ip.endsWith('.1') ? 'router' : 'endpoint',
          ip,
          mac: arpMap.get(ip)?.mac || 'LAN-DISCOVERED',
          status: 'online',
          location: 'الشبكة المحلية الفعلية',
          latencyMs: ms,
          uptime: 'متصل الآن',
          bandwidthMbps: 100,
          lat: siteLat + 0.0001,
          lng: siteLng + 0.0001,
          geoLabel: `${(siteLat + 0.0001).toFixed(4)}° N, ${(siteLng + 0.0001).toFixed(4)}° E`,
          discoveredFromLan: true,
        });
      }
    }

    if (discovered.length > 0) {
      state.devices = [...discovered, ...state.devices];
    }

    state.activities = [
      {
        id: `act-${Date.now()}`,
        deviceName: hostInfo.hostname,
        description: `تم تنفيذ فحص الشبكة المحلية (${hostInfo.interfaces[0]?.ip || 'LAN'}) واكتشاف ${discovered.length} أجهزة جديدة`,
        timeAgo: 'الآن',
        severity: 'normal',
      },
      ...state.activities.slice(0, 7),
    ];

    saveState(state);
    res.json({
      discoveredCount: discovered.length,
      hostInfo,
      arpCount: arpNeighbors.length,
      state,
    });
  });

  app.post('/api/devices', (req, res) => {
    if (getRequestRole(req) !== 'admin') {
      return res.status(403).json({
        error: 'غير مصرح لعامل الشبكة بإضافة الأجهزة مباشرة دون موافقة مسؤول النظام.',
      });
    }
    const draft = req.body as Omit<DeviceRecord, 'id'>;
    if (!draft?.name || !draft?.ip || !draft?.mac) {
      return res.status(400).json({ error: 'اسم الجهاز وعنوان IP و MAC مطلوبة.' });
    }
    const newDevice: DeviceRecord = {
      ...draft,
      id: `dev-${Date.now()}`,
    };
    state.devices = [newDevice, ...state.devices];
    saveState(state);
    res.status(201).json(newDevice);
  });

  app.patch('/api/devices/:id', (req, res) => {
    if (getRequestRole(req) !== 'admin') {
      return res.status(403).json({
        error: 'غير مصرح لعامل الشبكة بتعديل الأجهزة مباشرة دون موافقة مسؤول النظام.',
      });
    }
    const { id } = req.params;
    const updates = req.body as Partial<DeviceRecord>;
    let updated: DeviceRecord | null = null;
    state.devices = state.devices.map((d) => {
      if (d.id === id) {
        updated = { ...d, ...updates };
        return updated;
      }
      return d;
    });
    if (!updated) {
      return res.status(404).json({ error: 'الجهاز غير موجود.' });
    }
    saveState(state);
    res.json(updated);
  });

  app.delete('/api/devices/:id', (req, res) => {
    if (getRequestRole(req) !== 'admin') {
      return res.status(403).json({
        error: 'غير مصرح لعامل الشبكة بحذف الأجهزة مباشرة.',
      });
    }
    const { id } = req.params;
    state.devices = state.devices.filter((d) => d.id !== id);
    saveState(state);
    res.json({ deletedId: id });
  });

  app.put('/api/network-settings', (req, res) => {
    if (getRequestRole(req) !== 'admin') {
      return res.status(403).json({
        error: 'غير مصرح لعامل الشبكة بتعديل إعدادات الشبكة دون موافقة مسؤول النظام.',
      });
    }
    state.networkSettings = {
      ...state.networkSettings,
      ...(req.body as Partial<NetworkSettingsRecord>),
    };
    saveState(state);
    res.json(state.networkSettings);
  });

  app.post('/api/requests', (req, res) => {
    const payload = req.body as Omit<ApprovalRequestRecord, 'id' | 'status' | 'createdAt'>;
    const created: ApprovalRequestRecord = {
      ...payload,
      id: `req-${Date.now()}`,
      status: 'pending',
      createdAt: 'الآن',
    };
    state.approvalRequests = [created, ...state.approvalRequests];
    saveState(state);
    res.status(201).json(created);
  });

  app.post('/api/requests/:id/approve', (req, res) => {
    if (getRequestRole(req) !== 'admin') {
      return res.status(403).json({ error: 'الموافقة متاحة لمسؤول النظام فقط.' });
    }
    const { id } = req.params;
    const target = state.approvalRequests.find((r) => r.id === id);
    if (!target || target.status !== 'pending') {
      return res.status(404).json({ error: 'الطلب غير موجود أو تمت معالجته مسبقاً.' });
    }

    if (target.type === 'add_device' && target.deviceDraft) {
      state.devices = [{ ...target.deviceDraft, id: `dev-${Date.now()}` }, ...state.devices];
    } else if (target.type === 'edit_device' && target.deviceId && target.deviceUpdates) {
      state.devices = state.devices.map((d) =>
        d.id === target.deviceId ? { ...d, ...target.deviceUpdates } : d
      );
    } else if (target.type === 'edit_network' && target.networkUpdates) {
      state.networkSettings = { ...state.networkSettings, ...target.networkUpdates };
    }

    state.approvalRequests = state.approvalRequests.map((r) =>
      r.id === id ? { ...r, status: 'approved' } : r
    );
    saveState(state);
    res.json(state);
  });

  app.post('/api/requests/:id/reject', (req, res) => {
    if (getRequestRole(req) !== 'admin') {
      return res.status(403).json({ error: 'الرفض متاح لمسؤول النظام فقط.' });
    }
    const { id } = req.params;
    state.approvalRequests = state.approvalRequests.map((r) =>
      r.id === id ? { ...r, status: 'rejected' } : r
    );
    saveState(state);
    res.json(state);
  });

  // User Authentication & Password Management
  app.post('/api/auth/login', (req, res) => {
    const { username, password } = req.body;
    if (!username || !password) {
      return res.status(400).json({ error: 'يرجى إدخال اسم المستخدم وكلمة المرور.' });
    }
    const cleanUser = String(username).trim();
    const user = state.users[cleanUser];
    if (!user || user.password !== String(password).trim()) {
      return res.status(401).json({ error: 'اسم المستخدم أو كلمة المرور غير صحيحة.' });
    }
    user.lastLogin = new Date().toISOString();
    saveState(state);
    res.json({ username: user.username, role: user.role });
  });

  app.post('/api/auth/change-password', (req, res) => {
    const callerRole = getRequestRole(req);
    const { targetUsername, currentPassword, newPassword } = req.body;
    const cleanTarget = String(targetUsername || '').trim();
    const user = state.users[cleanTarget];
    if (!user) {
      return res.status(404).json({ error: 'المستخدم غير موجود.' });
    }
    const cleanNew = String(newPassword || '').trim();
    if (!cleanNew || cleanNew.length < 4) {
      return res.status(400).json({ error: 'كلمة المرور الجديدة يجب أن تحتوي على 4 خانات على الأقل.' });
    }
    if (callerRole !== 'admin' && user.role === 'admin') {
      return res.status(403).json({ error: 'غير مصرح لك بتعديل كلمة مرور مسؤول النظام.' });
    }
    if (callerRole !== 'admin' || (cleanTarget === 'admin' && currentPassword !== undefined)) {
      if (user.password !== String(currentPassword || '').trim()) {
        return res.status(401).json({ error: 'كلمة المرور الحالية غير صحيحة.' });
      }
    }
    user.password = cleanNew;
    saveState(state);
    res.json({ message: `تم تحديث كلمة المرور للحساب (${cleanTarget}) بنجاح.` });
  });

  // Direct Device Ping & Single Port Check
  app.post('/api/network/ping-device', async (req, res) => {
    const { ip, port } = req.body;
    if (!ip) {
      return res.status(400).json({ error: 'عنوان IP مطلوب.' });
    }
    const targetPort = Number(port) || 80;
    const latency = await tcpProbe(String(ip), targetPort, 500);
    res.json({
      ip,
      port: targetPort,
      open: latency !== null,
      latencyMs: latency,
    });
  });

  // Multi-Port Service Scanner for an IP
  app.post('/api/network/scan-ports', async (req, res) => {
    const { ip } = req.body;
    if (!ip) {
      return res.status(400).json({ error: 'عنوان IP مطلوب.' });
    }
    const targetIp = String(ip);
    const standardServices = [
      { port: 80, name: 'HTTP (واجهة الويب)' },
      { port: 443, name: 'HTTPS (ويب مشفر)' },
      { port: 22, name: 'SSH (إدارة آمنة)' },
      { port: 53, name: 'DNS (تحليل العناوين)' },
      { port: 445, name: 'SMB (مشاركة ملفات)' },
      { port: 554, name: 'RTSP (بث كاميرات)' },
      { port: 8080, name: 'HTTP-Alt (لوحة تحكم)' },
    ];

    const results = await Promise.all(
      standardServices.map(async (svc) => {
        const ms = await tcpProbe(targetIp, svc.port, 250);
        return {
          port: svc.port,
          serviceName: svc.name,
          open: ms !== null,
          latencyMs: ms,
        };
      })
    );

    res.json({ ip: targetIp, services: results });
  });

  // Export full backup
  app.get('/api/network/backup/export', (req, res) => {
    if (getRequestRole(req) !== 'admin') {
      return res.status(403).json({ error: 'تصدير النسخة الاحتياطية متاح للمدير فقط.' });
    }
    res.setHeader('Content-Type', 'application/json');
    res.setHeader('Content-Disposition', 'attachment; filename="shabakati-network-backup.json"');
    res.json({
      exportedAt: new Date().toISOString(),
      networkSettings: state.networkSettings,
      devices: state.devices,
      approvalRequests: state.approvalRequests,
    });
  });

  // Restore backup
  app.post('/api/network/backup/restore', (req, res) => {
    if (getRequestRole(req) !== 'admin') {
      return res.status(403).json({ error: 'استعادة النسخة الاحتياطية متاحة للمدير فقط.' });
    }
    const backup = req.body;
    if (!backup || !Array.isArray(backup.devices) || !backup.networkSettings) {
      return res.status(400).json({ error: 'ملف النسخة الاحتياطية غير صالح أو تالف.' });
    }
    state.devices = backup.devices;
    state.networkSettings = backup.networkSettings;
    if (Array.isArray(backup.approvalRequests)) {
      state.approvalRequests = backup.approvalRequests;
    }
    state.activities = [
      {
        id: `act-${Date.now()}`,
        deviceName: 'نظام الشبكة',
        description: `تم استعادة النسخة الاحتياطية بنجاح (${state.devices.length} جهازاً)`,
        timeAgo: 'الآن',
        severity: 'normal',
      },
      ...state.activities,
    ];
    saveState(state);
    res.json({ message: 'تم استعادة النسخة الاحتياطية بنجاح وتحديث الشبكة.', state });
  });

  // ==========================================
  // MikroTik RouterOS API Client & Controller
  // ==========================================

  class MikroTikClient {
    private socket: net.Socket | null = null;
    private buffer: Buffer = Buffer.alloc(0);

    constructor(
      private host: string,
      private port: number = 8728,
      private timeoutMs: number = 4000
    ) {}

    private encodeLength(len: number): Buffer {
      if (len < 0x80) {
        return Buffer.from([len]);
      } else if (len < 0x4000) {
        return Buffer.from([0x80 | (len >> 8), len & 0xff]);
      } else if (len < 0x200000) {
        return Buffer.from([0xc0 | (len >> 16), (len >> 8) & 0xff, len & 0xff]);
      } else if (len < 0x10000000) {
        return Buffer.from([
          0xe0 | (len >> 24),
          (len >> 16) & 0xff,
          (len >> 8) & 0xff,
          len & 0xff,
        ]);
      }
      return Buffer.from([
        0xf0,
        (len >> 24) & 0xff,
        (len >> 16) & 0xff,
        (len >> 8) & 0xff,
        len & 0xff,
      ]);
    }

    private encodeSentence(words: string[]): Buffer {
      const bufs: Buffer[] = [];
      for (const w of words) {
        const b = Buffer.from(w, 'utf-8');
        bufs.push(this.encodeLength(b.length));
        bufs.push(b);
      }
      bufs.push(Buffer.from([0x00]));
      return Buffer.concat(bufs);
    }

    private decodeSentenceFromBuffer(): string[] | null {
      let offset = 0;
      const words: string[] = [];

      while (offset < this.buffer.length) {
        const first = this.buffer[offset];
        let len = 0;
        let lenBytes = 0;

        if ((first & 0x80) === 0x00) {
          len = first;
          lenBytes = 1;
        } else if ((first & 0xc0) === 0x80) {
          if (offset + 2 > this.buffer.length) return null;
          len = ((first & 0x3f) << 8) | this.buffer[offset + 1];
          lenBytes = 2;
        } else if ((first & 0xe0) === 0xc0) {
          if (offset + 3 > this.buffer.length) return null;
          len =
            ((first & 0x1f) << 16) |
            (this.buffer[offset + 1] << 8) |
            this.buffer[offset + 2];
          lenBytes = 3;
        } else if ((first & 0xf0) === 0xe0) {
          if (offset + 4 > this.buffer.length) return null;
          len =
            ((first & 0x0f) << 24) |
            (this.buffer[offset + 1] << 16) |
            (this.buffer[offset + 2] << 8) |
            this.buffer[offset + 3];
          lenBytes = 4;
        } else {
          if (offset + 5 > this.buffer.length) return null;
          len =
            (this.buffer[offset + 1] << 24) |
            (this.buffer[offset + 2] << 16) |
            (this.buffer[offset + 3] << 8) |
            this.buffer[offset + 4];
          lenBytes = 5;
        }

        if (offset + lenBytes + len > this.buffer.length) {
          return null;
        }

        offset += lenBytes;
        if (len === 0) {
          this.buffer = this.buffer.subarray(offset);
          return words;
        }
        const word = this.buffer.toString('utf-8', offset, offset + len);
        words.push(word);
        offset += len;
      }
      return null;
    }

    public async connect(): Promise<void> {
      return new Promise((resolve, reject) => {
        const socket = new net.Socket();
        this.socket = socket;
        this.buffer = Buffer.alloc(0);

        const timer = setTimeout(() => {
          socket.destroy();
          reject(new Error(`انتهت مهلة الاتصال بالراوتر (${this.host}:${this.port})`));
        }, this.timeoutMs);

        socket.on('connect', () => {
          clearTimeout(timer);
          resolve();
        });

        socket.on('error', (err) => {
          clearTimeout(timer);
          reject(new Error(`تعذر الاتصال بـ MikroTik (${this.host}:${this.port}): ${err.message}`));
        });
      });
    }

    public async sendSentence(words: string[]): Promise<string[][]> {
      const sock = this.socket;
      if (!sock) throw new Error('الاتصال بالراوتر غير متوفر');
      const encoded = this.encodeSentence(words);
      sock.write(encoded);

      return new Promise((resolve, reject) => {
        const collected: string[][] = [];

        const onData = (chunk: Buffer) => {
          this.buffer = Buffer.concat([this.buffer, chunk]);
          while (true) {
            const sentence = this.decodeSentenceFromBuffer();
            if (!sentence) break;
            collected.push(sentence);
            const reply = sentence[0];
            if (reply === '!done') {
              cleanup();
              resolve(collected);
              break;
            } else if (reply === '!trap') {
              cleanup();
              const msgWord = sentence.find((w) => w.startsWith('=message='));
              const errorMsg = msgWord ? msgWord.slice(9) : 'خطأ غير معروف من RouterOS';
              reject(new Error(`خطأ من راوتر MikroTik: ${errorMsg}`));
              break;
            } else if (reply === '!fatal') {
              cleanup();
              reject(new Error('أغلق راوتر MikroTik الاتصال (!fatal)'));
              break;
            }
          }
        };

        const onError = (err: Error) => {
          cleanup();
          reject(err);
        };

        const onTimeout = () => {
          cleanup();
          reject(new Error('انتهت مهلة استجابة راوتر MikroTik'));
        };

        const cleanup = () => {
          sock.removeListener('data', onData);
          sock.removeListener('error', onError);
          sock.removeListener('timeout', onTimeout);
        };

        sock.setTimeout(this.timeoutMs, onTimeout);
        sock.on('data', onData);
        sock.on('error', onError);
      });
    }

    public async login(user: string, pass: string): Promise<void> {
      const reply = await this.sendSentence([
        '/login',
        `=name=${user}`,
        `=password=${pass}`,
      ]);

      const doneSentence = reply.find((s) => s[0] === '!done');
      const retWord = doneSentence?.find((w) => w.startsWith('=ret='));
      if (retWord) {
        const challengeHex = retWord.slice(5);
        const challengeBuf = Buffer.from(challengeHex, 'hex');
        const crypto = await import('crypto');
        const md5 = crypto.createHash('md5');
        md5.update(Buffer.concat([Buffer.from([0x00]), Buffer.from(pass, 'utf-8'), challengeBuf]));
        const responseHex = md5.digest('hex');
        await this.sendSentence([
          '/login',
          `=name=${user}`,
          `=response=00${responseHex}`,
        ]);
      }
    }

    public async query(command: string, params: Record<string, string> = {}): Promise<Array<Record<string, string>>> {
      const words = [command];
      for (const [k, v] of Object.entries(params)) {
        words.push(`=${k}=${v}`);
      }
      const sentences = await this.sendSentence(words);
      const results: Array<Record<string, string>> = [];
      for (const sentence of sentences) {
        if (sentence[0] === '!re') {
          const item: Record<string, string> = {};
          for (const word of sentence.slice(1)) {
            if (word.startsWith('=')) {
              const firstEq = word.indexOf('=', 1);
              if (firstEq > 1) {
                const k = word.slice(1, firstEq);
                const v = word.slice(firstEq + 1);
                item[k] = v;
              }
            }
          }
          results.push(item);
        }
      }
      return results;
    }

    public close(): void {
      if (this.socket) {
        this.socket.destroy();
        this.socket = null;
      }
    }
  }

  // Get MikroTik configuration
  app.get('/api/mikrotik/config', (_req, res) => {
    const cfg = state.mikrotik || DEFAULT_STATE.mikrotik;
    res.json({
      routerIp: cfg.routerIp || '',
      port: cfg.port || 8728,
      username: cfg.username || 'admin',
      configured: Boolean(cfg.configured),
      lastConnected: cfg.lastConnected || null,
      hasPassword: Boolean(cfg.password),
    });
  });

  // Test MikroTik router connection
  app.post('/api/mikrotik/test', async (req, res) => {
    const { routerIp, port, username, password } = req.body;
    if (!routerIp || !username) {
      return res.status(400).json({ error: 'يرجى إدخال عنوان IP الراوتر واسم المستخدم.' });
    }
    const client = new MikroTikClient(String(routerIp).trim(), Number(port) || 8728, 4000);
    try {
      await client.connect();
      await client.login(String(username).trim(), String(password || '').trim());
      const sysRes = await client.query('/system/resource/print');
      client.close();
      const info = sysRes[0] || {};
      res.json({
        success: true,
        message: `تم الاتصال براوتر MikroTik بنجاح! (${info['board-name'] || info.board_name || 'RouterOS'} - الإصدار ${info.version || ''})`,
        system: info,
      });
    } catch (err) {
      client.close();
      res.status(502).json({
        success: false,
        error: err instanceof Error ? err.message : 'فشل الاتصال براوتر MikroTik',
      });
    }
  });

  // Save MikroTik configuration
  app.post('/api/mikrotik/config', async (req, res) => {
    if (getRequestRole(req) !== 'admin') {
      return res.status(403).json({ error: 'حفظ إعدادات الراوتر متاح للمدير فقط.' });
    }
    const { routerIp, port, username, password } = req.body;
    if (!routerIp || !username) {
      return res.status(400).json({ error: 'يرجى إدخال عنوان IP واسم المستخدم.' });
    }
    state.mikrotik = {
      ...state.mikrotik,
      routerIp: String(routerIp).trim(),
      port: Number(port) || 8728,
      username: String(username).trim(),
      password: password !== undefined ? String(password).trim() : state.mikrotik.password,
      configured: true,
      lastConnected: new Date().toISOString(),
    };
    saveState(state);
    res.json({ message: 'تم حفظ إعدادات الاتصال بالراوتر بنجاح.', config: state.mikrotik });
  });

  // Sync real devices from MikroTik (interfaces, active hotspots, dhcp leases, arp)
  app.post('/api/mikrotik/sync', async (_req, res) => {
    const cfg = state.mikrotik;
    if (!cfg?.configured || !cfg.routerIp) {
      return res.status(400).json({
        error: 'الرجاء تكوين إعدادات الاتصال بالراوتر أولاً',
        configured: false,
      });
    }
    const client = new MikroTikClient(cfg.routerIp, cfg.port || 8728, 5000);
    try {
      await client.connect();
      await client.login(cfg.username, cfg.password || '');

      const [interfaces, hotspots, leases] = await Promise.all([
        client.query('/interface/print').catch(() => []),
        client.query('/ip/hotspot/active/print').catch(() => []),
        client.query('/ip/dhcp-server/lease/print').catch(() => []),
      ]);

      client.close();

      const discovered: DeviceRecord[] = [];
      const coords = state.mikrotik.deviceCoordinates || {};
      const defaultLat = state.networkSettings.siteLat || 31.9539;
      const defaultLng = state.networkSettings.siteLng || 35.9106;

      // 1. Interfaces from /interface/print
      for (const iface of interfaces) {
        const ifaceId = `mt-iface-${iface.name || iface['.id']}`;
        const isRunning = iface.running === 'true' && iface.disabled !== 'true';
        const customCoord = coords[ifaceId];
        const lat = customCoord?.lat ?? defaultLat;
        const lng = customCoord?.lng ?? defaultLng;

        discovered.push({
          id: ifaceId,
          name: iface.name || 'واجهة بدون اسم',
          role: `واجهة ${iface.type || 'إيثرنت'} (${iface.name})`,
          category: iface.type === 'wlan' ? 'ap' : iface.type === 'bridge' ? 'switch' : 'router',
          ip: iface.address || cfg.routerIp,
          mac: (iface['mac-address'] || '00:00:00:00:00:00').toUpperCase(),
          status: isRunning ? 'online' : 'abnormal',
          location: `واجهة راوتر MikroTik (${iface.name})`,
          latencyMs: isRunning ? 2 : null,
          uptime: isRunning ? 'متصل ونشط' : (iface.disabled === 'true' ? 'معطل يدوي' : 'غير متصل'),
          bandwidthMbps: Number(iface['actual-mtu'] || 1500) > 1000 ? 1000 : 100,
          lat,
          lng,
          geoLabel: `${lat.toFixed(4)}° N, ${lng.toFixed(4)}° E`,
          discoveredFromLan: true,
        });
      }

      // 2. Active Hotspot sessions from /ip/hotspot/active/print
      for (const hs of hotspots) {
        const hsId = `mt-hs-${hs.address || hs['.id']}`;
        const customCoord = coords[hsId];
        const lat = customCoord?.lat ?? (defaultLat + 0.0003);
        const lng = customCoord?.lng ?? (defaultLng + 0.0003);

        discovered.push({
          id: hsId,
          name: hs.user || `Hotspot-${hs.address}`,
          role: `عميل Hotspot نشط (${hs.user || 'مستخدم'})`,
          category: 'endpoint',
          ip: hs.address || '0.0.0.0',
          mac: (hs['mac-address'] || '00:00:00:00:00:00').toUpperCase(),
          status: 'online',
          location: `شبكة Hotspot MikroTik (جلسة: ${hs.uptime || 'نشط'})`,
          latencyMs: 3,
          uptime: hs.uptime || 'نشط الآن',
          bandwidthMbps: 50,
          lat,
          lng,
          geoLabel: `${lat.toFixed(4)}° N, ${lng.toFixed(4)}° E`,
          discoveredFromLan: true,
        });
      }

      // 3. DHCP Leases from /ip/dhcp-server/lease/print
      for (const lease of leases) {
        const leaseIp = lease.address || lease['active-address'];
        if (!leaseIp || discovered.some((d) => d.ip === leaseIp)) continue;
        const leaseId = `mt-lease-${leaseIp}`;
        const customCoord = coords[leaseId];
        const lat = customCoord?.lat ?? (defaultLat + 0.0005);
        const lng = customCoord?.lng ?? (defaultLng + 0.0005);

        discovered.push({
          id: leaseId,
          name: lease['host-name'] || `DHCP-${leaseIp.split('.').pop()}`,
          role: `جهاز متصل عبر DHCP (${lease['host-name'] || 'عميل'})`,
          category: 'endpoint',
          ip: leaseIp,
          mac: (lease['mac-address'] || lease['active-mac-address'] || '00:00:00:00:00:00').toUpperCase(),
          status: lease.status === 'bound' || lease.status === 'waiting' ? 'online' : 'abnormal',
          location: 'الشبكة المحلية (DHCP Lease)',
          latencyMs: 4,
          uptime: lease['expires-after'] ? `متبقي ${lease['expires-after']}` : 'متصل',
          bandwidthMbps: 100,
          lat,
          lng,
          geoLabel: `${lat.toFixed(4)}° N, ${lng.toFixed(4)}° E`,
          discoveredFromLan: true,
        });
      }

      state.devices = discovered;
      state.mikrotik.lastConnected = new Date().toISOString();
      state.activities = [
        {
          id: `act-${Date.now()}`,
          deviceName: 'MikroTik RouterOS',
          description: `تم جلب البيانات الحقيقية بنجاح (${discovered.length} أجهزة وواجهات).`,
          timeAgo: 'الآن',
          severity: 'normal',
        },
        ...state.activities.slice(0, 8),
      ];
      saveState(state);
      res.json({ success: true, count: discovered.length, devices: state.devices });
    } catch (err) {
      client.close();
      res.status(502).json({
        error: err instanceof Error ? err.message : 'فشل جلب البيانات من راوتر MikroTik',
        configured: true,
      });
    }
  });

  // Enable or Disable Interface on MikroTik (Admin Only)
  app.post('/api/mikrotik/interface/toggle', async (req, res) => {
    if (getRequestRole(req) !== 'admin') {
      return res.status(403).json({ error: 'التحكم في تشغيل وإيقاف الواجهات متاح لمسؤول النظام فقط.' });
    }
    const { interfaceName, enable } = req.body;
    if (!interfaceName) {
      return res.status(400).json({ error: 'اسم الواجهة مطلوب.' });
    }
    const cfg = state.mikrotik;
    if (!cfg?.configured || !cfg.routerIp) {
      return res.status(400).json({ error: 'الرجاء تكوين إعدادات الاتصال بالراوتر أولاً' });
    }
    const client = new MikroTikClient(cfg.routerIp, cfg.port || 8728, 4000);
    try {
      await client.connect();
      await client.login(cfg.username, cfg.password || '');
      const cmd = enable ? '/interface/enable' : '/interface/disable';
      await client.query(cmd, { numbers: String(interfaceName).trim() });
      client.close();

      state.devices = state.devices.map((d) => {
        if (d.name === interfaceName || d.id === `mt-iface-${interfaceName}`) {
          return {
            ...d,
            status: enable ? 'online' : 'abnormal',
            uptime: enable ? 'متصل ونشط' : 'معطل بواسطة المدير',
          };
        }
        return d;
      });
      saveState(state);
      res.json({
        success: true,
        message: `تم ${enable ? 'تشغيل' : 'إيقاف'} الواجهة (${interfaceName}) في راوتر MikroTik بنجاح.`,
        devices: state.devices,
      });
    } catch (err) {
      client.close();
      res.status(502).json({
        error: err instanceof Error ? err.message : 'فشل تنفيذ الأمر على راوتر MikroTik',
      });
    }
  });

  // Save manual Lat/Long Coordinates for a MikroTik device
  app.post('/api/devices/:id/coords', (req, res) => {
    if (getRequestRole(req) !== 'admin') {
      return res.status(403).json({ error: 'تعديل إحداثيات الأجهزة متاح للمدير فقط.' });
    }
    const { id } = req.params;
    const { lat, lng } = req.body;
    const numLat = Number(lat);
    const numLng = Number(lng);
    if (!Number.isFinite(numLat) || !Number.isFinite(numLng)) {
      return res.status(400).json({ error: 'الإحداثيات المدخلة غير صحيحة.' });
    }

    if (!state.mikrotik.deviceCoordinates) {
      state.mikrotik.deviceCoordinates = {};
    }
    state.mikrotik.deviceCoordinates[id] = { lat: numLat, lng: numLng };

    state.devices = state.devices.map((d) => {
      if (d.id === id) {
        return {
          ...d,
          lat: numLat,
          lng: numLng,
          geoLabel: `${numLat.toFixed(4)}° N, ${numLng.toFixed(4)}° E`,
        };
      }
      return d;
    });
    saveState(state);
    res.json({ success: true, message: 'تم حفظ إحداثيات الجهاز على الخريطة بنجاح.' });
  });

  if (process.env.NODE_ENV !== 'production') {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.resolve(process.cwd(), 'dist');
    app.use(express.static(distDir));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`LAN Manager server running on http://0.0.0.0:${PORT}`);
  });
}

startServer();
