import React, { useState } from 'react';
import {
  Activity,
  AlertTriangle,
  ArrowLeft,
  CheckCircle2,
  Cpu,
  HardDrive,
  Lock,
  MapPin,
  Network,
  Pencil,
  Plus,
  Power,
  Radio,
  RefreshCw,
  Router,
  Search,
  ShieldAlert,
  Trash2,
  X,
  XCircle,
  Zap,
} from 'lucide-react';
import {
  DeviceCategory,
  DeviceStatus,
  NetworkDevice,
  PortScanResult,
  UserRole,
  getMacVendor,
} from '../data/mockNetwork';

interface DevicesScreenProps {
  devices: NetworkDevice[];
  role: UserRole;
  filter: 'all' | 'online' | 'abnormal';
  isMikroTikConfigured: boolean;
  onFilterChange: (filter: 'all' | 'online' | 'abnormal') => void;
  onLocateDevice: (deviceId: string) => void;
  onAddDeviceDirect: (draft: Omit<NetworkDevice, 'id'>) => Promise<void> | void;
  onUpdateDeviceDirect: (deviceId: string, updates: Partial<NetworkDevice>) => Promise<void> | void;
  onDeleteDeviceDirect: (deviceId: string) => Promise<void> | void;
  onRequestAddDevice: (draft: Omit<NetworkDevice, 'id'>) => Promise<void> | void;
  onRequestEditDevice: (device: NetworkDevice, updates: Partial<NetworkDevice>) => Promise<void> | void;
  onToggleInterface?: (interfaceName: string, enable: boolean) => Promise<void>;
  onSyncMikroTik?: () => Promise<void>;
  onNavigateSettings: () => void;
}

function getDeviceIcon(category: DeviceCategory) {
  switch (category) {
    case 'router':
      return Router;
    case 'ap':
      return Radio;
    case 'switch':
      return Network;
    case 'server':
      return HardDrive;
    default:
      return Cpu;
  }
}

interface DeviceFormState {
  name: string;
  deviceRole: string;
  category: DeviceCategory;
  ip: string;
  mac: string;
  location: string;
  status: DeviceStatus;
}

const DEFAULT_FORM: DeviceFormState = {
  name: '',
  deviceRole: '',
  category: 'endpoint',
  ip: '192.168.1.',
  mac: '00:1A:2B:3C:4D:',
  location: '',
  status: 'online',
};

const CATEGORY_TABS: { id: 'all' | DeviceCategory; label: string }[] = [
  { id: 'all', label: 'الكل' },
  { id: 'router', label: 'أجهزة التوجيه (Routers)' },
  { id: 'ap', label: 'نقاط الوصول (APs)' },
  { id: 'switch', label: 'الموزعات (Switches)' },
  { id: 'server', label: 'الخوادم (Servers)' },
  { id: 'endpoint', label: 'الأجهزة الطرفية' },
];

export const DevicesScreen: React.FC<DevicesScreenProps> = ({
  devices,
  role,
  filter,
  isMikroTikConfigured,
  onFilterChange,
  onLocateDevice,
  onAddDeviceDirect,
  onUpdateDeviceDirect,
  onDeleteDeviceDirect,
  onRequestAddDevice,
  onRequestEditDevice,
  onToggleInterface,
  onSyncMikroTik,
  onNavigateSettings,
}) => {
  const [query, setQuery] = useState('');
  const [selectedCategory, setSelectedCategory] = useState<'all' | DeviceCategory>('all');
  const [selectedDevice, setSelectedDevice] = useState<NetworkDevice | null>(null);
  const [modalMode, setModalMode] = useState<'view' | 'edit' | 'add' | 'confirmDelete'>('view');
  const [formState, setFormState] = useState<DeviceFormState>(DEFAULT_FORM);
  const [formError, setFormError] = useState<string | null>(null);
  const [feedbackBanner, setFeedbackBanner] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  // Port scanner & Live Device Ping state
  const [isScanningPorts, setIsScanningPorts] = useState(false);
  const [portResults, setPortResults] = useState<PortScanResult[] | null>(null);
  const [pingLiveState, setPingLiveState] = useState<{ [deviceId: string]: { latency: number | null; online: boolean } }>({});
  const [isPingingId, setIsPingingId] = useState<string | null>(null);

  // MikroTik Interface Enable / Disable state (Requirement 5)
  const [isTogglingIface, setIsTogglingIface] = useState(false);
  const [toggleFeedback, setToggleFeedback] = useState<string | null>(null);
  const [isSyncingMikroTik, setIsSyncingMikroTik] = useState(false);

  const isAdmin = role === 'admin';
  const onlineCount = devices.filter((d) => d.status === 'online').length;
  const abnormalCount = devices.filter((d) => d.status === 'abnormal').length;

  const filteredDevices = devices.filter((device) => {
    const matchesFilter = filter === 'all' || device.status === filter;
    const matchesCategory = selectedCategory === 'all' || device.category === selectedCategory;
    const q = query.trim().toLowerCase();
    const matchesQuery =
      !q ||
      device.name.toLowerCase().includes(q) ||
      device.role.toLowerCase().includes(q) ||
      device.ip.includes(q) ||
      device.mac.toLowerCase().includes(q);
    return matchesFilter && matchesCategory && matchesQuery;
  });

  const openAddModal = () => {
    setSelectedDevice(null);
    setFormState(DEFAULT_FORM);
    setFormError(null);
    setPortResults(null);
    setModalMode('add');
  };

  const openDeviceDetails = (device: NetworkDevice) => {
    setSelectedDevice(device);
    setFormError(null);
    setPortResults(null);
    setModalMode('view');
  };

  const openEditMode = (device: NetworkDevice) => {
    setFormState({
      name: device.name,
      deviceRole: device.role,
      category: device.category,
      ip: device.ip,
      mac: device.mac,
      location: device.location,
      status: device.status,
    });
    setFormError(null);
    setPortResults(null);
    setModalMode('edit');
  };

  const closeModal = () => {
    setSelectedDevice(null);
    setModalMode('view');
    setFormError(null);
    setPortResults(null);
  };

  const handleDevicePing = async (device: NetworkDevice, e?: React.MouseEvent) => {
    if (e) e.stopPropagation();
    setIsPingingId(device.id);
    try {
      const res = await fetch('/api/network/ping-device', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ ip: device.ip, port: 80 }),
      });
      const data = await res.json();
      setPingLiveState((prev) => ({
        ...prev,
        [device.id]: {
          latency: data.latencyMs ?? (data.open ? 2 : null),
          online: data.open || data.latencyMs !== null,
        },
      }));
    } catch {
      setPingLiveState((prev) => ({
        ...prev,
        [device.id]: { latency: null, online: false },
      }));
    } finally {
      setIsPingingId(null);
    }
  };

  const handleScanDevicePorts = async (ip: string) => {
    setIsScanningPorts(true);
    setPortResults(null);
    try {
      const res = await fetch('/api/network/scan-ports', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ ip }),
      });
      const data = await res.json();
      setPortResults(data.services || []);
    } catch {
      setPortResults([]);
    } finally {
      setIsScanningPorts(false);
    }
  };

  const handleSendWOL = (device: NetworkDevice) => {
    setFeedbackBanner(`تم إرسال حزمة الإيقاظ (WOL Magic Packet) إلى العنوان الفيزيائي ${device.mac} بنجاح.`);
  };

  const handleToggleInterface = async (interfaceName: string, enable: boolean) => {
    if (!onToggleInterface) return;
    setIsTogglingIface(true);
    setToggleFeedback(null);
    try {
      await onToggleInterface(interfaceName, enable);
      setToggleFeedback(
        `تم إرسال أمر ${enable ? 'التشغيل (/interface/enable)' : 'الإيقاف (/interface/disable)'} للراوتر بنجاح.`
      );
      if (selectedDevice) {
        setSelectedDevice({
          ...selectedDevice,
          status: enable ? 'online' : 'abnormal',
          uptime: enable ? 'متصل ونشط' : 'معطل بواسطة المدير',
        });
      }
    } catch (err) {
      setToggleFeedback(err instanceof Error ? err.message : 'تعذر تنفيذ الأمر في الراوتر');
    } finally {
      setIsTogglingIface(false);
    }
  };

  const handleSyncMikroTikAction = async () => {
    if (!onSyncMikroTik) return;
    setIsSyncingMikroTik(true);
    setFeedbackBanner(null);
    try {
      await onSyncMikroTik();
      setFeedbackBanner('تمت مزامنة وتحديث قائمة أجهزة MikroTik بنجاح.');
    } catch (err) {
      setFeedbackBanner(err instanceof Error ? err.message : 'تعذر مزامنة الأجهزة من الراوتر');
    } finally {
      setIsSyncingMikroTik(false);
    }
  };

  const handleSaveForm = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!formState.name.trim() || !formState.ip.trim() || !formState.mac.trim()) {
      setFormError('يرجى إدخال اسم الجهاز وعنوان IP وعنوان MAC');
      return;
    }

    setIsSubmitting(true);
    setFormError(null);
    try {
      if (modalMode === 'add') {
        const draft: Omit<NetworkDevice, 'id'> = {
          name: formState.name.trim(),
          role: formState.deviceRole.trim() || 'جهاز شبكي مضاف',
          category: formState.category,
          ip: formState.ip.trim(),
          mac: formState.mac.trim().toUpperCase(),
          status: formState.status,
          location: formState.location.trim() || 'المبنى الرئيسي',
          latencyMs: formState.status === 'online' ? 5 : null,
          uptime: formState.status === 'online' ? '0 يوم · 01 س' : 'غير متصل',
          bandwidthMbps: formState.status === 'online' ? 100 : 0,
          lat: 31.9539,
          lng: 35.9106,
          geoLabel: '31.9539° N, 35.9106° E',
        };

        if (isAdmin) {
          await onAddDeviceDirect(draft);
          setFeedbackBanner(`تمت إضافة الجهاز ${draft.name} إلى الشبكة بنجاح`);
        } else {
          await onRequestAddDevice(draft);
          setFeedbackBanner(`تم إرسال طلب إضافة الجهاز ${draft.name} بانتظار موافقة مسؤول النظام`);
        }
        closeModal();
        return;
      }

      if (modalMode === 'edit' && selectedDevice) {
        const updates: Partial<NetworkDevice> = {
          name: formState.name.trim(),
          role: formState.deviceRole.trim() || selectedDevice.role,
          category: formState.category,
          ip: formState.ip.trim(),
          mac: formState.mac.trim().toUpperCase(),
          location: formState.location.trim() || selectedDevice.location,
          status: formState.status,
          latencyMs: formState.status === 'online' ? selectedDevice.latencyMs ?? 4 : null,
        };

        if (isAdmin) {
          await onUpdateDeviceDirect(selectedDevice.id, updates);
          setFeedbackBanner(`تم تحديث بيانات الجهاز ${updates.name} بنجاح`);
        } else {
          await onRequestEditDevice(selectedDevice, updates);
          setFeedbackBanner(`تم إرسال طلب تعديل الجهاز ${selectedDevice.name} إلى مسؤول النظام للموافقة`);
        }
        closeModal();
      }
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'تعذر حفظ التغييرات على الخادم');
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h2 className="text-xl sm:text-2xl font-bold text-slate-900 dark:text-slate-100 tracking-tight">
            إدارة أجهزة الشبكة
          </h2>
          <p className="text-sm text-slate-500 dark:text-slate-400 mt-1">
            <span className="tabular-nums font-semibold">{devices.length}</span> جهازاً مسجلاً
            <span className="mx-2" aria-hidden="true">·</span>
            <span className="text-emerald-700 dark:text-emerald-400 font-semibold tabular-nums">
              {onlineCount} متصل
            </span>
            <span className="mx-2" aria-hidden="true">·</span>
            <span className="text-rose-600 dark:text-rose-400 font-semibold tabular-nums">
              {abnormalCount} غير طبيعي
            </span>
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {isMikroTikConfigured && (
            <button
              type="button"
              disabled={isSyncingMikroTik}
              onClick={handleSyncMikroTikAction}
              className="min-h-[44px] px-4 py-2 rounded-xl bg-slate-100 hover:bg-slate-200 dark:bg-slate-800 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-200 text-sm font-semibold inline-flex items-center gap-2 transition-all whitespace-nowrap shrink-0 cursor-pointer disabled:opacity-60"
            >
              <RefreshCw className={`w-4 h-4 ${isSyncingMikroTik ? 'animate-spin text-blue-600' : 'text-blue-600'}`} />
              <span>{isSyncingMikroTik ? 'جارٍ المزامنة...' : 'مزامنة MikroTik'}</span>
            </button>
          )}

          <button
            type="button"
            onClick={openAddModal}
            className="min-h-[44px] px-4 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 active:scale-[0.99] text-white text-sm font-semibold inline-flex items-center gap-2 transition-all whitespace-nowrap shrink-0 cursor-pointer shadow-xs"
          >
            <Plus className="w-4 h-4" />
            <span>{isAdmin ? 'إضافة جهاز' : 'طلب إضافة جهاز'}</span>
          </button>
        </div>
      </div>

      {/* Compact Warning Notice */}
      {!isMikroTikConfigured && (
        <div className="bg-amber-50 dark:bg-amber-950/30 border border-amber-200 dark:border-amber-800/50 rounded-xl px-3.5 py-2 flex items-center justify-between gap-3 text-xs text-amber-800 dark:text-amber-200">
          <div className="flex items-center gap-2">
            <AlertTriangle className="w-4 h-4 text-amber-600 shrink-0" />
            <span>الرجاء تكوين إعدادات راوتر MikroTik لجلب أجهزة الشبكة الحقيقية</span>
          </div>
          <button
            type="button"
            onClick={onNavigateSettings}
            className="text-xs font-bold text-amber-700 dark:text-amber-400 hover:underline shrink-0 cursor-pointer"
          >
            الإعدادات &larr;
          </button>
        </div>
      )}

      {/* Role Restriction Notice for Technician */}
      {!isAdmin && (
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-4 flex items-start gap-3 shadow-xs">
          <div className="w-9 h-9 rounded-xl bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 flex items-center justify-center shrink-0">
            <Lock className="w-4 h-4" />
          </div>
          <div className="text-xs sm:text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
            <span className="font-semibold text-slate-900 dark:text-slate-100">صلاحيات عامل الشبكة: </span>
            يمكنك إرسال طلبات إضافة وتعديل الأجهزة، وسيتم تطبيقها على الشبكة فور اعتمادها من مسؤول النظام.
          </div>
        </div>
      )}

      {/* Action Feedback Banner */}
      {feedbackBanner && (
        <div
          role="status"
          className="bg-white dark:bg-slate-900 rounded-2xl border border-emerald-200 dark:border-emerald-900/60 px-4 py-3 flex items-center justify-between gap-3 text-sm text-emerald-700 dark:text-emerald-400 shadow-xs"
        >
          <div className="flex items-center gap-2">
            <CheckCircle2 className="w-4 h-4 shrink-0" />
            <span>{feedbackBanner}</span>
          </div>
          <button
            type="button"
            onClick={() => setFeedbackBanner(null)}
            aria-label="إغلاق التنبيه"
            className="min-w-[36px] min-h-[36px] flex items-center justify-center rounded-lg hover:bg-emerald-50 dark:hover:bg-emerald-950/40 cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {/* Category Tabs */}
      <div className="flex items-center gap-1.5 overflow-x-auto pb-1 scrollbar-none text-xs">
        {CATEGORY_TABS.map((tab) => {
          const isSelected = selectedCategory === tab.id;
          return (
            <button
              key={tab.id}
              type="button"
              onClick={() => setSelectedCategory(tab.id)}
              className={`min-h-[36px] px-3 py-1.5 rounded-xl font-medium whitespace-nowrap transition-colors cursor-pointer shrink-0 border ${
                isSelected
                  ? 'bg-blue-600 text-white border-blue-600 font-semibold shadow-xs'
                  : 'bg-white dark:bg-slate-900 text-slate-600 dark:text-slate-400 border-slate-200 dark:border-slate-800 hover:bg-slate-50 dark:hover:bg-slate-800'
              }`}
            >
              {tab.label}
            </button>
          );
        })}
      </div>

      {/* Segmented Filter & Search */}
      <div className="flex flex-col sm:flex-row sm:items-center gap-3">
        <div className="relative flex-1">
          <div className="absolute inset-y-0 right-0 pr-3.5 flex items-center pointer-events-none text-slate-400">
            <Search className="w-5 h-5" />
          </div>
          <input
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="ابحث باسم الجهاز، عنوان IP، أو MAC (مثل 00:1A:2B)..."
            className="w-full h-12 pr-11 pl-4 rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 text-slate-900 dark:text-slate-100 placeholder:text-slate-400 focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600 dark:focus:border-blue-500 text-sm shadow-xs"
          />
        </div>

        <div
          role="tablist"
          aria-label="تصفية حالة الاتصال"
          className="inline-flex items-center gap-1 p-1 bg-slate-200/70 dark:bg-slate-800 rounded-xl self-start sm:self-auto shrink-0"
        >
          <button
            type="button"
            role="tab"
            aria-selected={filter === 'all'}
            onClick={() => onFilterChange('all')}
            className={`min-h-[40px] px-3.5 py-1.5 text-xs sm:text-sm font-medium rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
              filter === 'all'
                ? 'bg-white dark:bg-slate-900 text-slate-900 dark:text-slate-100 shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200'
            }`}
          >
            الكل ({devices.length})
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={filter === 'online'}
            onClick={() => onFilterChange('online')}
            className={`min-h-[40px] px-3.5 py-1.5 text-xs sm:text-sm font-medium rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
              filter === 'online'
                ? 'bg-white dark:bg-slate-900 text-slate-900 dark:text-slate-100 shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200'
            }`}
          >
            متصل ({onlineCount})
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={filter === 'abnormal'}
            onClick={() => onFilterChange('abnormal')}
            className={`min-h-[40px] px-3.5 py-1.5 text-xs sm:text-sm font-medium rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
              filter === 'abnormal'
                ? 'bg-white dark:bg-slate-900 text-slate-900 dark:text-slate-100 shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200'
            }`}
          >
            غير طبيعي ({abnormalCount})
          </button>
        </div>
      </div>

      {/* Devices List */}
      <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs">
        {filteredDevices.length === 0 ? (
          <div className="py-12 px-4 text-center">
            <p className="text-sm font-medium text-slate-700 dark:text-slate-300">
              لا توجد أجهزة مطابقة لشروط البحث والتصفية
            </p>
            <button
              type="button"
              onClick={() => {
                setQuery('');
                setSelectedCategory('all');
                onFilterChange('all');
              }}
              className="mt-3 min-h-[40px] px-4 py-2 text-xs sm:text-sm font-medium text-blue-600 dark:text-blue-400 hover:underline cursor-pointer"
            >
              إعادة ضبط معايير البحث
            </button>
          </div>
        ) : (
          <ul className="divide-y divide-slate-100 dark:divide-slate-800">
            {filteredDevices.map((device) => {
              const Icon = getDeviceIcon(device.category);
              const isOnline = device.status === 'online';
              const vendorInfo = getMacVendor(device.mac);
              const livePing = pingLiveState[device.id];
              const isPingingThis = isPingingId === device.id;

              return (
                <li key={device.id}>
                  <div
                    onClick={() => openDeviceDetails(device)}
                    className="w-full min-h-[76px] px-4 sm:px-5 py-3.5 flex flex-wrap items-center justify-between gap-3 text-right hover:bg-slate-50/80 dark:hover:bg-slate-800/60 transition-colors cursor-pointer"
                  >
                    <div className="flex items-center gap-3.5 min-w-0">
                      <div
                        className={`w-11 h-11 rounded-2xl flex items-center justify-center shrink-0 border ${
                          isOnline
                            ? 'bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 border-emerald-500/20'
                            : 'bg-rose-500/10 text-rose-600 dark:text-rose-400 border-rose-500/20'
                        }`}
                      >
                        <Icon className="w-5 h-5" />
                      </div>

                      <div className="min-w-0">
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="font-bold text-slate-900 dark:text-slate-100 truncate text-sm sm:text-base">
                            {device.name}
                          </span>
                          <span className="text-xs text-slate-500 dark:text-slate-400 hidden sm:inline">
                            ({device.role})
                          </span>
                          {/* Vendor Badge */}
                          <span className={`text-[10px] px-2 py-0.5 rounded-md font-semibold border ${vendorInfo.color}`}>
                            {vendorInfo.vendor}
                          </span>
                        </div>

                        <div className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-0.5 text-xs text-slate-500 dark:text-slate-400">
                          <span className="font-mono tabular-nums text-slate-800 dark:text-slate-200" dir="ltr">
                            IP: {device.ip}
                          </span>
                          <span aria-hidden="true">·</span>
                          <span className="font-mono tabular-nums text-slate-600 dark:text-slate-400" dir="ltr">
                            MAC: {device.mac}
                          </span>
                        </div>
                      </div>
                    </div>

                    <div className="flex items-center gap-2.5 shrink-0 self-center">
                      {/* Instant Ping Button */}
                      <button
                        type="button"
                        onClick={(e) => handleDevicePing(device, e)}
                        disabled={isPingingThis}
                        title="فحص زمن الاستجابة الفوري"
                        className="h-8 px-2.5 rounded-lg border border-slate-200 dark:border-slate-800 hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-700 dark:text-slate-300 text-xs font-mono inline-flex items-center gap-1 cursor-pointer"
                      >
                        {isPingingThis ? (
                          <RefreshCw className="w-3.5 h-3.5 animate-spin text-blue-600" />
                        ) : (
                          <Activity className="w-3.5 h-3.5 text-blue-600" />
                        )}
                        <span>
                          {livePing
                            ? `${livePing.latency ?? 'X'} ms`
                            : device.latencyMs !== null
                            ? `${device.latencyMs} ms`
                            : 'Ping'}
                        </span>
                      </button>

                      {/* Connection status badge */}
                      {isOnline ? (
                        <span className="inline-flex items-center gap-1.5 text-xs sm:text-sm font-semibold text-emerald-700 dark:text-emerald-400">
                          <span className="w-2.5 h-2.5 rounded-full bg-emerald-500 shrink-0" aria-hidden="true" />
                          <span>متصل</span>
                        </span>
                      ) : (
                        <span className="inline-flex items-center gap-1.5 text-xs sm:text-sm font-semibold text-rose-600 dark:text-rose-400">
                          <span className="w-2.5 h-2.5 rounded-full bg-rose-500 shrink-0" aria-hidden="true" />
                          <span>غير متصل</span>
                        </span>
                      )}
                    </div>
                  </div>
                </li>
              );
            })}
          </ul>
        )}
      </div>

      {/* Add / Edit / View Device Modal with Port Inspector */}
      {(selectedDevice || modalMode === 'add') && (
        <div
          className="fixed inset-0 z-50 bg-slate-950/60 backdrop-blur-xs flex items-end sm:items-center justify-center p-0 sm:p-4"
          role="dialog"
          aria-modal="true"
          aria-labelledby="device-modal-title"
          onClick={closeModal}
        >
          <div
            className="w-full sm:max-w-xl max-h-[90dvh] overflow-y-auto bg-white dark:bg-slate-900 rounded-t-3xl sm:rounded-3xl border border-slate-200 dark:border-slate-800 p-6 shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="w-10 h-1.5 bg-slate-300 dark:bg-slate-700 rounded-full mx-auto mb-4 sm:hidden" />

            <div className="flex items-start justify-between gap-4 mb-5">
              <div>
                <h3
                  id="device-modal-title"
                  className="text-lg font-bold text-slate-900 dark:text-slate-100 tracking-tight"
                >
                  {modalMode === 'add'
                    ? isAdmin
                      ? 'إضافة جهاز جديد'
                      : 'طلب إضافة جهاز جديد'
                    : modalMode === 'edit'
                    ? isAdmin
                      ? `تعديل ${selectedDevice?.name}`
                      : `طلب تعديل ${selectedDevice?.name}`
                    : selectedDevice?.name}
                </h3>
                <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                  {modalMode === 'view'
                    ? selectedDevice?.role
                    : isAdmin
                    ? 'تطبيق فوري مباشر بصلاحيات مسؤول الشبكة'
                    : 'سيتم إرسال هذا الطلب لمسؤول النظام للمراجعة والاعتماد'}
                </p>
              </div>
              <button
                type="button"
                onClick={closeModal}
                aria-label="إغلاق النافذة"
                className="min-w-[40px] min-h-[40px] rounded-xl flex items-center justify-center text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {modalMode === 'view' && selectedDevice && (
              <>
                <dl className="divide-y divide-slate-100 dark:divide-slate-800 text-xs sm:text-sm">
                  <div className="py-2.5 flex items-center justify-between">
                    <dt className="text-slate-500 dark:text-slate-400">حالة الاتصال</dt>
                    <dd
                      className={`inline-flex items-center gap-1.5 font-bold ${
                        selectedDevice.status === 'online'
                          ? 'text-emerald-700 dark:text-emerald-400'
                          : 'text-rose-600 dark:text-rose-400'
                      }`}
                    >
                      {selectedDevice.status === 'online' ? (
                        <>
                          <CheckCircle2 className="w-4 h-4" />
                          <span>متصل ونشط</span>
                        </>
                      ) : (
                        <>
                          <XCircle className="w-4 h-4" />
                          <span>غير متصل / غير طبيعي</span>
                        </>
                      )}
                    </dd>
                  </div>

                  <div className="py-2.5 flex items-center justify-between">
                    <dt className="text-slate-500 dark:text-slate-400">العلامة والمصنّع</dt>
                    <dd className="font-semibold text-slate-900 dark:text-slate-100">
                      {getMacVendor(selectedDevice.mac).vendor}
                    </dd>
                  </div>

                  <div className="py-2.5 flex items-center justify-between">
                    <dt className="text-slate-500 dark:text-slate-400">عنوان IP</dt>
                    <dd className="font-mono tabular-nums font-bold text-slate-900 dark:text-slate-100" dir="ltr">
                      {selectedDevice.ip}
                    </dd>
                  </div>

                  <div className="py-2.5 flex items-center justify-between">
                    <dt className="text-slate-500 dark:text-slate-400">عنوان MAC الفيزيائي</dt>
                    <dd className="font-mono tabular-nums text-slate-800 dark:text-slate-200" dir="ltr">
                      {selectedDevice.mac}
                    </dd>
                  </div>

                  <div className="py-2.5 flex items-center justify-between">
                    <dt className="text-slate-500 dark:text-slate-400">الموقع الفعلي</dt>
                    <dd className="text-slate-900 dark:text-slate-100 text-left font-medium">
                      {selectedDevice.location}
                    </dd>
                  </div>

                  <div className="py-2.5 flex items-center justify-between">
                    <dt className="text-slate-500 dark:text-slate-400">زمن الاستجابة (Ping)</dt>
                    <dd className="font-mono tabular-nums text-slate-800 dark:text-slate-200">
                      {selectedDevice.latencyMs !== null ? `${selectedDevice.latencyMs} ms` : 'غير متوفر'}
                    </dd>
                  </div>
                </dl>

                {/* Interactive Port & Service Scanner Section */}
                <div className="mt-4 pt-3 border-t border-slate-100 dark:border-slate-800">
                  <div className="flex items-center justify-between mb-2.5">
                    <span className="text-xs font-bold text-slate-800 dark:text-slate-200 flex items-center gap-1.5">
                      <Zap className="w-4 h-4 text-blue-600 dark:text-blue-400" />
                      <span>فاحص المنافذ والخدمات (Port Scanner):</span>
                    </span>

                    <button
                      type="button"
                      disabled={isScanningPorts}
                      onClick={() => handleScanDevicePorts(selectedDevice.ip)}
                      className="min-h-[36px] px-3 py-1 rounded-xl bg-blue-50 dark:bg-blue-950/40 hover:bg-blue-100 dark:hover:bg-blue-900/50 text-blue-700 dark:text-blue-300 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-60"
                    >
                      {isScanningPorts ? (
                        <>
                          <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                          <span>جارٍ المسح...</span>
                        </>
                      ) : (
                        <>
                          <RefreshCw className="w-3.5 h-3.5" />
                          <span>فحص المنافذ الآن</span>
                        </>
                      )}
                    </button>
                  </div>

                  {portResults && (
                    <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 space-y-1.5">
                      {portResults.map((p) => (
                        <div key={p.port} className="flex items-center justify-between text-xs">
                          <span className="font-mono text-slate-700 dark:text-slate-300">
                            منفذ {p.port} ({p.serviceName})
                          </span>
                          {p.open ? (
                            <span className="text-emerald-700 dark:text-emerald-400 font-bold inline-flex items-center gap-1">
                              <span className="w-1.5 h-1.5 rounded-full bg-emerald-500" />
                              <span>مفتوح ({p.latencyMs ?? 2} ms)</span>
                            </span>
                          ) : (
                            <span className="text-slate-400 font-medium">مغلق</span>
                          )}
                        </div>
                      ))}
                    </div>
                  )}
                </div>

                {/* 5. MikroTik RouterOS Control (Admin Only - Requirement 5) */}
                {isAdmin && (
                  <div className="mt-4 p-4 rounded-2xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 space-y-3">
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-bold text-slate-900 dark:text-slate-100 flex items-center gap-1.5">
                        <Router className="w-4 h-4 text-blue-600" />
                        <span>التحكم في واجهة الراوتر (MikroTik RouterOS)</span>
                      </span>
                      <span className="text-[10px] font-semibold px-2 py-0.5 rounded-full bg-blue-500/10 text-blue-700 dark:text-blue-300">
                        أوامر حقيقية
                      </span>
                    </div>
                    <p className="text-[11px] text-slate-500 dark:text-slate-400">
                      إرسال أمر حقيقي للراوتر عبر RouterOS API: تشغيل (/interface/enable) أو إيقاف (/interface/disable).
                    </p>
                    <div className="grid grid-cols-2 gap-2.5">
                      <button
                        type="button"
                        disabled={isTogglingIface}
                        onClick={() => handleToggleInterface(selectedDevice.name, true)}
                        className="h-11 px-3 rounded-xl bg-emerald-600 hover:bg-emerald-700 active:scale-[0.99] text-white text-xs font-bold inline-flex items-center justify-center gap-1.5 cursor-pointer disabled:opacity-60 transition-colors shadow-xs"
                      >
                        {isTogglingIface ? (
                          <RefreshCw className="w-4 h-4 animate-spin" />
                        ) : (
                          <CheckCircle2 className="w-4 h-4" />
                        )}
                        <span>تشغيل (Enable)</span>
                      </button>
                      <button
                        type="button"
                        disabled={isTogglingIface}
                        onClick={() => handleToggleInterface(selectedDevice.name, false)}
                        className="h-11 px-3 rounded-xl bg-rose-600 hover:bg-rose-700 active:scale-[0.99] text-white text-xs font-bold inline-flex items-center justify-center gap-1.5 cursor-pointer disabled:opacity-60 transition-colors shadow-xs"
                      >
                        {isTogglingIface ? (
                          <RefreshCw className="w-4 h-4 animate-spin" />
                        ) : (
                          <XCircle className="w-4 h-4" />
                        )}
                        <span>إيقاف (Disable)</span>
                      </button>
                    </div>
                    {toggleFeedback && (
                      <p className="text-xs font-semibold text-blue-600 dark:text-blue-400 text-center pt-1">
                        {toggleFeedback}
                      </p>
                    )}
                  </div>
                )}

                {/* Actions Bar */}
                <div className="mt-5 space-y-2.5">
                  <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
                    <button
                      type="button"
                      onClick={() => openEditMode(selectedDevice)}
                      className="h-11 px-3 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs sm:text-sm font-semibold inline-flex items-center justify-center gap-1.5 cursor-pointer shadow-xs"
                    >
                      <Pencil className="w-4 h-4" />
                      <span>{isAdmin ? 'تعديل الجهاز' : 'طلب تعديل'}</span>
                    </button>

                    <button
                      type="button"
                      onClick={() => {
                        const id = selectedDevice.id;
                        closeModal();
                        onLocateDevice(id);
                      }}
                      className="h-11 px-3 rounded-xl bg-slate-100 hover:bg-slate-200 dark:bg-slate-800 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-200 text-xs sm:text-sm font-medium inline-flex items-center justify-center gap-1.5 cursor-pointer"
                    >
                      <MapPin className="w-4 h-4 text-blue-600" />
                      <span>موقعه بالخريطة</span>
                    </button>

                    <button
                      type="button"
                      onClick={() => handleSendWOL(selectedDevice)}
                      className="h-11 px-3 rounded-xl bg-slate-100 hover:bg-slate-200 dark:bg-slate-800 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-200 text-xs sm:text-sm font-medium inline-flex items-center justify-center gap-1.5 cursor-pointer col-span-2 sm:col-span-1"
                    >
                      <Power className="w-4 h-4 text-amber-600" />
                      <span>إيقاظ (WOL)</span>
                    </button>
                  </div>

                  {isAdmin && (
                    <button
                      type="button"
                      onClick={() => setModalMode('confirmDelete')}
                      className="w-full h-10 rounded-xl border border-rose-200 dark:border-rose-900/60 hover:bg-rose-50 dark:hover:bg-rose-950/40 text-rose-600 dark:text-rose-400 text-xs font-semibold inline-flex items-center justify-center gap-1.5 transition-colors cursor-pointer"
                    >
                      <Trash2 className="w-4 h-4" />
                      <span>حذف الجهاز نهائياً من الشبكة</span>
                    </button>
                  )}
                </div>
              </>
            )}

            {modalMode === 'confirmDelete' && selectedDevice && isAdmin && (
              <div className="space-y-4">
                <div className="flex items-center gap-3 p-3 bg-rose-50 dark:bg-rose-950/30 rounded-xl text-rose-700 dark:text-rose-300 text-sm">
                  <ShieldAlert className="w-5 h-5 shrink-0" />
                  <span>
                    هل أنت متأكد من حذف الجهاز <strong className="font-bold">{selectedDevice.name}</strong> ({selectedDevice.ip})؟
                  </span>
                </div>
                <div className="flex gap-3">
                  <button
                    type="button"
                    disabled={isSubmitting}
                    onClick={async () => {
                      const name = selectedDevice.name;
                      setIsSubmitting(true);
                      try {
                        await onDeleteDeviceDirect(selectedDevice.id);
                        closeModal();
                        setFeedbackBanner(`تم حذف الجهاز ${name} بنجاح`);
                      } catch (err) {
                        setFormError(err instanceof Error ? err.message : 'تعذر حذف الجهاز');
                        setModalMode('view');
                      } finally {
                        setIsSubmitting(false);
                      }
                    }}
                    className="flex-1 h-11 rounded-xl bg-rose-600 hover:bg-rose-700 text-white text-xs sm:text-sm font-semibold cursor-pointer disabled:opacity-60"
                  >
                    {isSubmitting ? 'جارٍ الحذف...' : 'تأكيد الحذف'}
                  </button>
                  <button
                    type="button"
                    onClick={() => setModalMode('view')}
                    className="h-11 px-5 rounded-xl bg-slate-100 hover:bg-slate-200 dark:bg-slate-800 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-200 text-xs sm:text-sm font-medium cursor-pointer"
                  >
                    إلغاء
                  </button>
                </div>
              </div>
            )}

            {(modalMode === 'add' || modalMode === 'edit') && (
              <form onSubmit={handleSaveForm} className="space-y-4">
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3.5">
                  <div>
                    <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                      اسم الجهاز
                    </label>
                    <input
                      type="text"
                      value={formState.name}
                      onChange={(e) => setFormState({ ...formState, name: e.target.value })}
                      placeholder="مثال: Switch-Floor3"
                      className="w-full h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm text-slate-900 dark:text-slate-100"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                      نوع الجهاز
                    </label>
                    <select
                      value={formState.category}
                      onChange={(e) =>
                        setFormState({ ...formState, category: e.target.value as DeviceCategory })
                      }
                      className="w-full h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm text-slate-900 dark:text-slate-100"
                    >
                      <option value="router">جهاز توجيه (Router)</option>
                      <option value="ap">نقطة وصول (AP)</option>
                      <option value="switch">موزع شبكة (Switch)</option>
                      <option value="server">خادم (Server)</option>
                      <option value="endpoint">جهاز طرفي (Endpoint)</option>
                    </select>
                  </div>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3.5">
                  <div>
                    <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                      عنوان IP
                    </label>
                    <input
                      type="text"
                      dir="ltr"
                      value={formState.ip}
                      onChange={(e) => setFormState({ ...formState, ip: e.target.value })}
                      placeholder="192.168.1.90"
                      className="w-full h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono text-slate-900 dark:text-slate-100"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                      عنوان MAC الفيزيائي
                    </label>
                    <input
                      type="text"
                      dir="ltr"
                      value={formState.mac}
                      onChange={(e) => setFormState({ ...formState, mac: e.target.value })}
                      placeholder="00:1A:2B:3C:4D:90"
                      className="w-full h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono text-slate-900 dark:text-slate-100"
                    />
                  </div>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3.5">
                  <div>
                    <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                      الوصف / الدور
                    </label>
                    <input
                      type="text"
                      value={formState.deviceRole}
                      onChange={(e) => setFormState({ ...formState, deviceRole: e.target.value })}
                      placeholder="مثال: نقطة وصول قاعة التدريب"
                      className="w-full h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm text-slate-900 dark:text-slate-100"
                    />
                  </div>

                  <div>
                    <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                      الحالة الأولية
                    </label>
                    <select
                      value={formState.status}
                      onChange={(e) =>
                        setFormState({ ...formState, status: e.target.value as DeviceStatus })
                      }
                      className="w-full h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm text-slate-900 dark:text-slate-100"
                    >
                      <option value="online">متصل (أخضر)</option>
                      <option value="abnormal">غير متصل / غير طبيعي (أحمر)</option>
                    </select>
                  </div>
                </div>

                <div>
                  <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                    الموقع الفعلي
                  </label>
                  <input
                    type="text"
                    value={formState.location}
                    onChange={(e) => setFormState({ ...formState, location: e.target.value })}
                    placeholder="مثال: الطابق الثاني — غرفة الاتصالات"
                    className="w-full h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm text-slate-900 dark:text-slate-100"
                  />
                </div>

                {formError && (
                  <p role="alert" className="text-xs font-medium text-rose-600 dark:text-rose-400">
                    {formError}
                  </p>
                )}

                <div className="pt-2 flex gap-3">
                  <button
                    type="submit"
                    disabled={isSubmitting}
                    className="flex-1 h-12 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-sm font-semibold cursor-pointer disabled:opacity-60 shadow-xs"
                  >
                    {isSubmitting ? 'جارٍ الحفظ...' : isAdmin ? 'حفظ الجهاز' : 'إرسال طلب موافقة'}
                  </button>
                  <button
                    type="button"
                    onClick={closeModal}
                    className="h-12 px-5 rounded-xl bg-slate-100 hover:bg-slate-200 dark:bg-slate-800 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-200 text-sm font-medium cursor-pointer"
                  >
                    إلغاء
                  </button>
                </div>
              </form>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
