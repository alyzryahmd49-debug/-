import React, { useState } from 'react';
import {
  Key,
  ShieldAlert,
  Phone,
  Copy,
  Check,
  Lock,
  CheckCircle2,
  AlertCircle,
  Sparkles,
} from 'lucide-react';
import {
  getDeviceId,
  activateLicense,
} from '../utils/licenseManager';

interface ActivationScreenProps {
  onActivatedSuccessfully: () => void;
}

export const ActivationScreen: React.FC<ActivationScreenProps> = ({
  onActivatedSuccessfully,
}) => {
  const [phoneNumber, setPhoneNumber] = useState('');
  const [activationCode, setActivationCode] = useState('');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [successMsg, setSuccessMsg] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);

  const deviceId = getDeviceId();

  const handleCopyDeviceId = () => {
    navigator.clipboard.writeText(deviceId);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };

  const handleActivate = (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    setIsSubmitting(true);

    setTimeout(() => {
      const res = activateLicense(phoneNumber, activationCode);
      if (res.success) {
        setSuccessMsg('تم تفعيل الترخيص بنجاح! جاري فتح التطبيق...');
        setTimeout(() => {
          onActivatedSuccessfully();
        }, 800);
      } else {
        setErrorMsg(res.message);
      }
      setIsSubmitting(false);
    }, 400);
  };

  return (
    <div className="min-h-screen bg-slate-50 dark:bg-slate-950 flex flex-col items-center justify-center p-4">
      <div className="max-w-md w-full space-y-6">
        {/* Header Icon & Title */}
        <div className="text-center space-y-2">
          <div className="w-16 h-16 rounded-2xl bg-gradient-to-br from-blue-600 to-indigo-600 text-white flex items-center justify-center mx-auto shadow-md">
            <Key className="w-8 h-8" />
          </div>

          <h1 className="text-xl sm:text-2xl font-bold text-slate-900 dark:text-slate-100">
            نظام حماية وتنشيط تطبيق شبكتي
          </h1>

          <p className="text-xs sm:text-sm text-slate-600 dark:text-slate-400 leading-relaxed max-w-sm mx-auto">
            انتهت الفترة التجريبية (3 أيام) لتطبيق شبكتي. للاستمرار في الاستخدام يرجى إدخال رقم هاتفك وكود التنشيط الخاص بك.
          </p>
        </div>

        {/* Activation Form Card */}
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 sm:p-6 shadow-sm space-y-4">
          {/* Hardware Device ID */}
          <div className="bg-slate-50 dark:bg-slate-950/60 rounded-xl p-3 border border-slate-100 dark:border-slate-800 flex items-center justify-between gap-2">
            <div>
              <span className="block text-[10px] text-slate-500 dark:text-slate-400">
                معرف هذا الهاتف (Hardware ID):
              </span>
              <span className="font-mono text-xs font-bold text-blue-600 dark:text-blue-400">
                {deviceId}
              </span>
            </div>

            <button
              type="button"
              onClick={handleCopyDeviceId}
              className="p-1.5 rounded-lg hover:bg-slate-200 dark:hover:bg-slate-800 text-slate-600 dark:text-slate-300 transition-colors cursor-pointer"
              title="نسخ المعرف"
            >
              {copied ? <Check className="w-4 h-4 text-emerald-500" /> : <Copy className="w-4 h-4" />}
            </button>
          </div>

          <form onSubmit={handleActivate} className="space-y-3.5">
            <div>
              <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                رقم الهاتف المسجل (Phone Number)
              </label>
              <div className="relative">
                <Phone className="w-4 h-4 text-slate-400 absolute right-3 top-3 pointer-events-none" />
                <input
                  type="tel"
                  dir="ltr"
                  value={phoneNumber}
                  onChange={(e) => {
                    setPhoneNumber(e.target.value.replace(/\D/g, ''));
                    setErrorMsg(null);
                  }}
                  placeholder="مثال: 771180895"
                  className="w-full h-10 pr-9 pl-3 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-xs text-slate-900 dark:text-slate-100 focus:outline-none focus:ring-1 focus:ring-blue-500 font-mono"
                  required
                />
              </div>
            </div>

            <div>
              <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                كود التنشيط (Activation Code)
              </label>
              <div className="relative">
                <Lock className="w-4 h-4 text-slate-400 absolute right-3 top-3 pointer-events-none" />
                <input
                  type="text"
                  dir="ltr"
                  value={activationCode}
                  onChange={(e) => {
                    setActivationCode(e.target.value.trim());
                    setErrorMsg(null);
                  }}
                  placeholder="أدخل الكود الحسابي"
                  className="w-full h-10 pr-9 pl-3 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-xs text-slate-900 dark:text-slate-100 focus:outline-none focus:ring-1 focus:ring-blue-500 font-mono tracking-wider"
                  required
                />
              </div>
            </div>

            {errorMsg && (
              <div className="p-2.5 rounded-xl bg-rose-50 dark:bg-rose-950/40 border border-rose-200 dark:border-rose-900/50 text-xs text-rose-600 dark:text-rose-400 flex items-center gap-2 font-semibold">
                <AlertCircle className="w-4 h-4 shrink-0" />
                <span>{errorMsg}</span>
              </div>
            )}

            {successMsg && (
              <div className="p-2.5 rounded-xl bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-200 dark:border-emerald-900/50 text-xs text-emerald-600 dark:text-emerald-400 flex items-center gap-2 font-semibold">
                <CheckCircle2 className="w-4 h-4 shrink-0" />
                <span>{successMsg}</span>
              </div>
            )}

            <button
              type="submit"
              disabled={!phoneNumber || !activationCode || isSubmitting}
              className="w-full h-11 rounded-xl bg-blue-600 hover:bg-blue-700 disabled:opacity-50 text-white text-xs font-bold flex items-center justify-center gap-2 transition-all cursor-pointer shadow-xs"
            >
              <Key className="w-4 h-4" />
              <span>{isSubmitting ? 'جارٍ التحقق...' : 'تنشيط التطبيق الآن'}</span>
            </button>
          </form>
        </div>

        {/* Contact info for purchasing */}
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-4 text-center space-y-2 text-xs">
          <span className="font-bold text-slate-800 dark:text-slate-200 block">
            لشراء كود الترخيص الرسمي لتطبيق شبكتي:
          </span>
          <p className="text-slate-500 dark:text-slate-400 leading-relaxed">
            يرجى التواصل المباشر مع المهندس راضي العيزري عبر الاتصال أو الواتساب:
          </p>
          <div className="inline-block px-3.5 py-1.5 rounded-xl bg-blue-50 dark:bg-blue-950/50 text-blue-700 dark:text-blue-300 font-bold font-mono text-sm">
            📞 771180895
          </div>
        </div>
      </div>
    </div>
  );
};
