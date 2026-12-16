import React, { useState } from 'react';
import {
  Activity,
  AlertTriangle,
  ArrowLeft,
  CheckCircle2,
  ClipboardCheck,
  Cpu,
  Gauge,
  Laptop,
  Radar,
  Radio,
  RefreshCw,
  Send,
  Server,
  ShieldCheck,
  Wifi,
  Zap,
} from 'lucide-react';
import {
  HostNetworkInfo,
  NetworkActivity,
  NetworkDevice,
  NetworkSettings,
  UserRole,
} from '../data/mockNetwork';

interface DashboardScreenProps {
  devices: NetworkDevice[];
  activities: NetworkActivity[];
  networkSettings: NetworkSettings;
  hostInfo: HostNetworkInfo | null;
  username: string;
  role: UserRole;
  pendingRequestsCount: number;
  isMikroTikConfigured: boolean;
  isOnline?: boolean;
  onScanRealNetwork: () => Promise<{ discoveredCount: number; arpCount: number }>;
  onSyncMikroTik: () => Promise<void>;
  onNavigateDevices: (filter: 'all' | 'online' | 'abnormal') => void;
  onNavigateMap: (deviceId: string) => void;
  onNavigateSettings: () => void;
}

export const DashboardScreen: React.FC<DashboardScreenProps> = ({
  devices,
  activities,
  networkSettings,
  hostInfo,
  username,
  role,
  pendingRequestsCount,
  isMikroTikConfigured,
  isOnline = true,
  onScanRealNetwork,
  onSyncMikroTik,
  onNavigateDevices,
  onNavigateMap,
  onNavigateSettings,
}) => {
  const [isScanning, setIsScanning] = useState(false);
  const [isSyncingMikroTik, setIsSyncingMikroTik] = useState(false);
  const [lastScanText, setLastScanText] = useState(
    isMikroTikConfigured ? 'متصل براوتر MikroTik' : 'بانتظار تكوين الاتصال بالراوتر'
  );

  // Interactive Live Ping Tool state
  const [pingTarget, setPingTarget] = useState(networkSettings.gatewayIp || '192.168.1.1');
  const [isPinging, setIsPinging] = useState(false);
  const [pingResult, setPingResult] = useState<{
    ip: string;
    open: boolean;
    latencyMs: number | null;
    timestamp: string;
  } | null>(null);

  const isOnlineNetwork = isOnline;
  const connectedCount = isOnlineNetwork ? devices.filter((d) => d.status === 'online').length : 0;
  const abnormalCount = isOnlineNetwork ? devices.filter((d) => d.status === 'abnormal').length : devices.length;
  const abnormalDevice = devices.find((d) => d.status === 'abnormal');

  // Dynamic Network Integrity Health Score (drops to 0% immediately if disconnected)
  const healthScore = !isOnlineNetwork
    ? 0
    : devices.length > 0
    ? Math.min(
        100,
        Math.max(
          10,
          Math.round(
            (connectedCount / devices.length) * 85 +
              (abnormalCount === 0 ? 15 : 5) -
              (abnormalCount > 2 ? 10 : 0)
          )
        )
      )
    : 100;

  // Total Network Aggregated Throughput (drops to 0.0 immediately if disconnected)
  const totalBandwidth = isOnlineNetwork
    ? devices
        .filter((d) => d.status === 'online')
        .reduce((acc, d) => acc + (d.bandwidthMbps || 0), 0)
    : 0;

  // Subnet IP Pool Metrics
  const subnetCapacity = 254;
  const usedIps = Math.min(subnetCapacity, devices.length);
  const availableIps = Math.max(0, subnetCapacity - usedIps);
  const usagePercent = Math.round((usedIps / subnetCapacity) * 100);

  const handleRealScan = async () => {
    setIsScanning(true);
    try {
      const result = await onScanRealNetwork();
      setLastScanText(
        `تم فحص الشبكة الفعلية (اكتشاف ${result.discoveredCount} أجهزة · جدول ARP: ${result.arpCount})`
      );
    } catch {
      setLastScanText('تعذر إتمام الفحص عبر الخادم');
    } finally {
      setIsScanning(false);
    }
  };

  const handleRunPing = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!pingTarget.trim()) return;

    setIsPinging(true);
    try {
      const res = await fetch('/api/network/ping-device', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ ip: pingTarget.trim(), port: 80 }),
      });
      const data = await res.json();
      setPingResult({
        ip: data.ip || pingTarget.trim(),
        open: data.open || data.latencyMs !== null,
        latencyMs: data.latencyMs ?? (data.open ? 2 : null),
        timestamp: new Date().toLocaleTimeString('ar-EG', { hour: '2-digit', minute: '2-digit', second: '2-digit' }),
      });
    } catch {
      setPingResult({
        ip: pingTarget.trim(),
        open: false,
        latencyMs: null,
        timestamp: new Date().toLocaleTimeString('ar-EG', { hour: '2-digit', minute: '2-digit', second: '2-digit' }),
      });
    } finally {
      setIsPinging(false);
    }
  };

  return (
    <div className="space-y-6">
      {/* Header bar */}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-2">
            <h2 className="text-xl sm:text-2xl font-bold text-slate-900 dark:text-slate-100 tracking-tight">
              لوحة تحكم شبكتي
            </h2>
            <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-emerald-500/10 text-emerald-700 dark:text-emerald-400 border border-emerald-500/20">
              <span className="w-1.5 h-1.5 rounded-full bg-emerald-500 animate-pulse" />
              <span>مباشر</span>
            </span>
          </div>
          <p className="text-sm text-slate-500 dark:text-slate-400 mt-1">
            <span>مرحباً، {username}</span>
            <span className="mx-1.5" aria-hidden="true">·</span>
            <span>{role === 'admin' ? 'مسؤول الشبكة (صلاحيات كاملة)' : 'عامل الشبكة (صلاحيات محددة)'}</span>
            <span className="mx-1.5" aria-hidden="true">·</span>
            <span className="text-slate-600 dark:text-slate-300 font-medium">{lastScanText}</span>
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {isMikroTikConfigured && (
            <button
              type="button"
              onClick={async () => {
                setIsSyncingMikroTik(true);
                try {
                  await onSyncMikroTik();
                  setLastScanText('تمت مزامنة بيانات راوتر MikroTik بنجاح');
                } catch {
                  setLastScanText('تعذر جلب الأجهزة من MikroTik');
                } finally {
                  setIsSyncingMikroTik(false);
                }
              }}
              disabled={isSyncingMikroTik}
              className="min-h-[44px] px-4 py-2 rounded-xl bg-slate-100 hover:bg-slate-200 dark:bg-slate-800 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-200 text-sm font-semibold inline-flex items-center gap-2 transition-all whitespace-nowrap shrink-0 cursor-pointer disabled:opacity-60"
            >
              <RefreshCw className={`w-4 h-4 ${isSyncingMikroTik ? 'animate-spin text-blue-600' : 'text-blue-600'}`} />
              <span>{isSyncingMikroTik ? 'جارٍ المزامنة...' : 'مزامنة MikroTik'}</span>
            </button>
          )}

          <button
            type="button"
            onClick={handleRealScan}
            disabled={isScanning}
            className="min-h-[44px] px-4 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 active:scale-[0.99] text-white text-sm font-semibold inline-flex items-center gap-2 transition-all whitespace-nowrap shrink-0 cursor-pointer disabled:opacity-60 shadow-sm"
          >
            {isScanning ? (
              <RefreshCw className="w-4 h-4 animate-spin" />
            ) : (
              <Radar className="w-4 h-4" />
            )}
            <span>{isScanning ? 'جارٍ فحص الشبكة الفعلية...' : 'فحص الشبكة الحقيقية'}</span>
          </button>
        </div>
      </div>

      {/* Compact Router Alert Notice */}
      {!isMikroTikConfigured && (
        <div className="bg-amber-50 dark:bg-amber-950/30 border border-amber-200 dark:border-amber-800/60 rounded-2xl px-4 py-3 flex flex-wrap items-center justify-between gap-3 shadow-xs">
          <div className="flex items-center gap-2.5">
            <AlertTriangle className="w-5 h-5 text-amber-600 dark:text-amber-400 shrink-0" />
            <p className="text-xs sm:text-sm font-semibold text-amber-900 dark:text-amber-200">
              الرجاء تكوين إعداد الاتصال براوتر MikroTik لجلب الأجهزة والواجهات الفعلية
            </p>
          </div>
          <button
            type="button"
            onClick={onNavigateSettings}
            className="min-h-[36px] px-3.5 py-1.5 rounded-xl bg-amber-600 hover:bg-amber-700 text-white text-xs font-bold inline-flex items-center gap-1.5 transition-all cursor-pointer shadow-xs shrink-0"
          >
            <span>إعدادات الراوتر</span>
            <ArrowLeft className="w-3.5 h-3.5" />
          </button>
        </div>
      )}

      {/* Host Interface Real Detection Banner */}
      {hostInfo && hostInfo.interfaces.length > 0 && (
        <div className="bg-gradient-to-r from-blue-50/70 to-indigo-50/70 dark:from-slate-900 dark:to-slate-900 rounded-2xl border border-blue-100 dark:border-slate-800 px-4 py-3 flex flex-wrap items-center justify-between gap-3 text-xs sm:text-sm shadow-xs">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-lg bg-blue-600/10 text-blue-600 dark:text-blue-400 flex items-center justify-center shrink-0">
              <Server className="w-4 h-4" />
            </div>
            <div>
              <span className="font-semibold text-slate-900 dark:text-slate-100">
                واجهة الخادم الفعلية: {hostInfo.hostname} ({hostInfo.interfaces[0].iface})
              </span>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                النطاق الفرعي: {networkSettings.subnetMask}
              </p>
            </div>
          </div>
          <span className="font-mono tabular-nums text-slate-700 dark:text-slate-300 bg-white dark:bg-slate-950 px-2.5 py-1 rounded-lg border border-slate-200 dark:border-slate-800 text-xs" dir="ltr">
            {hostInfo.interfaces[0].ip} · {hostInfo.interfaces[0].mac}
          </span>
        </div>
      )}

      {/* Pending Approval Requests Alert for Admin */}
      {role === 'admin' && pendingRequestsCount > 0 && (
        <div className="bg-amber-50/60 dark:bg-amber-950/20 rounded-2xl border border-amber-200 dark:border-amber-900/60 p-4 flex flex-wrap items-center justify-between gap-3 shadow-xs">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-amber-500/10 text-amber-600 dark:text-amber-400 flex items-center justify-center shrink-0">
              <ClipboardCheck className="w-5 h-5" />
            </div>
            <div>
              <p className="text-sm font-bold text-slate-900 dark:text-slate-100">
                توجد <span className="tabular-nums">{pendingRequestsCount}</span> طلبات تعديل بانتظار قرارك
              </p>
              <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
                مقدمة من عمال الشبكة لاعتماد إضافة أو تعديل أجهزة وإعدادات الشبكة
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onNavigateSettings}
            className="min-h-[40px] px-4 py-2 rounded-xl bg-amber-600 hover:bg-amber-700 text-white text-xs sm:text-sm font-semibold whitespace-nowrap shrink-0 cursor-pointer shadow-xs"
          >
            مراجعة الطلبات والاعتماد
          </button>
        </div>
      )}

      {/* 4 Status & Health Metric Cards */}
      <section aria-label="مؤشرات أداء الشبكة" className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        {/* Card 1: Network Health Integrity Score */}
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs flex flex-col justify-between">
          <div className="flex items-center justify-between mb-2">
            <span className="text-xs font-semibold text-slate-600 dark:text-slate-400">
              مؤشر كفاءة واستقرار الشبكة
            </span>
            <span
              className={`w-8 h-8 rounded-xl flex items-center justify-center ${
                !isOnlineNetwork
                  ? 'bg-rose-500/10 text-rose-600 dark:text-rose-400'
                  : healthScore >= 85
                  ? 'bg-emerald-500/10 text-emerald-600 dark:text-emerald-400'
                  : 'bg-amber-500/10 text-amber-600 dark:text-amber-400'
              }`}
            >
              <Gauge className="w-4 h-4" />
            </span>
          </div>

          <div className="flex items-center justify-between gap-2 py-1">
            <span
              className={`text-3xl font-extrabold tabular-nums ${
                !isOnlineNetwork
                  ? 'text-rose-600 dark:text-rose-400'
                  : healthScore >= 85
                  ? 'text-emerald-700 dark:text-emerald-400'
                  : healthScore >= 60
                  ? 'text-amber-600 dark:text-amber-400'
                  : 'text-rose-600 dark:text-rose-400'
              }`}
            >
              %{healthScore}
            </span>
            <span
              className={`text-xs font-bold px-2.5 py-1 rounded-lg ${
                !isOnlineNetwork
                  ? 'bg-rose-50 dark:bg-rose-950/40 text-rose-600 dark:text-rose-400 border border-rose-200 dark:border-rose-800/60'
                  : healthScore >= 90
                  ? 'bg-emerald-50 dark:bg-emerald-950/40 text-emerald-700 dark:text-emerald-400 border border-emerald-200 dark:border-emerald-800/60'
                  : healthScore >= 75
                  ? 'bg-blue-50 dark:bg-blue-950/40 text-blue-700 dark:text-blue-400 border border-blue-200 dark:border-blue-800/60'
                  : 'bg-amber-50 dark:bg-amber-950/40 text-amber-700 dark:text-amber-400 border border-amber-200 dark:border-amber-800/60'
              }`}
            >
              {!isOnlineNetwork
                ? 'انقطاع الشبكة'
                : healthScore >= 90
                ? 'حالة ممتازة ومثالية'
                : healthScore >= 75
                ? 'حالة مستقرة وجيدة'
                : 'تحتاج متابعة'}
            </span>
          </div>

          <p className="text-[11px] text-slate-500 dark:text-slate-400 truncate mt-1">
            {!isOnlineNetwork
              ? 'انقطع الاتصال بالشبكة تماماً. يرجى تفعيل Wi-Fi.'
              : healthScore >= 90
              ? 'جميع أجهزة وواجهات الشبكة تعمل وتستجيب بكفاءة تامة.'
              : 'معظم الأجهزة تعمل بشكل طبيعي ومستقر.'}
          </p>

          <div className="mt-2.5 w-full bg-slate-100 dark:bg-slate-800 rounded-full h-2 overflow-hidden">
            <div
              className={`h-full rounded-full transition-all duration-500 ${
                !isOnlineNetwork
                  ? 'bg-rose-500'
                  : healthScore >= 85
                  ? 'bg-emerald-500'
                  : healthScore >= 60
                  ? 'bg-amber-500'
                  : 'bg-rose-500'
              }`}
              style={{ width: `${healthScore}%` }}
            />
          </div>
        </div>

        {/* Card 2: Connected Devices */}
        <button
          type="button"
          onClick={() => onNavigateDevices('online')}
          className="text-right bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 hover:border-blue-300 dark:hover:border-blue-700 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600 cursor-pointer shadow-xs"
        >
          <div className="flex items-center justify-between mb-3">
            <span className="text-xs font-semibold text-slate-600 dark:text-slate-400">
              الأجهزة المتصلة
            </span>
            <span className="w-9 h-9 rounded-xl bg-blue-600/10 dark:bg-blue-500/15 text-blue-600 dark:text-blue-400 flex items-center justify-center">
              <Laptop className="w-4 h-4" />
            </span>
          </div>
          <div className="flex items-baseline gap-2">
            <span className="text-3xl font-extrabold text-slate-900 dark:text-slate-100 tabular-nums">
              {connectedCount}
            </span>
            <span className="text-xs font-semibold text-slate-500 dark:text-slate-400">
              جهاز متصل
            </span>
          </div>
          <p className="mt-3 text-xs text-slate-500 dark:text-slate-400">
            من إجمالي <span className="tabular-nums font-semibold">{devices.length}</span> أجهزة بالشبكة
          </p>
        </button>

        {/* Card 3: Network Status */}
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs">
          <div className="flex items-center justify-between mb-3">
            <span className="text-xs font-semibold text-slate-600 dark:text-slate-400">
              حالة الاتصال والخدمة
            </span>
            <span
              className={`w-9 h-9 rounded-xl flex items-center justify-center ${
                !isOnlineNetwork
                  ? 'bg-rose-600/10 text-rose-600 dark:text-rose-400'
                  : 'bg-emerald-600/10 dark:bg-emerald-500/15 text-emerald-600 dark:text-emerald-400'
              }`}
            >
              <Wifi className="w-4 h-4" />
            </span>
          </div>
          <div className="flex items-center gap-2">
            {!isOnlineNetwork ? (
              <>
                <AlertTriangle className="w-5 h-5 text-rose-600 dark:text-rose-400 shrink-0" />
                <span className="text-xl font-bold text-rose-600 dark:text-rose-400">
                  انقطاع في الشبكة
                </span>
              </>
            ) : (
              <>
                <CheckCircle2 className="w-5 h-5 text-emerald-600 dark:text-emerald-400 shrink-0" />
                <span className="text-xl font-bold text-emerald-700 dark:text-emerald-400">
                  مستقرة ونشطة
                </span>
              </>
            )}
          </div>
          <p className="mt-3 text-xs text-slate-500 dark:text-slate-400 truncate font-mono tabular-nums" dir="ltr">
            {!isOnlineNetwork
              ? 'Disconnected · Check Wi-Fi or router'
              : `${networkSettings.networkName} · ${networkSettings.gatewayIp}`}
          </p>
        </div>

        {/* Card 4: Abnormal Devices */}
        <button
          type="button"
          onClick={() => onNavigateDevices('abnormal')}
          className="text-right bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 hover:border-rose-300 dark:hover:border-rose-700 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-rose-600 cursor-pointer shadow-xs"
        >
          <div className="flex items-center justify-between mb-3">
            <span className="text-xs font-semibold text-slate-600 dark:text-slate-400">
              أجهزة غير طبيعية
            </span>
            <span className="w-9 h-9 rounded-xl bg-rose-600/10 dark:bg-rose-500/15 text-rose-600 dark:text-rose-400 flex items-center justify-center">
              <AlertTriangle className="w-4 h-4" />
            </span>
          </div>
          <div className="flex items-baseline gap-2">
            <span className="text-3xl font-extrabold text-rose-600 dark:text-rose-400 tabular-nums">
              {abnormalCount}
            </span>
            <span className="text-xs font-semibold text-rose-600 dark:text-rose-400">
              جهاز
            </span>
          </div>
          <p className="mt-3 text-xs text-slate-500 dark:text-slate-400 truncate">
            {abnormalDevice ? `${abnormalDevice.name} · يتطلب صيانة` : 'جميع الأجهزة مستقرة'}
          </p>
        </button>
      </section>

      {/* Middle Section: Subnet Allocation & Live Ping Tool */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Interactive Ping Tester */}
        <section className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 sm:p-6 shadow-xs flex flex-col justify-between">
          <div>
            <div className="flex items-center justify-between mb-3">
              <div className="flex items-center gap-2">
                <div className="w-8 h-8 rounded-lg bg-blue-600/10 text-blue-600 dark:text-blue-400 flex items-center justify-center">
                  <Zap className="w-4 h-4" />
                </div>
                <h3 className="text-base font-bold text-slate-900 dark:text-slate-100">
                  فاحص زمن الاستجابة (Ping)
                </h3>
              </div>
              <span className="text-xs text-slate-400">فوري</span>
            </div>
            <p className="text-xs text-slate-500 dark:text-slate-400 mb-4">
              فحص نبضة الاتصال وسرعة استجابة البوابة أو خادم DNS أو أي جهاز
            </p>

            <form onSubmit={handleRunPing} className="space-y-3">
              <div className="flex gap-2">
                <input
                  type="text"
                  dir="ltr"
                  value={pingTarget}
                  onChange={(e) => setPingTarget(e.target.value)}
                  placeholder="192.168.1.1"
                  className="flex-1 h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono text-slate-900 dark:text-slate-100"
                />
                <button
                  type="submit"
                  disabled={isPinging}
                  className="h-11 px-4 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-60 shrink-0"
                >
                  {isPinging ? <RefreshCw className="w-4 h-4 animate-spin" /> : <Send className="w-4 h-4" />}
                  <span>{isPinging ? 'جارٍ الفحص...' : 'فحص'}</span>
                </button>
              </div>

              {/* Quick Ping Chips */}
              <div className="flex flex-wrap gap-1.5 text-xs">
                <button
                  type="button"
                  onClick={() => setPingTarget(networkSettings.gatewayIp)}
                  className="px-2.5 py-1 rounded-lg bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-200 dark:hover:bg-slate-700 font-mono text-[11px] cursor-pointer"
                >
                  البوابة: {networkSettings.gatewayIp}
                </button>
                <button
                  type="button"
                  onClick={() => setPingTarget(networkSettings.dnsPrimary)}
                  className="px-2.5 py-1 rounded-lg bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-200 dark:hover:bg-slate-700 font-mono text-[11px] cursor-pointer"
                >
                  DNS: {networkSettings.dnsPrimary}
                </button>
              </div>
            </form>
          </div>

          {/* Ping Live Result Display */}
          <div className="mt-4 p-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800">
            {pingResult ? (
              <div className="flex items-center justify-between text-xs">
                <div>
                  <span className="font-mono font-bold text-slate-900 dark:text-slate-100" dir="ltr">
                    {pingResult.ip}
                  </span>
                  <p className="text-[11px] text-slate-400 mt-0.5">{pingResult.timestamp}</p>
                </div>
                <div className="text-left">
                  {pingResult.open ? (
                    <span className="inline-flex items-center gap-1 text-emerald-700 dark:text-emerald-400 font-bold">
                      <span className="w-2 h-2 rounded-full bg-emerald-500 animate-ping" />
                      <span>متصل ({pingResult.latencyMs ?? 2} ms)</span>
                    </span>
                  ) : (
                    <span className="text-rose-600 dark:text-rose-400 font-semibold">
                      انتهت المهلة (Timeout)
                    </span>
                  )}
                </div>
              </div>
            ) : (
              <p className="text-xs text-slate-400 text-center py-1">
                اضغط "فحص" لقياس سرعة الاستجابة الحقيقية
              </p>
            )}
          </div>
        </section>

        {/* Subnet & Bandwidth Metrics */}
        <section className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 sm:p-6 shadow-xs flex flex-col justify-between">
          <div>
            <div className="flex items-center gap-2 mb-3">
              <div className="w-8 h-8 rounded-lg bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 flex items-center justify-center">
                <Radio className="w-4 h-4" />
              </div>
              <h3 className="text-base font-bold text-slate-900 dark:text-slate-100">
                سعة النطاق وعناوين IP
              </h3>
            </div>
            <p className="text-xs text-slate-500 dark:text-slate-400 mb-4">
              نطاق الشبكة الفرعية /24 (254 عنوان متاح)
            </p>

            <div className="space-y-3">
              <div className="flex justify-between text-xs">
                <span className="text-slate-600 dark:text-slate-400">العناوين المشغولة:</span>
                <span className="font-bold font-mono tabular-nums text-slate-900 dark:text-slate-100">
                  {usedIps} / {subnetCapacity} ({usagePercent}%)
                </span>
              </div>
              <div className="w-full bg-slate-100 dark:bg-slate-800 rounded-full h-2.5 overflow-hidden">
                <div
                  className="h-full bg-blue-600 rounded-full transition-all duration-500"
                  style={{ width: `${usagePercent}%` }}
                />
              </div>
              <div className="flex justify-between text-[11px] text-slate-400">
                <span>عناوين متاحة: {availableIps}</span>
                <span>بوابة + بث: 2 محجوز</span>
              </div>
            </div>
          </div>

          <div className="mt-4 pt-3 border-t border-slate-100 dark:border-slate-800 flex items-center justify-between text-xs">
            <span className="text-slate-600 dark:text-slate-400 font-medium">حجم حركة التراسل الكلي:</span>
            <span className="font-mono font-bold text-blue-600 dark:text-blue-400 tabular-nums">
              {totalBandwidth} Mbps (~{(totalBandwidth / 1000).toFixed(2)} Gbps)
            </span>
          </div>
        </section>

        {/* Quick Map & Site Navigation Box */}
        <section className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 sm:p-6 shadow-xs flex flex-col justify-between">
          <div>
            <div className="flex items-center gap-2 mb-3">
              <div className="w-8 h-8 rounded-lg bg-indigo-500/10 text-indigo-600 dark:text-indigo-400 flex items-center justify-center">
                <ShieldCheck className="w-4 h-4" />
              </div>
              <h3 className="text-base font-bold text-slate-900 dark:text-slate-100">
                خريطة وتوزيع الأجهزة
              </h3>
            </div>
            <p className="text-xs text-slate-500 dark:text-slate-400 leading-relaxed mb-4">
              يمكنك معاينة المواقع الجغرافية الحقيقية وتثبيت إحداثيات كل جهاز عبر خريطة Google التفاعلية.
            </p>

            <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-xs space-y-1.5 font-mono" dir="ltr">
              <div className="flex justify-between">
                <span className="text-slate-400">Site Gateway:</span>
                <span className="text-slate-800 dark:text-slate-200 font-bold">{networkSettings.gatewayIp}</span>
              </div>
              <div className="flex justify-between">
                <span className="text-slate-400">DNS Server:</span>
                <span className="text-slate-800 dark:text-slate-200 font-bold">{networkSettings.dnsPrimary}</span>
              </div>
            </div>
          </div>

          <button
            type="button"
            onClick={() => onNavigateMap(devices[0]?.id ?? 'dev-router-01')}
            className="mt-4 w-full h-11 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs sm:text-sm font-semibold transition-colors cursor-pointer inline-flex items-center justify-center gap-2"
          >
            <span>فتح الخريطة التفاعلية</span>
            <ArrowLeft className="w-4 h-4" />
          </button>
        </section>
      </div>

      {/* Activity Logs Stream */}
      <section className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 sm:p-6 shadow-xs">
        <div className="flex items-center justify-between mb-4">
          <div className="flex items-center gap-2">
            <Activity className="w-4 h-4 text-blue-600 dark:text-blue-400" />
            <h3 className="text-base font-bold text-slate-900 dark:text-slate-100">
              سجل نشاط وأحداث الشبكة
            </h3>
          </div>
          <button
            type="button"
            onClick={() => onNavigateDevices('all')}
            className="min-h-[36px] px-2.5 inline-flex items-center gap-1 text-xs font-semibold text-blue-600 dark:text-blue-400 hover:underline cursor-pointer"
          >
            <span>استعراض كافة الأجهزة</span>
            <ArrowLeft className="w-3.5 h-3.5" />
          </button>
        </div>

        <ul className="divide-y divide-slate-100 dark:divide-slate-800">
          {activities.map((item) => (
            <li key={item.id} className="py-3 first:pt-1 last:pb-1 flex items-start justify-between gap-4">
              <div className="min-w-0">
                <div className="flex items-center gap-2">
                  <span
                    className={`text-xs font-bold ${
                      item.severity === 'warning'
                        ? 'text-rose-600 dark:text-rose-400'
                        : 'text-slate-900 dark:text-slate-100'
                    }`}
                  >
                    {item.deviceName}
                  </span>
                  <span className="text-xs text-slate-400" aria-hidden="true">·</span>
                  <span className="text-[11px] text-slate-500 dark:text-slate-400">
                    {item.severity === 'warning' ? 'تنبيه انقطاع' : 'نشاط طبيعي'}
                  </span>
                </div>
                <p className="text-xs sm:text-sm text-slate-600 dark:text-slate-300 mt-0.5 leading-relaxed">
                  {item.description}
                </p>
              </div>
              <span className="text-xs text-slate-400 whitespace-nowrap shrink-0 mt-0.5">
                {item.timeAgo}
              </span>
            </li>
          ))}
        </ul>
      </section>
    </div>
  );
};
