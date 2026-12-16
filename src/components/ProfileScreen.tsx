import React, { useState } from 'react';
import {
  User,
  Shield,
  Wrench,
  LogOut,
  Bell,
  Eye,
  MapPin,
  Sparkles,
  CheckCircle2,
  ThumbsUp,
  MessageSquare,
  Share2,
  Palette,
  Edit2,
  Lock,
} from 'lucide-react';
import { UserSession } from '../data/mockNetwork';

interface ProfileScreenProps {
  session: UserSession;
  onLogout: () => void;
}

const COVER_THEMES = [
  { id: 'cyber_blue', name: 'أزرق سيبراني', gradient: 'from-blue-900 via-indigo-600 to-cyan-500' },
  { id: 'network_emerald', name: 'أخضر شبكي', gradient: 'from-emerald-950 via-emerald-600 to-teal-400' },
  { id: 'midnight_violet', name: 'ليلي فايبر', gradient: 'from-slate-950 via-purple-700 to-violet-400' },
  { id: 'sunset_amber', name: 'طاقة الروابط', gradient: 'from-amber-950 via-orange-600 to-amber-400' },
  { id: 'dark_stealth', name: 'ألياف داكنة', gradient: 'from-slate-950 via-slate-800 to-slate-700' },
];

export const ProfileScreen: React.FC<ProfileScreenProps> = ({ session, onLogout }) => {
  const isAdmin = session.role === 'admin';
  const [selectedCover, setSelectedCover] = useState('cyber_blue');
  const [showCoverPicker, setShowCoverPicker] = useState(false);

  // Editable Profile Info
  const [displayName, setDisplayName] = useState(session.username);
  const [userBio, setUserBio] = useState(
    isAdmin
      ? 'مسؤول الشبكة المحلية وهندسة راوترات MikroTik وحماية جدار الحماية (Firewall).'
      : 'فني صيانة ميدانية ومراقبة استقرار خطوط الفايبر وأجهزة السويتش.'
  );
  const [showEditModal, setShowEditModal] = useState(false);
  const [editNameInput, setEditNameInput] = useState(session.username);
  const [editBioInput, setEditBioInput] = useState(userBio);

  // Privacy Settings Switches
  const [showOnlineStatus, setShowOnlineStatus] = useState(true);
  const [allowDirectMessages, setAllowDirectMessages] = useState(true);
  const [enableGpsSharing, setEnableGpsSharing] = useState(true);

  const activeTheme = COVER_THEMES.find((t) => t.id === selectedCover) || COVER_THEMES[0];

  const handleSaveProfile = (e: React.FormEvent) => {
    e.preventDefault();
    if (editNameInput.trim()) setDisplayName(editNameInput.trim());
    setUserBio(editBioInput.trim());
    setShowEditModal(false);
  };

  return (
    <div className="max-w-4xl mx-auto space-y-5">
      {/* 1. Header Profile Card with Customizable Cover Banner */}
      <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs">
        {/* Cover Banner */}
        <div className={`relative h-28 sm:h-32 bg-gradient-to-r ${activeTheme.gradient} flex items-end justify-between p-3 sm:p-4 text-white`}>
          <div className="text-[10px] font-black tracking-widest uppercase opacity-30 select-none">
            LAN MANAGER ENTERPRISE · FIBER MESH
          </div>

          <button
            type="button"
            onClick={() => setShowCoverPicker(!showCoverPicker)}
            className="px-2.5 py-1 rounded-lg bg-black/40 hover:bg-black/60 backdrop-blur-xs text-white text-[11px] font-semibold inline-flex items-center gap-1.5 cursor-pointer transition-colors"
          >
            <Palette className="w-3.5 h-3.5" />
            <span>تغيير الغلاف</span>
          </button>
        </div>

        {/* Cover Theme Picker Strip */}
        {showCoverPicker && (
          <div className="p-2.5 bg-slate-50 dark:bg-slate-950/60 border-b border-slate-100 dark:border-slate-800 space-y-1.5">
            <span className="text-[11px] font-bold text-slate-700 dark:text-slate-300">
              اختر ثيم الغلاف المفضل:
            </span>
            <div className="flex gap-2 overflow-x-auto no-scrollbar pb-1">
              {COVER_THEMES.map((theme) => (
                <button
                  key={theme.id}
                  type="button"
                  onClick={() => {
                    setSelectedCover(theme.id);
                    setShowCoverPicker(false);
                  }}
                  className={`px-3 py-1.5 rounded-lg text-xs font-semibold text-white bg-gradient-to-r ${theme.gradient} whitespace-nowrap cursor-pointer shadow-xs transition-transform hover:scale-[1.02] ${
                    selectedCover === theme.id ? 'ring-2 ring-blue-500 ring-offset-2 dark:ring-offset-slate-900' : ''
                  }`}
                >
                  {theme.name}
                </button>
              ))}
            </div>
          </div>
        )}

        {/* User Info Bar */}
        <div className="p-4 sm:p-5 space-y-4">
          <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-3">
            <div className="flex items-center gap-3">
              <div className={`w-12 h-12 rounded-xl bg-gradient-to-br ${activeTheme.gradient} flex items-center justify-center text-white text-lg font-bold shadow-xs shrink-0`}>
                {displayName.slice(0, 2).toUpperCase()}
              </div>

              <div>
                <div className="flex items-center gap-2">
                  <h2 className="text-base font-bold text-slate-900 dark:text-slate-100">
                    {displayName}
                  </h2>
                  <span className="w-2 h-2 rounded-full bg-emerald-500" />
                  <span
                    className={`inline-flex items-center gap-1 px-2 py-0.2 rounded-full text-[10px] font-semibold ${
                      isAdmin
                        ? 'bg-blue-500/10 text-blue-600 dark:text-blue-400'
                        : 'bg-amber-500/10 text-amber-600 dark:text-amber-400'
                    }`}
                  >
                    {isAdmin ? <Shield className="w-3 h-3" /> : <Wrench className="w-3 h-3" />}
                    <span>{isAdmin ? 'مدير' : 'فني'}</span>
                  </span>
                </div>
                <p className="text-[11px] text-slate-500 dark:text-slate-400">
                  {isAdmin ? 'مسؤول النظام · صلاحيات كاملة' : 'فني معتمد · صيانة الأجهزة'}
                </p>
              </div>
            </div>

            <button
              type="button"
              onClick={() => {
                setEditNameInput(displayName);
                setEditBioInput(userBio);
                setShowEditModal(true);
              }}
              className="px-3 py-1.5 rounded-xl border border-slate-200 dark:border-slate-800 text-xs font-semibold inline-flex items-center gap-1.5 text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800 cursor-pointer"
            >
              <Edit2 className="w-3.5 h-3.5" />
              <span>تعديل الملف الشخصي</span>
            </button>
          </div>

          {/* Bio text */}
          <div className="bg-slate-50 dark:bg-slate-950/40 rounded-xl px-3.5 py-2.5 text-xs text-slate-700 dark:text-slate-300 leading-relaxed font-sans">
            {userBio}
          </div>

          {/* Quick Stats Grid */}
          <div className="pt-2 border-t border-slate-100 dark:border-slate-800 grid grid-cols-4 gap-2 text-center">
            <div>
              <div className="text-sm font-bold text-blue-600">142</div>
              <div className="text-[10px] text-slate-500 dark:text-slate-400">متابع</div>
            </div>
            <div>
              <div className="text-sm font-bold text-blue-600">38</div>
              <div className="text-[10px] text-slate-500 dark:text-slate-400">يتابع</div>
            </div>
            <div>
              <div className="text-sm font-bold text-blue-600">12</div>
              <div className="text-[10px] text-slate-500 dark:text-slate-400">ملاحظات</div>
            </div>
            <div>
              <div className="text-sm font-bold text-emerald-600">100%</div>
              <div className="text-[10px] text-slate-500 dark:text-slate-400">نشاط الشبكة</div>
            </div>
          </div>
        </div>
      </div>

      {/* 2. Compact Updates & Developments Widget (آخر التحديثات والتطورات) */}
      <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-4 space-y-2 shadow-xs">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Sparkles className="w-4 h-4 text-indigo-600" />
            <h3 className="text-xs font-bold text-slate-900 dark:text-slate-100">
              آخر التحديثات والتطورات في التطبيق
            </h3>
          </div>
          <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-emerald-500/10 text-emerald-600 dark:text-emerald-400">
            إصدار 2.6
          </span>
        </div>

        <ul className="text-[11px] text-slate-600 dark:text-slate-400 space-y-1 leading-relaxed">
          <li>• مساعد AI ذكي متكامل مع استشارات وأوامر MikroTik ودعم المهندس راضي العيزري.</li>
          <li>• دمج محادثات المجتمع وسجل ملاحظات الصيانة الميدانية في شاشة موحدة.</li>
          <li>• تخصيص غلاف الملف الشخصي وتعديل الاسم والوصف المهني (Bio).</li>
          <li>• مراقبة حية فورية ومزامنة إحداثيات GPS تلقائية على الخريطة الفضائية.</li>
        </ul>
      </div>

      {/* 3. Privacy & Account Controls */}
      <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-4 space-y-3 shadow-xs">
        <div className="flex items-center gap-2 text-xs font-bold text-slate-900 dark:text-slate-100">
          <Lock className="w-4 h-4 text-blue-600" />
          <span>الخصوصية وإعدادات الحساب</span>
        </div>

        <div className="space-y-2.5 text-xs">
          <label className="flex items-center justify-between p-2 rounded-xl bg-slate-50 dark:bg-slate-950/40 cursor-pointer">
            <div>
              <div className="font-semibold text-slate-800 dark:text-slate-200">إظهار حالة الاتصال للجميع</div>
              <div className="text-[10px] text-slate-500">السماح للمستخدمين بمعرفة وقت اتصالك</div>
            </div>
            <input
              type="checkbox"
              checked={showOnlineStatus}
              onChange={(e) => setShowOnlineStatus(e.target.checked)}
              className="w-4 h-4 text-blue-600 rounded"
            />
          </label>

          <label className="flex items-center justify-between p-2 rounded-xl bg-slate-50 dark:bg-slate-950/40 cursor-pointer">
            <div>
              <div className="font-semibold text-slate-800 dark:text-slate-200">السماح بالمحادثات المباشرة</div>
              <div className="text-[10px] text-slate-500">استقبال رسائل وتنبيهات من فنيي الشبكة</div>
            </div>
            <input
              type="checkbox"
              checked={allowDirectMessages}
              onChange={(e) => setAllowDirectMessages(e.target.checked)}
              className="w-4 h-4 text-blue-600 rounded"
            />
          </label>

          <label className="flex items-center justify-between p-2 rounded-xl bg-slate-50 dark:bg-slate-950/40 cursor-pointer">
            <div>
              <div className="font-semibold text-slate-800 dark:text-slate-200">مشاركة إحداثيات GPS المحدثة</div>
              <div className="text-[10px] text-slate-500">مزامنة مواقع الأجهزة على الخريطة الجغرافية</div>
            </div>
            <input
              type="checkbox"
              checked={enableGpsSharing}
              onChange={(e) => setEnableGpsSharing(e.target.checked)}
              className="w-4 h-4 text-blue-600 rounded"
            />
          </label>
        </div>
      </div>

      {/* 4. Logout Button */}
      <button
        type="button"
        onClick={onLogout}
        className="w-full h-11 rounded-xl border border-rose-200 dark:border-rose-900/40 text-rose-600 dark:text-rose-400 hover:bg-rose-50 dark:hover:bg-rose-950/20 text-xs font-bold inline-flex items-center justify-center gap-2 transition-colors cursor-pointer"
      >
        <LogOut className="w-4 h-4" />
        <span>تسجيل الخروج من الحساب</span>
      </button>

      {/* Edit Profile Modal Dialog */}
      {showEditModal && (
        <div className="fixed inset-0 z-50 bg-black/60 backdrop-blur-xs flex items-center justify-center p-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 max-w-md w-full p-5 space-y-4 shadow-xl">
            <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
              تعديل بيانات الملف الشخصي
            </h3>

            <form onSubmit={handleSaveProfile} className="space-y-3">
              <div>
                <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1">
                  الاسم الشخصي / المعرف
                </label>
                <input
                  type="text"
                  value={editNameInput}
                  onChange={(e) => setEditNameInput(e.target.value)}
                  className="w-full h-10 px-3 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-xs text-slate-900 dark:text-slate-100 focus:outline-none focus:ring-1 focus:ring-blue-500"
                />
              </div>

              <div>
                <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1">
                  الوصف التعريفي (Bio)
                </label>
                <textarea
                  value={editBioInput}
                  onChange={(e) => setEditBioInput(e.target.value)}
                  rows={3}
                  className="w-full p-2.5 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-xs text-slate-900 dark:text-slate-100 focus:outline-none focus:ring-1 focus:ring-blue-500"
                />
              </div>

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowEditModal(false)}
                  className="px-4 py-2 rounded-xl text-xs font-semibold text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800 cursor-pointer"
                >
                  إلغاء
                </button>
                <button
                  type="submit"
                  className="px-5 py-2 rounded-xl bg-blue-600 text-white text-xs font-bold hover:bg-blue-700 cursor-pointer"
                >
                  حفظ التغييرات
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
