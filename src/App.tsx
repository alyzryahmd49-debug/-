/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import { useEffect, useState } from 'react';
import {
  Home,
  Laptop,
  Map,
  Network,
  Settings,
  Sparkles,
  MessageSquare,
  Users,
  User,
  Shield,
  Wrench,
  WifiOff,
} from 'lucide-react';
import {
  ApprovalRequest,
  DEFAULT_MIKROTIK_CONFIG,
  HostNetworkInfo,
  INITIAL_APPROVAL_REQUESTS,
  INITIAL_NETWORK_SETTINGS,
  MikroTikConfig,
  NetworkActivity,
  NetworkDevice,
  NetworkSettings,
  UserSession,
} from './data/mockNetwork';
import { LoginScreen } from './components/LoginScreen';
import { DashboardScreen } from './components/DashboardScreen';
import { DevicesScreen } from './components/DevicesScreen';
import { MapScreen } from './components/MapScreen';
import { SettingsScreen } from './components/SettingsScreen';
import { AiAssistantScreen } from './components/AiAssistantScreen';
import { ChatScreen } from './components/ChatScreen';
import { ProfileScreen } from './components/ProfileScreen';
import { ActivationScreen } from './components/ActivationScreen';
import { OfflineIndicator } from './components/OfflineIndicator';
import { checkLicenseStatus, LicenseStatus } from './utils/licenseManager';

type AppTab = 'home' | 'devices' | 'map' | 'ai' | 'chat' | 'settings' | 'profile';

const NAV_ITEMS: { id: AppTab; label: string; icon: any }[] = [
  { id: 'home', label: 'الرئيسية', icon: Home },
  { id: 'devices', label: 'الأجهزة', icon: Laptop },
  { id: 'map', label: 'الخريطة', icon: Map },
  { id: 'ai', label: 'المساعد الذكي', icon: Sparkles },
  { id: 'chat', label: 'المجتمع', icon: Users },
];

export default function App() {
  const [session, setSession] = useState<UserSession | null>(null);
  const [activeTab, setActiveTab] = useState<AppTab>('home');
  const [deviceFilter, setDeviceFilter] = useState<'all' | 'online' | 'abnormal'>('all');
  const [focusedDeviceId, setFocusedDeviceId] = useState<string>('');
  const [isDark, setIsDark] = useState(false);
  const [mapsQuotaExceeded, setMapsQuotaExceeded] = useState(false);
  const [mapsApiKey, setMapsApiKey] = useState<string>(
    import.meta.env.VITE_GOOGLE_MAPS_API_KEY || ''
  );
  const [licenseStatus, setLicenseStatus] = useState<LicenseStatus>(() => checkLicenseStatus());

  const [devices, setDevices] = useState<NetworkDevice[]>([]);
  const [activities, setActivities] = useState<NetworkActivity[]>([]);
  const [hostInfo, setHostInfo] = useState<HostNetworkInfo | null>(null);
  const [networkSettings, setNetworkSettings] = useState<NetworkSettings>(
    INITIAL_NETWORK_SETTINGS
  );
  const [approvalRequests, setApprovalRequests] = useState<ApprovalRequest[]>(
    INITIAL_APPROVAL_REQUESTS
  );
  const [mikrotikConfig, setMikrotikConfig] = useState<MikroTikConfig>(() => {
    try {
      const stored = localStorage.getItem('mikrotik_config');
      if (stored) return JSON.parse(stored);
    } catch {
      // ignore
    }
    return DEFAULT_MIKROTIK_CONFIG;
  });

  const [isOnline, setIsOnline] = useState(
    typeof navigator !== 'undefined' ? navigator.onLine : true
  );

  useEffect(() => {
    const handleOnline = () => setIsOnline(true);
    const handleOffline = () => setIsOnline(false);
    window.addEventListener('online', handleOnline);
    window.addEventListener('offline', handleOffline);
    return () => {
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('offline', handleOffline);
    };
  }, []);

  useEffect(() => {
    const onQuotaExceeded = () => setMapsQuotaExceeded(true);
    window.addEventListener('gmp-quota-exceeded', onQuotaExceeded);
    return () => window.removeEventListener('gmp-quota-exceeded', onQuotaExceeded);
  }, []);

  useEffect(() => {
    const root = document.documentElement;
    if (isDark) {
      root.classList.add('dark');
    } else {
      root.classList.remove('dark');
    }
  }, [isDark]);

  const reloadState = async () => {
    try {
      const stateRes = await fetch('/api/state');
      if (stateRes.ok) {
        const data = await stateRes.json();
        if (Array.isArray(data.devices)) setDevices(data.devices);
        if (data.networkSettings) setNetworkSettings(data.networkSettings);
        if (Array.isArray(data.approvalRequests)) setApprovalRequests(data.approvalRequests);
        if (Array.isArray(data.activities)) setActivities(data.activities);
        if (data.hostInfo) setHostInfo(data.hostInfo);
        if (data.mikrotik) setMikrotikConfig(data.mikrotik);
      }
      const cfgRes = await fetch('/api/mikrotik/config');
      if (cfgRes.ok) {
        const cfgData = await cfgRes.json();
        if (cfgData.config) {
          setMikrotikConfig((prev) => ({ ...prev, ...cfgData.config }));
        }
      }
    } catch {
      // Fallback to initial state if offline
    }
  };

  useEffect(() => {
    let active = true;
    const bootstrap = async () => {
      await reloadState();
      if (!import.meta.env.VITE_GOOGLE_MAPS_API_KEY && active) {
        try {
          const keyRes = await fetch('/api/config/maps-key');
          if (keyRes.ok && active) {
            const { apiKey } = await keyRes.json();
            if (apiKey) setMapsApiKey(apiKey);
          }
        } catch {
          // Ignore key fetch errors
        }
      }
    };

    bootstrap();
    return () => {
      active = false;
    };
  }, []);

  const authHeaders = (): Record<string, string> => ({
    'Content-Type': 'application/json',
    'x-user-role': session?.role ?? 'technician',
  });

  const handleLoginSuccess = (newSession: UserSession) => {
    setSession(newSession);
    setActiveTab('home');
  };

  const handleNavigateDevices = (filter: 'all' | 'online' | 'abnormal') => {
    setDeviceFilter(filter);
    setActiveTab('devices');
  };

  const handleNavigateMap = (deviceId: string) => {
    setFocusedDeviceId(deviceId);
    setActiveTab('map');
  };

  const handleLogout = async () => {
    await fetch('/api/auth/logout', { method: 'POST' }).catch(() => {});
    setSession(null);
    setActiveTab('home');
  };

  const handleScanRealNetwork = async (): Promise<{ discoveredCount: number; arpCount: number }> => {
    const res = await fetch('/api/network/scan', {
      method: 'POST',
      headers: authHeaders(),
    });
    if (!res.ok) {
      throw new Error('تعذر فحص الشبكة عبر الخادم');
    }
    const data = await res.json();
    if (data.state) {
      setDevices(data.state.devices);
      setActivities(data.state.activities);
      setNetworkSettings(data.state.networkSettings);
      setApprovalRequests(data.state.approvalRequests);
    }
    if (data.hostInfo) {
      setHostInfo(data.hostInfo);
    }
    return {
      discoveredCount: data.discoveredCount ?? 0,
      arpCount: data.arpCount ?? 0,
    };
  };

  // Direct Admin Device Operations
  const handleAddDeviceDirect = async (draft: Omit<NetworkDevice, 'id'>) => {
    const res = await fetch('/api/devices', {
      method: 'POST',
      headers: authHeaders(),
      body: JSON.stringify(draft),
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.error || 'تعذر إضافة الجهاز');
    }
    setDevices((prev) => [data as NetworkDevice, ...prev]);
  };

  const handleUpdateDeviceDirect = async (deviceId: string, updates: Partial<NetworkDevice>) => {
    const res = await fetch(`/api/devices/${encodeURIComponent(deviceId)}`, {
      method: 'PATCH',
      headers: authHeaders(),
      body: JSON.stringify(updates),
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.error || 'تعذر تحديث بيانات الجهاز');
    }
    setDevices((prev) =>
      prev.map((device) => (device.id === deviceId ? (data as NetworkDevice) : device))
    );
  };

  const handleDeleteDeviceDirect = async (deviceId: string) => {
    const res = await fetch(`/api/devices/${encodeURIComponent(deviceId)}`, {
      method: 'DELETE',
      headers: authHeaders(),
    });
    if (!res.ok) {
      const data = await res.json().catch(() => ({}));
      throw new Error(data.error || 'تعذر حذف الجهاز');
    }
    setDevices((prev) => prev.filter((device) => device.id !== deviceId));
    if (focusedDeviceId === deviceId) {
      setFocusedDeviceId('');
    }
  };

  const handleUpdateDeviceLocation = async (deviceId: string, lat: number, lng: number) => {
    const res = await fetch(`/api/devices/${encodeURIComponent(deviceId)}/coords`, {
      method: 'POST',
      headers: authHeaders(),
      body: JSON.stringify({ lat, lng }),
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.error || 'تعذر حفظ إحداثيات الجهاز');
    }
    if (data.device) {
      setDevices((prev) =>
        prev.map((d) => (d.id === deviceId ? (data.device as NetworkDevice) : d))
      );
    } else {
      setDevices((prev) =>
        prev.map((d) =>
          d.id === deviceId
            ? { ...d, lat, lng, geoLabel: `${lat.toFixed(4)}° N, ${lng.toFixed(4)}° E` }
            : d
        )
      );
    }
  };

  const handleSaveMikroTikConfig = async (cfg: MikroTikConfig) => {
    const res = await fetch('/api/mikrotik/config', {
      method: 'POST',
      headers: authHeaders(),
      body: JSON.stringify(cfg),
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.error || 'تعذر حفظ إعدادات راوتر MikroTik');
    }
    setMikrotikConfig(data.config || cfg);
  };

  const handleSyncMikroTik = async () => {
    const res = await fetch('/api/mikrotik/sync', {
      method: 'POST',
      headers: authHeaders(),
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.error || 'تعذر جلب الأجهزة من راوتر MikroTik');
    }
    if (Array.isArray(data.devices)) {
      setDevices(data.devices);
      if (data.devices.length > 0) {
        setFocusedDeviceId((prev) => prev || data.devices[0].id);
      }
    }
    if (data.state?.networkSettings) {
      setNetworkSettings(data.state.networkSettings);
    }
  };

  const handleToggleInterface = async (interfaceName: string, enable: boolean) => {
    const res = await fetch('/api/mikrotik/interface/toggle', {
      method: 'POST',
      headers: authHeaders(),
      body: JSON.stringify({ interfaceName, enable }),
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.error || 'تعذر تنفيذ أمر تشغيل/إيقاف الواجهة في الراوتر');
    }
    if (Array.isArray(data.devices)) {
      setDevices(data.devices);
    }
  };

  // Direct Admin Network Settings
  const handleUpdateNetworkSettingsDirect = async (updates: Partial<NetworkSettings>) => {
    const res = await fetch('/api/network-settings', {
      method: 'PUT',
      headers: authHeaders(),
      body: JSON.stringify(updates),
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.error || 'تعذر حفظ إعدادات الشبكة');
    }
    setNetworkSettings(data as NetworkSettings);
  };

  // Technician Approval Request Submissions
  const handleRequestAddDevice = async (draft: Omit<NetworkDevice, 'id'>) => {
    const res = await fetch('/api/requests', {
      method: 'POST',
      headers: authHeaders(),
      body: JSON.stringify({
        type: 'add_device',
        requestedBy: session?.username ?? 'tech01',
        summary: `طلب إضافة جهاز جديد: ${draft.name}`,
        details: `IP: ${draft.ip} · MAC: ${draft.mac} · الموقع: ${draft.location}`,
        deviceDraft: draft,
      }),
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.error || 'تعذر إرسال طلب الإضافة');
    }
    setApprovalRequests((prev) => [data as ApprovalRequest, ...prev]);
  };

  const handleRequestEditDevice = async (device: NetworkDevice, updates: Partial<NetworkDevice>) => {
    const res = await fetch('/api/requests', {
      method: 'POST',
      headers: authHeaders(),
      body: JSON.stringify({
        type: 'edit_device',
        requestedBy: session?.username ?? 'tech01',
        summary: `طلب تعديل الجهاز: ${device.name}`,
        details: `الاسم: ${updates.name ?? device.name} · IP: ${updates.ip ?? device.ip} · الحالة: ${(updates.status ?? device.status) === 'online' ? 'متصل' : 'غير متصل'}`,
        deviceId: device.id,
        deviceUpdates: updates,
      }),
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.error || 'تعذر إرسال طلب التعديل');
    }
    setApprovalRequests((prev) => [data as ApprovalRequest, ...prev]);
  };

  const handleRequestNetworkSettingsChange = async (updates: Partial<NetworkSettings>) => {
    const res = await fetch('/api/requests', {
      method: 'POST',
      headers: authHeaders(),
      body: JSON.stringify({
        type: 'edit_network',
        requestedBy: session?.username ?? 'tech01',
        summary: 'طلب تعديل إعدادات الشبكة المحلية',
        details: `الشبكة: ${updates.networkName ?? networkSettings.networkName} · البوابة: ${updates.gatewayIp ?? networkSettings.gatewayIp} · DNS: ${updates.dnsPrimary ?? networkSettings.dnsPrimary}`,
        networkUpdates: updates,
      }),
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.error || 'تعذر إرسال طلب تعديل الشبكة');
    }
    setApprovalRequests((prev) => [data as ApprovalRequest, ...prev]);
  };

  // Admin Approve / Reject Handlers
  const handleApproveRequest = async (requestId: string) => {
    const res = await fetch(`/api/requests/${encodeURIComponent(requestId)}/approve`, {
      method: 'POST',
      headers: authHeaders(),
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.error || 'تعذر اعتماد الطلب');
    }
    setDevices(data.devices);
    setNetworkSettings(data.networkSettings);
    setApprovalRequests(data.approvalRequests);
  };

  const handleRejectRequest = async (requestId: string) => {
    const res = await fetch(`/api/requests/${encodeURIComponent(requestId)}/reject`, {
      method: 'POST',
      headers: authHeaders(),
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error(data.error || 'تعذر رفض الطلب');
    }
    setApprovalRequests(data.approvalRequests);
  };

  const quotaBanner = mapsQuotaExceeded ? (
    <div className="bg-amber-50 border-b border-amber-200 text-amber-900 px-4 py-2.5 text-xs md:text-sm text-center sticky top-0 z-50 shadow-sm">
      <span>
        Google Maps Platform quota reached. If you are the app owner, visit{' '}
        <a
          href="https://developers.google.com/maps/ai/ai-studio?utm_campaign=gmp_mcp_codeassist_v1_aistudio#quota_exceeded_errors"
          target="_blank"
          rel="noopener noreferrer"
          className="underline font-semibold text-amber-950 hover:text-amber-800"
        >
          maps developer site
        </a>{' '}
        for instructions to update your account.
      </span>
    </div>
  ) : null;

  if (!licenseStatus.isLicensed && !licenseStatus.isTrialActive) {
    return (
      <ActivationScreen
        onActivatedSuccessfully={() => setLicenseStatus(checkLicenseStatus())}
      />
    );
  }

  if (!session) {
    return (
      <>
        <OfflineIndicator />
        {quotaBanner}
        <LoginScreen onLoginSuccess={handleLoginSuccess} />
      </>
    );
  }

  const trialBanner = licenseStatus.isTrialActive ? (
    <div className="bg-amber-500/10 border-b border-amber-500/20 px-4 py-1.5 flex items-center justify-between text-xs text-amber-800 dark:text-amber-200">
      <div className="flex items-center gap-2">
        <span className="w-2 h-2 rounded-full bg-amber-500 animate-pulse" />
        <span className="font-semibold">
          فترة تجريبية لتطبيق شبكتي: متبقي {licenseStatus.remainingDays} يوم ({licenseStatus.remainingHours} ساعة)
        </span>
      </div>
      <button
        type="button"
        onClick={() => setActiveTab('settings')}
        className="font-bold text-amber-700 dark:text-amber-400 hover:underline cursor-pointer"
      >
        تفعيل الآن &larr;
      </button>
    </div>
  ) : null;

  const pendingRequestsCount = approvalRequests.filter((r) => r.status === 'pending').length;

  return (
    <div className="min-h-dvh bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-slate-100">
      <OfflineIndicator />
      {quotaBanner}
      {trialBanner}

      <div className="max-w-6xl mx-auto flex min-h-dvh">
        {/* Desktop Navigation Rail */}
        <aside
          aria-label="القائمة الجانبية"
          className="hidden lg:flex lg:flex-col lg:w-64 lg:shrink-0 border-l border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 px-4 py-6"
        >
          <div className="flex items-center gap-3 px-3 mb-8">
            <div className="w-10 h-10 rounded-xl bg-gradient-to-br from-blue-600 to-indigo-800 p-0.5 shadow-sm shrink-0">
              <img src="/icon.svg" alt="شبكتي" className="w-full h-full rounded-[10px]" />
            </div>
            <div>
              <span className="text-lg font-bold tracking-tight text-slate-900 dark:text-slate-100 whitespace-nowrap block leading-tight">
                شـبـكـتـي
              </span>
              <span className="text-[11px] font-medium text-slate-400 dark:text-slate-500 block">
                إدارة ومراقبة الشبكة
              </span>
            </div>
          </div>

          <nav className="space-y-1.5 flex-1">
            {NAV_ITEMS.map((item) => {
              const Icon = item.icon;
              const isActive = activeTab === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => setActiveTab(item.id)}
                  className={`w-full min-h-[48px] px-3.5 rounded-xl flex items-center justify-between gap-3 text-sm font-medium transition-colors cursor-pointer whitespace-nowrap ${
                    isActive
                      ? 'bg-blue-600/10 dark:bg-blue-500/15 text-blue-700 dark:text-blue-300 font-semibold'
                      : 'text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800 hover:text-slate-900 dark:hover:text-slate-100'
                  }`}
                >
                  <span className="flex items-center gap-3">
                    <Icon className="w-5 h-5 shrink-0" />
                    <span>{item.label}</span>
                  </span>
                </button>
              );
            })}
          </nav>

          {/* Desktop Footer Actions: Profile & Settings */}
          <div className="pt-4 border-t border-slate-200 dark:border-slate-800 space-y-1.5">
            <button
              type="button"
              onClick={() => setActiveTab('profile')}
              className={`w-full min-h-[44px] px-3.5 rounded-xl flex items-center justify-between gap-3 text-sm font-medium transition-colors cursor-pointer ${
                activeTab === 'profile'
                  ? 'bg-indigo-600/10 text-indigo-600 dark:text-indigo-400 font-semibold'
                  : 'text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800'
              }`}
            >
              <div className="flex items-center gap-2.5 truncate">
                <div className="w-7 h-7 rounded-lg bg-gradient-to-br from-indigo-500 to-cyan-500 text-white font-bold text-xs flex items-center justify-center shrink-0">
                  {session.username.slice(0, 1).toUpperCase()}
                </div>
                <span className="truncate">{session.username}</span>
              </div>
              <span className="text-[10px] px-1.5 py-0.5 rounded-md bg-slate-100 dark:bg-slate-800 text-slate-500 font-semibold">
                {session.role === 'admin' ? 'مدير' : 'فني'}
              </span>
            </button>

            <button
              type="button"
              onClick={() => setActiveTab('settings')}
              className={`w-full min-h-[44px] px-3.5 rounded-xl flex items-center justify-between gap-3 text-sm font-medium transition-colors cursor-pointer ${
                activeTab === 'settings'
                  ? 'bg-blue-600/10 text-blue-700 dark:text-blue-300 font-semibold'
                  : 'text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800'
              }`}
            >
              <span className="flex items-center gap-2.5">
                <Settings className="w-4 h-4" />
                <span>الإعدادات</span>
              </span>
              {session.role === 'admin' && pendingRequestsCount > 0 && (
                <span className="text-xs font-bold px-1.5 py-0.2 rounded-full bg-rose-500 text-white tabular-nums">
                  {pendingRequestsCount}
                </span>
              )}
            </button>
          </div>
        </aside>

        {/* Main Content Area */}
        <div className="flex-1 min-w-0 flex flex-col">
          {/* Mobile Top Header */}
          <header className="lg:hidden flex items-center justify-between px-4 h-14 border-b border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 sticky top-0 z-30">
            <div className="flex items-center gap-2.5">
              <div className="w-8 h-8 rounded-lg bg-gradient-to-br from-blue-600 to-indigo-800 p-0.5 shadow-sm">
                <img src="/icon.svg" alt="شبكتي" className="w-full h-full rounded-[6px]" />
              </div>
              <span className="text-base font-bold text-slate-900 dark:text-slate-100 whitespace-nowrap">
                شـبـكـتـي
              </span>
            </div>

            <div className="flex items-center gap-2">
              {!isOnline && (
                <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-bold bg-rose-500/10 text-rose-600 border border-rose-500/20">
                  <span className="w-1.5 h-1.5 rounded-full bg-rose-500" />
                  غير متصل
                </span>
              )}

              <button
                type="button"
                onClick={() => setActiveTab('profile')}
                className={`px-2.5 py-1 rounded-xl text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer ${
                  activeTab === 'profile'
                    ? 'bg-indigo-600 text-white'
                    : 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300'
                }`}
              >
                {session.role === 'admin' ? (
                  <Shield className="w-3.5 h-3.5 text-blue-500" />
                ) : (
                  <Wrench className="w-3.5 h-3.5 text-amber-500" />
                )}
                <span>{session.username}</span>
              </button>

              <button
                type="button"
                onClick={() => setActiveTab('settings')}
                className={`p-2 rounded-xl relative cursor-pointer ${
                  activeTab === 'settings'
                    ? 'bg-blue-600 text-white'
                    : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
                }`}
              >
                <Settings className="w-4 h-4" />
                {session.role === 'admin' && pendingRequestsCount > 0 && (
                  <span className="absolute -top-1 -right-1 w-4 h-4 rounded-full bg-rose-500 text-white text-[10px] font-bold flex items-center justify-center">
                    {pendingRequestsCount}
                  </span>
                )}
              </button>
            </div>
          </header>

          <main className="flex-1 px-4 py-5 sm:px-6 sm:py-7 lg:px-8 pb-24 lg:pb-8">
            {activeTab === 'home' && (
              <DashboardScreen
                devices={devices}
                activities={activities}
                networkSettings={networkSettings}
                hostInfo={hostInfo}
                username={session.username}
                role={session.role}
                pendingRequestsCount={pendingRequestsCount}
                isMikroTikConfigured={Boolean(mikrotikConfig?.configured && mikrotikConfig?.routerIp)}
                isOnline={isOnline}
                onScanRealNetwork={handleScanRealNetwork}
                onSyncMikroTik={handleSyncMikroTik}
                onNavigateDevices={handleNavigateDevices}
                onNavigateMap={handleNavigateMap}
                onNavigateSettings={() => setActiveTab('settings')}
              />
            )}

            {activeTab === 'devices' && (
              <DevicesScreen
                devices={devices}
                role={session.role}
                filter={deviceFilter}
                isMikroTikConfigured={Boolean(mikrotikConfig?.configured && mikrotikConfig?.routerIp)}
                onFilterChange={setDeviceFilter}
                onLocateDevice={handleNavigateMap}
                onAddDeviceDirect={handleAddDeviceDirect}
                onUpdateDeviceDirect={handleUpdateDeviceDirect}
                onDeleteDeviceDirect={handleDeleteDeviceDirect}
                onRequestAddDevice={handleRequestAddDevice}
                onRequestEditDevice={handleRequestEditDevice}
                onToggleInterface={handleToggleInterface}
                onSyncMikroTik={handleSyncMikroTik}
                onNavigateSettings={() => setActiveTab('settings')}
              />
            )}

            {activeTab === 'map' && (
              <MapScreen
                devices={devices}
                focusedDeviceId={focusedDeviceId}
                mapsApiKey={mapsApiKey}
                role={session.role}
                isMikroTikConfigured={Boolean(mikrotikConfig?.configured && mikrotikConfig?.routerIp)}
                onSelectDevice={setFocusedDeviceId}
                onUpdateDeviceLocation={handleUpdateDeviceLocation}
                onNavigateSettings={() => setActiveTab('settings')}
              />
            )}

            {activeTab === 'ai' && (
              <AiAssistantScreen
                devices={devices}
                networkSettings={networkSettings}
                isMikroTikConfigured={Boolean(mikrotikConfig?.configured && mikrotikConfig?.routerIp)}
                username={session.username}
              />
            )}

            {activeTab === 'chat' && (
              <ChatScreen session={session} />
            )}

            {activeTab === 'profile' && (
              <ProfileScreen
                session={session}
                onLogout={handleLogout}
              />
            )}

            {activeTab === 'settings' && (
              <SettingsScreen
                username={session.username}
                role={session.role}
                isDark={isDark}
                networkSettings={networkSettings}
                approvalRequests={approvalRequests}
                mikrotikConfig={mikrotikConfig}
                onSaveMikroTikConfig={handleSaveMikroTikConfig}
                onSyncMikroTik={handleSyncMikroTik}
                onToggleDark={() => setIsDark((prev) => !prev)}
                onLogout={handleLogout}
                onUpdateNetworkSettingsDirect={handleUpdateNetworkSettingsDirect}
                onRequestNetworkSettingsChange={handleRequestNetworkSettingsChange}
                onApproveRequest={handleApproveRequest}
                onRejectRequest={handleRejectRequest}
                onReloadState={reloadState}
              />
            )}
          </main>
        </div>
      </div>

      {/* Fixed Bottom Navigation Dock for Mobile (5 core items) */}
      <nav
        aria-label="التنقل السفلي"
        className="lg:hidden fixed bottom-0 inset-x-0 z-40 h-16 bg-white/95 dark:bg-slate-900/95 backdrop-blur-md border-t border-slate-200 dark:border-slate-800 grid grid-cols-5 items-center px-1"
      >
        {NAV_ITEMS.map((item) => {
          const Icon = item.icon;
          const isActive = activeTab === item.id;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => setActiveTab(item.id)}
              aria-current={isActive ? 'page' : undefined}
              className={`min-h-[48px] h-full flex flex-col items-center justify-center gap-1 transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-blue-600 ${
                isActive
                  ? 'text-blue-600 dark:text-blue-400 font-semibold'
                  : 'text-slate-500 dark:text-slate-400 hover:text-slate-800 dark:hover:text-slate-200'
              }`}
            >
              <Icon className="w-5 h-5" strokeWidth={isActive ? 2.4 : 1.9} />
              <span className="text-[10px] leading-none tracking-tight whitespace-nowrap">
                {item.label}
              </span>
            </button>
          );
        })}
      </nav>
    </div>
  );
}
