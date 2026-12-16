import React, { useEffect, useRef, useState } from 'react';
import {
  Bell,
  Check,
  CheckCircle2,
  ClipboardList,
  Cpu,
  Download,
  Eye,
  EyeOff,
  Globe,
  KeyRound,
  Lock,
  LogOut,
  Moon,
  Network,
  RefreshCw,
  Router,
  Server,
  Shield,
  ShieldCheck,
  Sun,
  Upload,
  User,
  Wifi,
  Wrench,
  X,
  XCircle,
  Zap,
} from 'lucide-react';
import {
  ApprovalRequest,
  MikroTikConfig,
  NetworkSettings,
  UserRole,
} from '../data/mockNetwork';
import {
  checkLicenseStatus,
  activateLicense,
  resetLicense,
  LicenseStatus,
} from '../utils/licenseManager';

interface SettingsScreenProps {
  username: string;
  role: UserRole;
  isDark: boolean;
  networkSettings: NetworkSettings;
  approvalRequests: ApprovalRequest[];
  mikrotikConfig: MikroTikConfig;
  onSaveMikroTikConfig: (cfg: MikroTikConfig) => Promise<void>;
  onSyncMikroTik: () => Promise<void>;
  onToggleDark: () => void;
  onLogout: () => void;
  onUpdateNetworkSettingsDirect: (updates: Partial<NetworkSettings>) => Promise<void>;
  onRequestNetworkSettingsChange: (updates: Partial<NetworkSettings>) => Promise<void>;
  onApproveRequest: (requestId: string) => Promise<void>;
  onRejectRequest: (requestId: string) => Promise<void>;
  onReloadState?: () => Promise<void>;
}

const DNS_PRESETS = [
  { name: 'Cloudflare', ip: '1.1.1.1', desc: 'أسرع استجابة وأمان عالي وتشفير DoH', tag: 'موصى به' },
  { name: 'Google DNS', ip: '8.8.8.8', desc: 'استقرار عالمي وموثوقية عالية', tag: 'شائع' },
  { name: 'AdGuard DNS', ip: '94.140.14.14', desc: 'حظر الإعلانات والبرمجيات الخبيثة', tag: 'حماية' },
  { name: 'Quad9', ip: '9.9.9.9', desc: 'حماية الخصوصية ومكافحة التصيد', tag: 'أمان' },
];

export const SettingsScreen: React.FC<SettingsScreenProps> = ({
  username,
  role,
  isDark,
  networkSettings,
  approvalRequests,
  mikrotikConfig,
  onSaveMikroTikConfig,
  onSyncMikroTik,
  onToggleDark,
  onLogout,
  onUpdateNetworkSettingsDirect,
  onRequestNetworkSettingsChange,
  onApproveRequest,
  onRejectRequest,
  onReloadState,
}) => {
  const isAdmin = role === 'admin';
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  // MikroTik Connection Settings Form State
  const [routerIp, setRouterIp] = useState(mikrotikConfig.routerIp || '192.168.88.1');
  const [routerPort, setRouterPort] = useState(String(mikrotikConfig.port || 8728));
  const [routerUsername, setRouterUsername] = useState(mikrotikConfig.username || 'admin');
  const [routerPassword, setRouterPassword] = useState(mikrotikConfig.password || '');
  const [showRouterPass, setShowRouterPass] = useState(false);
  const [isTestingConn, setIsTestingConn] = useState(false);
  const [testResult, setTestResult] = useState<{ success: boolean; message: string } | null>(null);
  const [isSavingRouter, setIsSavingRouter] = useState(false);
  const [saveRouterFeedback, setSaveRouterFeedback] = useState<string | null>(null);

  // Network form state
  const [networkForm, setNetworkForm] = useState<NetworkSettings>(networkSettings);
  const [networkFeedback, setNetworkFeedback] = useState<string | null>(null);
  const [networkError, setNetworkError] = useState<string | null>(null);
  const [isSavingNetwork, setIsSavingNetwork] = useState(false);

  // Preferences
  const [alertsEnabled, setAlertsEnabled] = useState(true);
  const [autoScanInterval, setAutoScanInterval] = useState<'off' | '15s' | '30s' | '60s'>('30s');

  // Password change state
  const [targetAccount, setTargetAccount] = useState<'admin' | 'tech01'>(username === 'admin' ? 'admin' : 'tech01');
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showCurrentPass, setShowCurrentPass] = useState(false);
  const [showNewPass, setShowNewPass] = useState(false);
  const [passFeedback, setPassFeedback] = useState<string | null>(null);
  const [passError, setPassError] = useState<string | null>(null);
  const [isChangingPass, setIsChangingPass] = useState(false);

  // Backup & Restore state
  const [backupFeedback, setBackupFeedback] = useState<string | null>(null);
  const [backupError, setBackupError] = useState<string | null>(null);
  const [isRestoring, setIsRestoring] = useState(false);

  // License Management state
  const [licStatus, setLicStatus] = useState<LicenseStatus>(() => checkLicenseStatus());
  const [licPhone, setLicPhone] = useState(licStatus.licensedPhone || '');
  const [licCode, setLicCode] = useState('');
  const [licMsg, setLicMsg] = useState<{ text: string; success: boolean } | null>(null);

  const handleLicActivate = (e: React.FormEvent) => {
    e.preventDefault();
    const res = activateLicense(licPhone, licCode);
    setLicMsg({ text: res.message, success: res.success });
    if (res.success) {
      setLicStatus(checkLicenseStatus());
    }
  };

  const handleLicReset = () => {
    resetLicense();
    setLicStatus(checkLicenseStatus());
    setLicMsg({ text: 'تمت إعادة ضبط الترخيص إلى الفترة التجريبية', success: false });
  };

  useEffect(() => {
    setNetworkForm(networkSettings);
  }, [networkSettings]);

  useEffect(() => {
    if (mikrotikConfig.routerIp) setRouterIp(mikrotikConfig.routerIp);
    if (mikrotikConfig.port) setRouterPort(String(mikrotikConfig.port));
    if (mikrotikConfig.username) setRouterUsername(mikrotikConfig.username);
  }, [mikrotikConfig]);

  // Handle MikroTik Test Connection
  const handleTestMikroTikConnection = async () => {
    if (!routerIp.trim() || !routerUsername.trim()) {
      setTestResult({
        success: false,
        message: 'يرجى إدخال عنوان IP الراوتر واسم المستخدم أولاً.',
      });
      return;
    }
    setIsTestingConn(true);
    setTestResult(null);

    try {
      const res = await fetch('/api/mikrotik/test', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          routerIp: routerIp.trim(),
          port: Number(routerPort) || 8728,
          username: routerUsername.trim(),
          password: routerPassword,
        }),
      });
      const data = await res.json();
      if (res.ok && data.success) {
        setTestResult({
          success: true,
          message: data.message || 'تم الاتصال براوتر MikroTik بنجاح عبر منفذ RouterOS API!',
        });
      } else {
        setTestResult({
          success: false,
          message: data.error || 'فشل الاتصال براوتر MikroTik. تحقق من العنوان وصلاحيات API.',
        });
      }
    } catch (err) {
      setTestResult({
        success: false,
        message: err instanceof Error ? err.message : 'تعذر الاتصال بالخادم لاختبار الراوتر.',
      });
    } finally {
      setIsTestingConn(false);
    }
  };

  // Handle Save MikroTik Connection
  const handleSaveMikroTikSettings = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!routerIp.trim() || !routerUsername.trim()) {
      setTestResult({
        success: false,
        message: 'يرجى ملء حقلي IP واسم المستخدم لحفظ إعدادات الراوتر.',
      });
      return;
    }

    setIsSavingRouter(true);
    setSaveRouterFeedback(null);
    try {
      const newConfig: MikroTikConfig = {
        routerIp: routerIp.trim(),
        port: Number(routerPort) || 8728,
        username: routerUsername.trim(),
        password: routerPassword,
        configured: true,
        lastConnected: new Date().toISOString(),
      };

      // Save locally (localStorage on web / SharedPreferences equivalent)
      localStorage.setItem('mikrotik_config', JSON.stringify(newConfig));

      // Save on backend & sync
      await onSaveMikroTikConfig(newConfig);
      await onSyncMikroTik();

      setSaveRouterFeedback('تم حفظ إعدادات الراوتر محلياً وتحديث بيانات الأجهزة الحقيقية بنجاح!');
    } catch (err) {
      setTestResult({
        success: false,
        message: err instanceof Error ? err.message : 'تعذر حفظ إعدادات الراوتر.',
      });
    } finally {
      setIsSavingRouter(false);
    }
  };

  const handleSaveNetworkSettings = async (e: React.FormEvent) => {
    e.preventDefault();
    setIsSavingNetwork(true);
    setNetworkFeedback(null);
    setNetworkError(null);
    try {
      if (isAdmin) {
        await onUpdateNetworkSettingsDirect(networkForm);
        setNetworkFeedback('تم حفظ إعدادات الشبكة على الخادم وتطبيقها بنجاح');
      } else {
        await onRequestNetworkSettingsChange(networkForm);
        setNetworkFeedback('تم إرسال طلب تعديل إعدادات الشبكة لمسؤول النظام بانتظار الموافقة');
      }
    } catch (err) {
      setNetworkError(err instanceof Error ? err.message : 'تعذر حفظ إعدادات الشبكة');
    } finally {
      setIsSavingNetwork(false);
    }
  };

  const handleApplyDnsPreset = (dnsIp: string) => {
    setNetworkForm((prev) => ({ ...prev, dnsPrimary: dnsIp }));
    setNetworkFeedback(`تم اختيار خادم DNS (${dnsIp}). اضغط "حفظ إعدادات الشبكة" لتثبيتها.`);
  };

  const handleChangePassword = async (e: React.FormEvent) => {
    e.preventDefault();
    setPassFeedback(null);
    setPassError(null);

    if (newPassword.length < 4) {
      setPassError('كلمة المرور الجديدة يجب ألا تقل عن 4 خانات');
      return;
    }
    if (newPassword !== confirmPassword) {
      setPassError('كلمة المرور الجديدة غير متطابقة مع تأكيد كلمة المرور');
      return;
    }

    setIsChangingPass(true);
    try {
      const res = await fetch('/api/auth/change-password', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'x-user-role': role,
        },
        body: JSON.stringify({
          targetUsername: targetAccount,
          currentPassword: currentPassword || undefined,
          newPassword,
        }),
      });

      const data = await res.json();
      if (!res.ok) {
        throw new Error(data.error || 'تعذر تغيير كلمة المرور');
      }

      setPassFeedback(data.message || 'تم تحديث كلمة المرور بنجاح');
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
    } catch (err) {
      setPassError(err instanceof Error ? err.message : 'تعذر تغيير كلمة المرور');
    } finally {
      setIsChangingPass(false);
    }
  };

  const handleExportBackup = async () => {
    try {
      setBackupFeedback(null);
      setBackupError(null);
      const res = await fetch('/api/network/backup/export', {
        headers: { 'x-user-role': role },
      });
      if (!res.ok) {
        const err = await res.json().catch(() => ({}));
        throw new Error(err.error || 'تعذر تصدير النسخة الاحتياطية');
      }
      const data = await res.json();
      const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `shabakati-backup-${new Date().toISOString().slice(0, 10)}.json`;
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      URL.revokeObjectURL(url);
      setBackupFeedback('تم تصدير ملف النسخة الاحتياطية بنجاح إلى جهازك');
    } catch (err) {
      setBackupError(err instanceof Error ? err.message : 'فشل تصدير النسخة الاحتياطية');
    }
  };

  const handleFileRestore = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;

    setIsRestoring(true);
    setBackupFeedback(null);
    setBackupError(null);

    try {
      const text = await file.text();
      const backupData = JSON.parse(text);

      const res = await fetch('/api/network/backup/restore', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'x-user-role': role,
        },
        body: JSON.stringify(backupData),
      });

      const result = await res.json();
      if (!res.ok) {
        throw new Error(result.error || 'تعذر استعادة النسخة الاحتياطية');
      }

      setBackupFeedback('تم استعادة النسخة الاحتياطية بنجاح وتحديث كافة الأجهزة والإعدادات');
      if (onReloadState) {
        await onReloadState();
      }
    } catch (err) {
      setBackupError(err instanceof Error ? err.message : 'الملف غير صالح أو تعذر الاستعادة');
    } finally {
      setIsRestoring(false);
      if (fileInputRef.current) fileInputRef.current.value = '';
    }
  };

  const pendingRequests = approvalRequests.filter((r) => r.status === 'pending');

  return (
    <div className="space-y-6 max-w-3xl">
      <div>
        <h2 className="text-xl sm:text-2xl font-bold text-slate-900 dark:text-slate-100 tracking-tight">
          الإعدادات وإدارة الشبكة
        </h2>
        <p className="text-sm text-slate-500 dark:text-slate-400 mt-1">
          إعدادات راوتر MikroTik، كلمات المرور، وتهيئة الشبكة الحقيقية
        </p>
      </div>

      {/* 1. SECTION: إعدادات الاتصال بالشبكة (MikroTik RouterOS) */}
      <section className="bg-white dark:bg-slate-900 rounded-2xl border-2 border-blue-500/40 dark:border-blue-600/40 p-5 sm:p-6 shadow-md">
        <div className="flex flex-wrap items-center justify-between gap-3 mb-4">
          <div className="flex items-center gap-3">
            <div className="w-11 h-11 rounded-2xl bg-blue-600/10 dark:bg-blue-500/15 text-blue-600 dark:text-blue-400 flex items-center justify-center shrink-0">
              <Router className="w-6 h-6" />
            </div>
            <div>
              <h3 className="text-base sm:text-lg font-bold text-slate-900 dark:text-slate-100 flex items-center gap-2">
                <span>إعدادات الاتصال بالشبكة (MikroTik RouterOS)</span>
                {mikrotikConfig.configured ? (
                  <span className="text-[11px] font-semibold px-2 py-0.5 rounded-full bg-emerald-500/10 text-emerald-700 dark:text-emerald-400 border border-emerald-500/20">
                    تم التكوين
                  </span>
                ) : (
                  <span className="text-[11px] font-semibold px-2 py-0.5 rounded-full bg-amber-500/10 text-amber-700 dark:text-amber-400 border border-amber-500/20">
                    غير مهيأ
                  </span>
                )}
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                الاتصال المباشر براوتر MikroTik لجلب الأجهزة الحقيقية عبر RouterOS API
              </p>
            </div>
          </div>
        </div>

        <form onSubmit={handleSaveMikroTikSettings} className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            {/* Router IP */}
            <div>
              <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1.5 flex items-center gap-1.5">
                <Network className="w-4 h-4 text-blue-600" />
                <span>عنوان IP الراوتر</span>
              </label>
              <input
                type="text"
                dir="ltr"
                value={routerIp}
                onChange={(e) => setRouterIp(e.target.value)}
                placeholder="192.168.88.1"
                className="w-full h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono text-slate-900 dark:text-slate-100 focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600"
              />
              <p className="text-[11px] text-slate-400 mt-1">الافتراضي: 192.168.88.1</p>
            </div>

            {/* Port */}
            <div>
              <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1.5 flex items-center gap-1.5">
                <Server className="w-4 h-4 text-blue-600" />
                <span>المنفذ (Port)</span>
              </label>
              <input
                type="number"
                dir="ltr"
                value={routerPort}
                onChange={(e) => setRouterPort(e.target.value)}
                placeholder="8728"
                className="w-full h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono text-slate-900 dark:text-slate-100 focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600"
              />
              <p className="text-[11px] text-slate-400 mt-1">منفذ RouterOS API الافتراضي: 8728</p>
            </div>

            {/* Username */}
            <div>
              <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1.5 flex items-center gap-1.5">
                <User className="w-4 h-4 text-blue-600" />
                <span>اسم المستخدم (Username)</span>
              </label>
              <input
                type="text"
                dir="ltr"
                value={routerUsername}
                onChange={(e) => setRouterUsername(e.target.value)}
                placeholder="admin"
                className="w-full h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono text-slate-900 dark:text-slate-100 focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600"
              />
            </div>

            {/* Password */}
            <div>
              <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1.5 flex items-center gap-1.5">
                <Lock className="w-4 h-4 text-blue-600" />
                <span>كلمة المرور (Password)</span>
              </label>
              <div className="relative">
                <input
                  type={showRouterPass ? 'text' : 'password'}
                  dir="ltr"
                  value={routerPassword}
                  onChange={(e) => setRouterPassword(e.target.value)}
                  placeholder="كلمة مرور الراوتر"
                  className="w-full h-11 pr-3.5 pl-11 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono text-slate-900 dark:text-slate-100 focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600"
                />
                <button
                  type="button"
                  onClick={() => setShowRouterPass((v) => !v)}
                  className="absolute inset-y-0 left-0 px-3 flex items-center text-slate-400 hover:text-slate-600 dark:hover:text-slate-200"
                >
                  {showRouterPass ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                </button>
              </div>
            </div>
          </div>

          {/* Action Buttons: Test Connection & Save */}
          <div className="flex flex-wrap items-center gap-3 pt-2">
            <button
              type="button"
              disabled={isTestingConn}
              onClick={handleTestMikroTikConnection}
              className="min-h-[44px] px-4 py-2 rounded-xl bg-slate-100 hover:bg-slate-200 dark:bg-slate-800 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-200 text-xs sm:text-sm font-semibold inline-flex items-center gap-2 cursor-pointer transition-colors disabled:opacity-60"
            >
              {isTestingConn ? (
                <>
                  <RefreshCw className="w-4 h-4 animate-spin text-blue-600" />
                  <span>جارٍ اختبار الاتصال...</span>
                </>
              ) : (
                <>
                  <Zap className="w-4 h-4 text-amber-600" />
                  <span>اختبار الاتصال (Test Connection)</span>
                </>
              )}
            </button>

            <button
              type="submit"
              disabled={isSavingRouter || !isAdmin}
              className="min-h-[44px] px-5 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs sm:text-sm font-semibold inline-flex items-center gap-2 cursor-pointer transition-colors disabled:opacity-60 shadow-xs"
            >
              {isSavingRouter ? (
                <>
                  <RefreshCw className="w-4 h-4 animate-spin" />
                  <span>جارٍ الحفظ وجلب الأجهزة...</span>
                </>
              ) : (
                <>
                  <Check className="w-4 h-4" />
                  <span>{isAdmin ? 'حفظ الإعدادات (Save Settings)' : 'حفظ الإعدادات (مقصور على المدير)'}</span>
                </>
              )}
            </button>
          </div>

          {/* Test Connection Banner */}
          {testResult && (
            <div
              role="status"
              className={`p-3.5 rounded-xl border flex items-start gap-2.5 text-xs sm:text-sm ${
                testResult.success
                  ? 'bg-emerald-50 dark:bg-emerald-950/40 border-emerald-200 dark:border-emerald-800 text-emerald-800 dark:text-emerald-300'
                  : 'bg-rose-50 dark:bg-rose-950/40 border-rose-200 dark:border-rose-800 text-rose-800 dark:text-rose-300'
              }`}
            >
              {testResult.success ? (
                <CheckCircle2 className="w-5 h-5 shrink-0 text-emerald-600" />
              ) : (
                <XCircle className="w-5 h-5 shrink-0 text-rose-600" />
              )}
              <span>{testResult.message}</span>
            </div>
          )}

          {/* Save Feedback Banner */}
          {saveRouterFeedback && (
            <p role="status" className="text-xs sm:text-sm font-medium text-emerald-700 dark:text-emerald-400 flex items-center gap-1.5">
              <CheckCircle2 className="w-4 h-4 shrink-0" />
              <span>{saveRouterFeedback}</span>
            </p>
          )}
        </form>
      </section>

      {/* Account & Role Card */}
      <section className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-4 sm:p-5 flex items-center justify-between gap-4 shadow-xs">
        <div className="flex items-center gap-3.5">
          <div className="w-12 h-12 rounded-2xl bg-blue-600/10 dark:bg-blue-500/15 text-blue-600 dark:text-blue-400 flex items-center justify-center shrink-0">
            <User className="w-6 h-6" />
          </div>
          <div>
            <p className="font-bold text-base text-slate-900 dark:text-slate-100">
              {username}
            </p>
            <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5 flex items-center gap-1.5">
              {isAdmin ? (
                <>
                  <Shield className="w-3.5 h-3.5 text-blue-600 dark:text-blue-400 shrink-0" />
                  <span className="font-semibold text-blue-700 dark:text-blue-400">مسؤول الشبكة (Admin)</span>
                  <span>· صلاحيات تعديل وتحكم كاملة</span>
                </>
              ) : (
                <>
                  <Wrench className="w-3.5 h-3.5 text-slate-500 shrink-0" />
                  <span className="font-semibold text-slate-700 dark:text-slate-300">عامل الشبكة (Technician)</span>
                  <span>· طلبات التعديل تتطلب موافقة</span>
                </>
              )}
            </p>
          </div>
        </div>
      </section>

      {/* License & Protection System (نظام الحماية والترخيص) */}
      <section className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 sm:p-6 shadow-xs space-y-4">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-indigo-500/10 text-indigo-600 dark:text-indigo-400 flex items-center justify-center shrink-0">
              <ShieldCheck className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-base font-bold text-slate-900 dark:text-slate-100">
                نظام الحماية والترخيص
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                حالة ترخيص النسخة، معرّف الجهاز، وتنشيط التطبيق
              </p>
            </div>
          </div>

          {licStatus.isLicensed ? (
            <span className="px-2.5 py-1 rounded-full text-xs font-bold bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 border border-emerald-500/20">
              نسخة مرخصة ومفعلة ✅
            </span>
          ) : licStatus.isTrialActive ? (
            <span className="px-2.5 py-1 rounded-full text-xs font-bold bg-amber-500/10 text-amber-600 dark:text-amber-400 border border-amber-500/20">
              فترة تجريبية: متبقي {licStatus.remainingDays} يوم ⏳
            </span>
          ) : (
            <span className="px-2.5 py-1 rounded-full text-xs font-bold bg-rose-500/10 text-rose-600 dark:text-rose-400 border border-rose-500/20">
              منتهية الصلاحية ❌
            </span>
          )}
        </div>

        <div className="bg-slate-50 dark:bg-slate-950/40 rounded-xl p-3 text-xs space-y-1">
          <div className="flex items-center justify-between text-slate-600 dark:text-slate-400">
            <span>معرّف الجهاز (Hardware ID):</span>
            <span className="font-mono font-bold text-slate-800 dark:text-slate-200">{licStatus.deviceId}</span>
          </div>
          {licStatus.isLicensed && licStatus.licensedPhone && (
            <div className="flex items-center justify-between text-slate-600 dark:text-slate-400">
              <span>رقم الهاتف المرخص:</span>
              <span className="font-mono font-bold text-blue-600 dark:text-blue-400">{licStatus.licensedPhone}</span>
            </div>
          )}
        </div>

        {isAdmin && (
          <form onSubmit={handleLicActivate} className="pt-2 border-t border-slate-100 dark:border-slate-800 space-y-3">
            <span className="text-xs font-semibold text-slate-700 dark:text-slate-300 block">
              {licStatus.isLicensed ? 'تحديث كود التفعيل أو رقم الهاتف:' : 'إدخال كود التفعيل لتنشيط التطبيق:'}
            </span>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <label className="block text-[11px] text-slate-500 mb-1">رقم الهاتف</label>
                <input
                  type="tel"
                  dir="ltr"
                  value={licPhone}
                  onChange={(e) => setLicPhone(e.target.value.replace(/\D/g, ''))}
                  placeholder="مثال: 771180895"
                  className="w-full h-10 px-3 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-xs font-mono"
                />
              </div>

              <div>
                <label className="block text-[11px] text-slate-500 mb-1">كود التنشيط</label>
                <input
                  type="text"
                  dir="ltr"
                  value={licCode}
                  onChange={(e) => setLicCode(e.target.value.trim())}
                  placeholder="أدخل الكود الحسابي"
                  className="w-full h-10 px-3 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-xs font-mono"
                />
              </div>
            </div>

            {licMsg && (
              <p className={`text-xs font-bold ${licMsg.success ? 'text-emerald-600' : 'text-rose-600'}`}>
                {licMsg.text}
              </p>
            )}

            <div className="flex gap-2">
              <button
                type="submit"
                disabled={!licPhone || !licCode}
                className="px-4 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 disabled:opacity-50 text-white text-xs font-bold cursor-pointer"
              >
                تفعيل الترخيص
              </button>
              {licStatus.isLicensed && (
                <button
                  type="button"
                  onClick={handleLicReset}
                  className="px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 text-xs font-semibold hover:bg-slate-50 dark:hover:bg-slate-800 cursor-pointer"
                >
                  إلغاء التفعيل
                </button>
              )}
            </div>
          </form>
        )}
      </section>

      {/* Change Password Card */}
      <section className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 sm:p-6 shadow-xs">
        <div className="flex items-center gap-2.5 mb-4">
          <div className="w-9 h-9 rounded-xl bg-amber-500/10 text-amber-600 dark:text-amber-400 flex items-center justify-center shrink-0">
            <KeyRound className="w-5 h-5" />
          </div>
          <div>
            <h3 className="text-base font-bold text-slate-900 dark:text-slate-100">
              تغيير كلمة المرور الخاصة بالتطبيق
            </h3>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              {isAdmin
                ? 'تغيير كلمة مرور حساب المدير، أو تعيين كلمة مرور جديدة لحساب عامل الشبكة'
                : 'تغيير كلمة المرور الخاصة بحسابك'}
            </p>
          </div>
        </div>

        <form onSubmit={handleChangePassword} className="space-y-4">
          {isAdmin && (
            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                الحساب المستهدف للتغيير
              </label>
              <div className="grid grid-cols-2 gap-2 max-w-sm">
                <button
                  type="button"
                  onClick={() => setTargetAccount('admin')}
                  className={`h-10 px-3 rounded-xl text-xs font-semibold border transition-colors cursor-pointer ${
                    targetAccount === 'admin'
                      ? 'bg-blue-50 dark:bg-blue-950/40 border-blue-600 text-blue-700 dark:text-blue-300'
                      : 'border-slate-200 dark:border-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800'
                  }`}
                >
                  حساب المدير (admin)
                </button>
                <button
                  type="button"
                  onClick={() => setTargetAccount('tech01')}
                  className={`h-10 px-3 rounded-xl text-xs font-semibold border transition-colors cursor-pointer ${
                    targetAccount === 'tech01'
                      ? 'bg-blue-50 dark:bg-blue-950/40 border-blue-600 text-blue-700 dark:text-blue-300'
                      : 'border-slate-200 dark:border-slate-800 text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800'
                  }`}
                >
                  حساب العامل (tech01)
                </button>
              </div>
            </div>
          )}

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3.5">
            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                كلمة المرور الحالية
              </label>
              <div className="relative">
                <input
                  type={showCurrentPass ? 'text' : 'password'}
                  dir="ltr"
                  value={currentPassword}
                  onChange={(e) => setCurrentPassword(e.target.value)}
                  placeholder="الحالية"
                  className="w-full h-11 pr-3 pl-10 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono text-slate-900 dark:text-slate-100"
                />
                <button
                  type="button"
                  onClick={() => setShowCurrentPass((v) => !v)}
                  className="absolute inset-y-0 left-0 px-2.5 flex items-center text-slate-400 hover:text-slate-600 dark:hover:text-slate-200"
                >
                  {showCurrentPass ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                </button>
              </div>
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                كلمة المرور الجديدة
              </label>
              <div className="relative">
                <input
                  type={showNewPass ? 'text' : 'password'}
                  dir="ltr"
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  placeholder="الجديدة"
                  className="w-full h-11 pr-3 pl-10 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono text-slate-900 dark:text-slate-100"
                />
                <button
                  type="button"
                  onClick={() => setShowNewPass((v) => !v)}
                  className="absolute inset-y-0 left-0 px-2.5 flex items-center text-slate-400 hover:text-slate-600 dark:hover:text-slate-200"
                >
                  {showNewPass ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                </button>
              </div>
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                تأكيد كلمة المرور
              </label>
              <input
                type={showNewPass ? 'text' : 'password'}
                dir="ltr"
                value={confirmPassword}
                onChange={(e) => setConfirmPassword(e.target.value)}
                placeholder="تأكيد الجديدة"
                className="w-full h-11 px-3 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono text-slate-900 dark:text-slate-100"
              />
            </div>
          </div>

          <div className="flex items-center justify-between pt-2">
            <button
              type="submit"
              disabled={isChangingPass}
              className="h-11 px-5 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs sm:text-sm font-semibold transition-colors cursor-pointer disabled:opacity-60 inline-flex items-center gap-2"
            >
              {isChangingPass ? (
                <>
                  <RefreshCw className="w-4 h-4 animate-spin" />
                  <span>جارٍ التحديث...</span>
                </>
              ) : (
                <>
                  <KeyRound className="w-4 h-4" />
                  <span>تحديث كلمة المرور</span>
                </>
              )}
            </button>
          </div>

          {passFeedback && (
            <p role="status" className="text-xs sm:text-sm font-medium text-emerald-700 dark:text-emerald-400 flex items-center gap-1.5">
              <CheckCircle2 className="w-4 h-4 shrink-0" />
              <span>{passFeedback}</span>
            </p>
          )}

          {passError && (
            <p role="alert" className="text-xs sm:text-sm font-medium text-rose-600 dark:text-rose-400">
              {passError}
            </p>
          )}
        </form>
      </section>

      {/* Network Configuration Section */}
      <section className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 sm:p-6 shadow-xs">
        <div className="flex items-center justify-between gap-3 mb-4">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-blue-600/10 dark:bg-blue-500/15 text-blue-600 dark:text-blue-400 flex items-center justify-center shrink-0">
              <Network className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-base font-bold text-slate-900 dark:text-slate-100">
                إعدادات الشبكة المحلية (LAN)
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                {isAdmin
                  ? 'تعديل وحفظ إعدادات البوابة وDNS محلياً'
                  : 'التعديلات لا تُطبق إلا بعد موافقة مسؤول النظام'}
              </p>
            </div>
          </div>
        </div>

        <form onSubmit={handleSaveNetworkSettings} className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                اسم الشبكة (SSID / LAN)
              </label>
              <input
                type="text"
                value={networkForm.networkName}
                onChange={(e) => setNetworkForm({ ...networkForm, networkName: e.target.value })}
                className="w-full h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm text-slate-900 dark:text-slate-100"
              />
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                عنوان البوابة (Gateway IP)
              </label>
              <input
                type="text"
                dir="ltr"
                value={networkForm.gatewayIp}
                onChange={(e) => setNetworkForm({ ...networkForm, gatewayIp: e.target.value })}
                className="w-full h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono text-slate-900 dark:text-slate-100"
              />
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                قناع الشبكة (Subnet Mask)
              </label>
              <input
                type="text"
                dir="ltr"
                value={networkForm.subnetMask}
                onChange={(e) => setNetworkForm({ ...networkForm, subnetMask: e.target.value })}
                className="w-full h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono text-slate-900 dark:text-slate-100"
              />
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                خادم DNS الرئيسي
              </label>
              <input
                type="text"
                dir="ltr"
                value={networkForm.dnsPrimary}
                onChange={(e) => setNetworkForm({ ...networkForm, dnsPrimary: e.target.value })}
                className="w-full h-11 px-3.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono text-slate-900 dark:text-slate-100"
              />
            </div>
          </div>

          {/* Quick DNS Presets Switcher */}
          <div className="pt-2">
            <span className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-2 flex items-center gap-1.5">
              <Globe className="w-4 h-4 text-blue-600 dark:text-blue-400" />
              <span>خوادم DNS السريعة الجاهزة:</span>
            </span>
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
              {DNS_PRESETS.map((p) => {
                const isSelected = networkForm.dnsPrimary === p.ip;
                return (
                  <button
                    key={p.ip}
                    type="button"
                    onClick={() => handleApplyDnsPreset(p.ip)}
                    className={`p-2.5 rounded-xl border text-right transition-all cursor-pointer ${
                      isSelected
                        ? 'border-blue-600 bg-blue-50/70 dark:bg-blue-950/40 text-blue-900 dark:text-blue-200'
                        : 'border-slate-200 dark:border-slate-800 bg-slate-50/50 dark:bg-slate-950/50 hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-700 dark:text-slate-300'
                    }`}
                  >
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-bold">{p.name}</span>
                      <span className="text-[10px] px-1.5 py-0.5 rounded bg-blue-600/10 text-blue-700 dark:text-blue-300 font-medium">
                        {p.tag}
                      </span>
                    </div>
                    <p className="text-xs font-mono tabular-nums mt-1" dir="ltr">
                      {p.ip}
                    </p>
                  </button>
                );
              })}
            </div>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-4 pt-3 border-t border-slate-100 dark:border-slate-800">
            <button
              type="submit"
              disabled={isSavingNetwork}
              className="min-h-[44px] px-5 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-sm font-semibold transition-colors cursor-pointer disabled:opacity-60"
            >
              {isSavingNetwork
                ? 'جارٍ الحفظ...'
                : isAdmin
                ? 'حفظ إعدادات الشبكة'
                : 'إرسال طلب تعديل للموافقة'}
            </button>
          </div>

          {networkFeedback && (
            <p role="status" className="text-xs sm:text-sm font-medium text-emerald-700 dark:text-emerald-400 flex items-center gap-1.5">
              <CheckCircle2 className="w-4 h-4 shrink-0" />
              <span>{networkFeedback}</span>
            </p>
          )}

          {networkError && (
            <p role="alert" className="text-xs sm:text-sm font-medium text-rose-600 dark:text-rose-400">
              {networkError}
            </p>
          )}
        </form>
      </section>

      {/* Backup & Restore (Admin Only) */}
      {isAdmin && (
        <section className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 sm:p-6 shadow-xs">
          <div className="flex items-center gap-2.5 mb-3">
            <div className="w-9 h-9 rounded-xl bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 flex items-center justify-center shrink-0">
              <Download className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-base font-bold text-slate-900 dark:text-slate-100">
                النسخ الاحتياطي واستعادة التكوين
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                تصدير واستيراد تكوين الراوتر والأجهزة بملف JSON
              </p>
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 pt-2">
            <button
              type="button"
              onClick={handleExportBackup}
              className="min-h-[44px] px-4 py-2.5 rounded-xl border border-slate-200 dark:border-slate-800 hover:bg-slate-50 dark:hover:bg-slate-800 text-slate-800 dark:text-slate-200 text-xs sm:text-sm font-semibold inline-flex items-center justify-center gap-2 cursor-pointer transition-colors"
            >
              <Download className="w-4 h-4 text-emerald-600" />
              <span>تصدير نسخة احتياطية (JSON)</span>
            </button>

            <div>
              <input
                ref={fileInputRef}
                type="file"
                accept=".json,application/json"
                onChange={handleFileRestore}
                className="hidden"
                id="restore-file-input"
              />
              <label
                htmlFor="restore-file-input"
                className={`min-h-[44px] px-4 py-2.5 rounded-xl border border-slate-200 dark:border-slate-800 hover:bg-slate-50 dark:hover:bg-slate-800 text-slate-800 dark:text-slate-200 text-xs sm:text-sm font-semibold inline-flex items-center justify-center gap-2 cursor-pointer transition-colors w-full ${
                  isRestoring ? 'opacity-50 pointer-events-none' : ''
                }`}
              >
                <Upload className="w-4 h-4 text-blue-600" />
                <span>{isRestoring ? 'جارٍ الاستعادة...' : 'استيراد واستعادة نسخة'}</span>
              </label>
            </div>
          </div>

          {backupFeedback && (
            <p role="status" className="mt-3 text-xs sm:text-sm font-medium text-emerald-700 dark:text-emerald-400 flex items-center gap-1.5">
              <CheckCircle2 className="w-4 h-4 shrink-0" />
              <span>{backupFeedback}</span>
            </p>
          )}

          {backupError && (
            <p role="alert" className="mt-3 text-xs sm:text-sm font-medium text-rose-600 dark:text-rose-400">
              {backupError}
            </p>
          )}
        </section>
      )}

      {/* App Preferences & Controls */}
      <section className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 divide-y divide-slate-100 dark:divide-slate-800 shadow-xs">
        <div className="p-4 sm:p-5 flex items-center justify-between gap-4">
          <div className="flex items-center gap-3.5">
            <div className="w-10 h-10 rounded-xl bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 flex items-center justify-center shrink-0">
              {isDark ? <Moon className="w-5 h-5" /> : <Sun className="w-5 h-5" />}
            </div>
            <div>
              <p className="text-sm font-semibold text-slate-900 dark:text-slate-100">
                المظهر الداكن (Dark Mode)
              </p>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                التبديل بين وضع الإضاءة الفاتح والداكن
              </p>
            </div>
          </div>
          <button
            type="button"
            role="switch"
            aria-checked={isDark}
            aria-label="تفعيل المظهر الداكن"
            onClick={onToggleDark}
            className={`relative inline-flex h-7 w-12 shrink-0 items-center rounded-full transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600 ${
              isDark ? 'bg-blue-600' : 'bg-slate-300 dark:bg-slate-700'
            }`}
          >
            <span
              className={`inline-block h-5 w-5 transform rounded-full bg-white shadow-xs transition-transform ${
                isDark ? '-translate-x-6' : '-translate-x-1'
              }`}
            />
          </button>
        </div>

        <div className="p-4 sm:p-5 flex items-center justify-between gap-4">
          <div className="flex items-center gap-3.5">
            <div className="w-10 h-10 rounded-xl bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 flex items-center justify-center shrink-0">
              <Bell className="w-5 h-5" />
            </div>
            <div>
              <p className="text-sm font-semibold text-slate-900 dark:text-slate-100">
                تنبيهات انقطاع أجهزة الراوتر
              </p>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                إشعار فوري عند انقطاع الاتصال بأي واجهة أو عميل
              </p>
            </div>
          </div>
          <button
            type="button"
            role="switch"
            aria-checked={alertsEnabled}
            aria-label="تفعيل تنبيهات الأجهزة"
            onClick={() => setAlertsEnabled((v) => !v)}
            className={`relative inline-flex h-7 w-12 shrink-0 items-center rounded-full transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600 ${
              alertsEnabled ? 'bg-blue-600' : 'bg-slate-300 dark:bg-slate-700'
            }`}
          >
            <span
              className={`inline-block h-5 w-5 transform rounded-full bg-white shadow-xs transition-transform ${
                alertsEnabled ? '-translate-x-6' : '-translate-x-1'
              }`}
            />
          </button>
        </div>
      </section>

      {/* Logout */}
      <button
        type="button"
        onClick={onLogout}
        className="w-full h-12 rounded-xl bg-white dark:bg-slate-900 border border-rose-200 dark:border-rose-900/60 hover:bg-rose-50 dark:hover:bg-rose-950/40 text-rose-600 dark:text-rose-400 font-semibold text-sm inline-flex items-center justify-center gap-2 transition-colors cursor-pointer"
      >
        <LogOut className="w-4 h-4" />
        <span>تسجيل الخروج (تبديل الحساب)</span>
      </button>
    </div>
  );
};
