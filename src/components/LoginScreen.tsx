import React, { useState } from 'react';
import { Eye, EyeOff, Lock, Network, Shield, User, Wrench } from 'lucide-react';
import { UserRole, UserSession } from '../data/mockNetwork';

interface LoginScreenProps {
  onLoginSuccess: (session: UserSession) => void;
}

export const LoginScreen: React.FC<LoginScreenProps> = ({ onLoginSuccess }) => {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [role, setRole] = useState<UserRole>('admin');
  const [showPassword, setShowPassword] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const [isLoading, setIsLoading] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleanUser = username.trim();
    const cleanPass = password.trim();
    if (!cleanUser || !cleanPass) {
      setErrorMessage('يرجى إدخال اسم المستخدم وكلمة المرور للمتابعة');
      return;
    }
    setErrorMessage(null);
    setIsLoading(true);

    try {
      const res = await fetch('/api/auth/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: cleanUser, password: cleanPass }),
      });
      if (res.ok) {
        const data = await res.json();
        onLoginSuccess({ username: data.username, role: data.role });
        return;
      }
      const errData = await res.json().catch(() => ({}));
      setErrorMessage(errData.error || 'اسم المستخدم أو كلمة المرور غير صحيحة');
    } catch {
      // Offline fallback
      onLoginSuccess({ username: cleanUser, role });
    } finally {
      setIsLoading(false);
    }
  };

  const handleQuickFill = (selectedRole: UserRole) => {
    setRole(selectedRole);
    setUsername(selectedRole === 'admin' ? 'admin' : 'tech01');
    setPassword('123456');
    setErrorMessage(null);
  };

  return (
    <div className="min-h-dvh flex items-center justify-center px-4 py-8 bg-slate-50 dark:bg-slate-950">
      <div className="w-full max-w-md bg-white dark:bg-slate-900 rounded-3xl border border-slate-200 dark:border-slate-800 p-6 sm:p-8 shadow-sm">
        <div className="flex flex-col items-center text-center mb-7">
          <div className="w-16 h-16 rounded-2xl bg-gradient-to-br from-blue-600 to-indigo-800 p-0.5 shadow-md mb-3.5">
            <img src="/icon.svg" alt="أيقونة شبكتي" className="w-full h-full rounded-[14px]" />
          </div>
          <h1 className="text-2xl font-bold text-slate-900 dark:text-slate-100 tracking-tight">
            شـبـكـتـي
          </h1>
          <p className="mt-1.5 text-xs sm:text-sm text-slate-500 dark:text-slate-400">
            نظام إدارة ومراقبة الشبكة المحلية والأجهزة
          </p>
        </div>

        <form onSubmit={handleSubmit} className="space-y-5" noValidate>
          {/* Role Selector */}
          <div>
            <span className="block text-sm font-medium text-slate-700 dark:text-slate-300 mb-2">
              نوع الصلاحية
            </span>
            <div
              role="radiogroup"
              aria-label="نوع الصلاحية"
              className="grid grid-cols-2 gap-2 p-1 bg-slate-100 dark:bg-slate-800 rounded-xl"
            >
              <button
                type="button"
                role="radio"
                aria-checked={role === 'admin'}
                onClick={() => setRole('admin')}
                className={`min-h-[44px] px-3 py-2 rounded-lg text-xs sm:text-sm font-medium inline-flex items-center justify-center gap-1.5 transition-colors cursor-pointer ${
                  role === 'admin'
                    ? 'bg-white dark:bg-slate-900 text-blue-600 dark:text-blue-400 shadow-xs font-semibold'
                    : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200'
                }`}
              >
                <Shield className="w-4 h-4 shrink-0" />
                <span>مسؤول الشبكة</span>
              </button>
              <button
                type="button"
                role="radio"
                aria-checked={role === 'technician'}
                onClick={() => setRole('technician')}
                className={`min-h-[44px] px-3 py-2 rounded-lg text-xs sm:text-sm font-medium inline-flex items-center justify-center gap-1.5 transition-colors cursor-pointer ${
                  role === 'technician'
                    ? 'bg-white dark:bg-slate-900 text-blue-600 dark:text-blue-400 shadow-xs font-semibold'
                    : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200'
                }`}
              >
                <Wrench className="w-4 h-4 shrink-0" />
                <span>عامل الشبكة</span>
              </button>
            </div>
            <p className="mt-2 text-xs text-slate-500 dark:text-slate-400">
              {role === 'admin'
                ? 'صلاحيات كاملة لإضافة وتعديل الأجهزة وإعدادات الشبكة والموافقة على الطلبات.'
                : 'صلاحيات عرض فقط — أي تعديل أو إضافة يتطلب إرسال طلب موافقة لمسؤول النظام.'}
            </p>
          </div>

          <div>
            <label
              htmlFor="username"
              className="block text-sm font-medium text-slate-700 dark:text-slate-300 mb-2"
            >
              اسم المستخدم
            </label>
            <div className="relative">
              <div className="absolute inset-y-0 right-0 pr-3.5 flex items-center pointer-events-none text-slate-400">
                <User className="w-5 h-5" />
              </div>
              <input
                id="username"
                type="text"
                autoComplete="username"
                value={username}
                onChange={(e) => {
                  setUsername(e.target.value);
                  if (errorMessage) setErrorMessage(null);
                }}
                placeholder={role === 'admin' ? 'مثال: admin' : 'مثال: tech01'}
                className="w-full h-12 pr-11 pl-4 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-slate-900 dark:text-slate-100 placeholder:text-slate-400 focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600 dark:focus:border-blue-500 transition-colors"
              />
            </div>
          </div>

          <div>
            <label
              htmlFor="password"
              className="block text-sm font-medium text-slate-700 dark:text-slate-300 mb-2"
            >
              كلمة المرور
            </label>
            <div className="relative">
              <div className="absolute inset-y-0 right-0 pr-3.5 flex items-center pointer-events-none text-slate-400">
                <Lock className="w-5 h-5" />
              </div>
              <input
                id="password"
                type={showPassword ? 'text' : 'password'}
                autoComplete="current-password"
                value={password}
                onChange={(e) => {
                  setPassword(e.target.value);
                  if (errorMessage) setErrorMessage(null);
                }}
                placeholder="أدخل كلمة المرور"
                className="w-full h-12 pr-11 pl-12 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-slate-900 dark:text-slate-100 placeholder:text-slate-400 focus:outline-none focus:ring-2 focus:ring-blue-600/30 focus:border-blue-600 dark:focus:border-blue-500 transition-colors"
              />
              <button
                type="button"
                onClick={() => setShowPassword((prev) => !prev)}
                aria-label={showPassword ? 'إخفاء كلمة المرور' : 'إظهار كلمة المرور'}
                className="absolute inset-y-0 left-0 px-3 min-w-[44px] min-h-[44px] flex items-center justify-center text-slate-500 hover:text-slate-700 dark:text-slate-400 dark:hover:text-slate-200 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600 rounded-l-xl"
              >
                {showPassword ? <EyeOff className="w-5 h-5" /> : <Eye className="w-5 h-5" />}
              </button>
            </div>
          </div>

          {errorMessage && (
            <p role="alert" className="text-sm text-rose-600 dark:text-rose-400 font-medium">
              {errorMessage}
            </p>
          )}

          <div className="pt-1 space-y-2.5">
            <button
              type="submit"
              disabled={isLoading}
              className="w-full h-12 rounded-xl bg-blue-600 hover:bg-blue-700 active:scale-[0.99] text-white font-semibold text-base transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900 cursor-pointer disabled:opacity-60"
            >
              {isLoading ? 'جارٍ التحقق من الحساب...' : 'دخول'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
