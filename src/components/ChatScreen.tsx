import React, { useState } from 'react';
import {
  MessageSquare,
  Send,
  Users,
  Shield,
  Wrench,
  AlertTriangle,
  Radio,
  CheckCheck,
  Plus,
  ThumbsUp,
  FileText,
  Verified,
  Sparkles,
} from 'lucide-react';
import { UserSession } from '../data/mockNetwork';

interface CommunityMessage {
  id: string;
  senderName: string;
  senderRole: string;
  text: string;
  channel: string;
  timestamp: string;
  isAlert?: boolean;
}

interface NetworkPost {
  id: string;
  author: string;
  role: string;
  text: string;
  tag: string;
  timestamp: string;
  likes: number;
  verified?: boolean;
}

interface ChatScreenProps {
  session: UserSession;
}

export const ChatScreen: React.FC<ChatScreenProps> = ({ session }) => {
  const [activeTab, setActiveTab] = useState<'chat' | 'posts'>('chat');
  const [selectedChannel, setSelectedChannel] = useState<'general' | 'maintenance' | 'alerts'>('general');
  const [inputText, setInputText] = useState('');

  // Posts Feed State
  const [showAddPost, setShowAddPost] = useState(false);
  const [newPostContent, setNewPostContent] = useState('');
  const [newPostTag, setNewPostTag] = useState('ملاحظة صيانة');

  const channels = [
    { id: 'general', label: 'قناة شبكتي العامة (الرئيسية)', count: 'نشطة' },
    { id: 'maintenance', label: 'فريق الصيانة الميدانية', count: '3 متصلين' },
    { id: 'alerts', label: 'تنبيهات وأعطال الشبكة', count: 'آلي' },
  ] as const;

  const postTags = ['ملاحظة صيانة', 'إصلاح عطل', 'ترقية شبكة', 'تنبيه ميداني', 'تقرير راوتر'];

  const [messages, setMessages] = useState<CommunityMessage[]>([
    {
      id: '1',
      senderName: 'المهندس أحمد (مدير)',
      senderRole: 'admin',
      text: 'مرحباً بجميع أعضاء الفريق في مجتمع شبكتي الموحد. هنا نتبادل تحديثات الشبكة والأعطال الطارئة.',
      channel: 'general',
      timestamp: '10:15',
    },
    {
      id: '2',
      senderName: 'فني الصيانة (tech01)',
      senderRole: 'technician',
      text: 'تم فحص كابلات الألياف والـ Patch Panels في المبنى الرئيسي، والإشارة ممتازة ومستقرة.',
      channel: 'general',
      timestamp: '10:22',
    },
    {
      id: '3',
      senderName: 'فني الصيانة (tech02)',
      senderRole: 'technician',
      text: 'نحن الآن في الموقع الفرعي نقوم بتركيب Access Point جديد في الطابق الثاني.',
      channel: 'maintenance',
      timestamp: '09:45',
    },
    {
      id: '4',
      senderName: 'نظام المراقبة الآلي',
      senderRole: 'system',
      text: 'تنبيه: تم رصد زيادة في حركة مرور البيانات على واجهة ether1 بنسبة 85%.',
      channel: 'alerts',
      timestamp: '08:30',
      isAlert: true,
    },
  ]);

  const [posts, setPosts] = useState<NetworkPost[]>([
    {
      id: 'p1',
      author: 'المهندس راضي العيزري',
      role: 'مسؤول هندسة الشبكات',
      text: 'تم ضبط إعدادات جدار الحماية (Firewall) وخاصية DHCP Snooping على سويتش التوزيع لمنع هجمات الـ Rogue DHCP تماماً.',
      tag: 'ترقية شبكة',
      timestamp: 'اليوم 09:15',
      likes: 9,
      verified: true,
    },
    {
      id: 'p2',
      author: 'فني الصيانة (tech01)',
      role: 'فني ميداني',
      text: 'ملاحظة ميدانية: تم استبدال رأس كابل الشبكة Cat6 الخاص بكاميرا البوابة الخارجية وجدول الـ Ping مستقر الآن 1ms دون فقدان حزم.',
      tag: 'ملاحظة صيانة',
      timestamp: 'اليوم 08:40',
      likes: 5,
      verified: true,
    },
    {
      id: 'p3',
      author: 'مسؤول المراقبة',
      role: 'مراقب الأنظمة',
      text: 'يرجى العلم بأنه سيتم إجراء إعادة تمهيد سريعة لواجهة ether2 بعد منتصف الليل لفحص جودة الكابل.',
      tag: 'تنبيه ميداني',
      timestamp: 'أمس 18:20',
      likes: 4,
      verified: false,
    },
  ]);

  const handleSend = (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    if (!inputText.trim()) return;

    const newMsg: CommunityMessage = {
      id: Date.now().toString(),
      senderName: session.username,
      senderRole: session.role,
      text: inputText.trim(),
      channel: selectedChannel,
      timestamp: new Date().toLocaleTimeString('ar-EG', { hour: '2-digit', minute: '2-digit' }),
    };

    setMessages((prev) => [...prev, newMsg]);
    setInputText('');
  };

  const handleAddPost = (e: React.FormEvent) => {
    e.preventDefault();
    if (!newPostContent.trim()) return;

    const post: NetworkPost = {
      id: Date.now().toString(),
      author: session.username,
      role: session.role === 'admin' ? 'مدير الشبكة' : 'فني ميداني',
      text: newPostContent.trim(),
      tag: newPostTag,
      timestamp: 'الآن',
      likes: 1,
      verified: session.role === 'admin',
    };

    setPosts([post, ...posts]);
    setNewPostContent('');
    setShowAddPost(false);
  };

  const handleLikePost = (id: string) => {
    setPosts((prev) =>
      prev.map((p) => (p.id === id ? { ...p, likes: p.likes + 1 } : p))
    );
  };

  const filteredMessages = messages.filter((m) => m.channel === selectedChannel);

  return (
    <div className="flex flex-col h-[calc(100vh-140px)] max-w-4xl mx-auto bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm overflow-hidden">
      {/* Top Segmented Dual Mode Tabs */}
      <div className="p-2 border-b border-slate-100 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-950/40 grid grid-cols-2 gap-2">
        <button
          type="button"
          onClick={() => setActiveTab('chat')}
          className={`h-9 rounded-xl text-xs font-bold inline-flex items-center justify-center gap-2 transition-all cursor-pointer ${
            activeTab === 'chat'
              ? 'bg-blue-600 text-white shadow-xs'
              : 'text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800'
          }`}
        >
          <MessageSquare className="w-3.5 h-3.5" />
          <span>محادثات وقنوات المجتمع</span>
        </button>

        <button
          type="button"
          onClick={() => setActiveTab('posts')}
          className={`h-9 rounded-xl text-xs font-bold inline-flex items-center justify-center gap-2 transition-all cursor-pointer ${
            activeTab === 'posts'
              ? 'bg-blue-600 text-white shadow-xs'
              : 'text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800'
          }`}
        >
          <FileText className="w-3.5 h-3.5" />
          <span>منشورات وملاحظات الصيانة ({posts.length})</span>
        </button>
      </div>

      {activeTab === 'chat' ? (
        <>
          {/* Subnet Interconnect Banner */}
          <div className="px-3.5 py-1.5 bg-slate-50 dark:bg-slate-950/20 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between text-[11px] text-slate-600 dark:text-slate-400">
            <div className="flex items-center gap-1.5">
              <span className="w-2 h-2 rounded-full bg-emerald-500 animate-pulse" />
              <span className="font-semibold text-slate-900 dark:text-slate-100">
                مجتمع الشبكات المتصلة الموحد (Subnets Interconnect)
              </span>
            </div>
            <span className="px-1.5 py-0.2 rounded bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 font-bold text-[10px]">
              مباشر
            </span>
          </div>

          {/* Channels Tab Bar */}
          <div className="p-2 bg-white dark:bg-slate-900 border-b border-slate-100 dark:border-slate-800 flex gap-1.5 overflow-x-auto no-scrollbar">
            {channels.map((ch) => {
              const isSelected = selectedChannel === ch.id;
              return (
                <button
                  key={ch.id}
                  type="button"
                  onClick={() => setSelectedChannel(ch.id)}
                  className={`px-3 py-1.5 rounded-lg text-xs font-medium whitespace-nowrap transition-colors cursor-pointer shrink-0 ${
                    isSelected
                      ? 'bg-blue-600 text-white'
                      : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-400 hover:bg-slate-200 dark:hover:bg-slate-700'
                  }`}
                >
                  {ch.label}
                </button>
              );
            })}
          </div>

          {/* Messages Scroll Area */}
          <div className="flex-1 overflow-y-auto p-3 sm:p-4 space-y-3">
            {filteredMessages.map((msg) => {
              const isSelf = msg.senderName === session.username;
              return (
                <div
                  key={msg.id}
                  className={`flex items-start gap-2 ${isSelf ? 'flex-row-reverse' : 'flex-row'}`}
                >
                  <div
                    className={`w-7 h-7 rounded-lg flex items-center justify-center shrink-0 ${
                      isSelf
                        ? 'bg-blue-600 text-white'
                        : msg.senderRole === 'admin'
                          ? 'bg-indigo-600 text-white'
                          : msg.senderRole === 'system'
                            ? 'bg-amber-600 text-white'
                            : 'bg-slate-700 text-white'
                    }`}
                  >
                    {msg.senderRole === 'admin' ? (
                      <Shield className="w-3.5 h-3.5" />
                    ) : msg.senderRole === 'system' ? (
                      <AlertTriangle className="w-3.5 h-3.5" />
                    ) : (
                      <Wrench className="w-3.5 h-3.5" />
                    )}
                  </div>

                  <div
                    className={`max-w-[85%] sm:max-w-[78%] rounded-xl px-3 py-2 text-[11.5px] leading-relaxed shadow-xs ${
                      isSelf
                        ? 'bg-blue-600 text-white rounded-tr-none'
                        : msg.isAlert
                          ? 'bg-amber-50 dark:bg-amber-950/40 text-amber-950 dark:text-amber-100 border border-amber-200 dark:border-amber-800/50 rounded-tl-none'
                          : 'bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-slate-100 border border-slate-100 dark:border-slate-700/60 rounded-tl-none'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-3 mb-1 text-[10px] opacity-75">
                      <span className="font-semibold">{msg.senderName}</span>
                      <span>{msg.timestamp}</span>
                    </div>

                    <p>{msg.text}</p>
                  </div>
                </div>
              );
            })}
          </div>

          {/* Quick Alert Prompts */}
          <div className="px-3 py-1.5 bg-slate-50/50 dark:bg-slate-950/20 border-t border-slate-100 dark:border-slate-800 flex gap-1.5 overflow-x-auto no-scrollbar">
            {['⚠️ تنبيه صيانة', '✅ تم حل المشكلة', '📶 جودة الإشارة ممتازة', '🔄 إعادة تشغيل الراوتر'].map(
              (text, i) => (
                <button
                  key={i}
                  type="button"
                  onClick={() => setInputText(text)}
                  className="px-2 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 text-[10.5px] whitespace-nowrap hover:bg-slate-200 dark:hover:bg-slate-700 cursor-pointer shrink-0"
                >
                  {text}
                </button>
              )
            )}
          </div>

          {/* Chat Input Bar */}
          <form
            onSubmit={handleSend}
            className="p-2 border-t border-slate-100 dark:border-slate-800 bg-white dark:bg-slate-900 flex items-center gap-2"
          >
            <input
              type="text"
              value={inputText}
              onChange={(e) => setInputText(e.target.value)}
              placeholder={`اكتب رسالة إلى ${channels.find((c) => c.id === selectedChannel)?.label}...`}
              className="flex-1 h-9 px-3 rounded-lg bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-xs text-slate-900 dark:text-slate-100 placeholder:text-slate-400 focus:outline-none focus:ring-1 focus:ring-blue-500"
            />
            <button
              type="submit"
              disabled={!inputText.trim()}
              className="w-9 h-9 rounded-lg bg-blue-600 hover:bg-blue-700 disabled:opacity-50 text-white flex items-center justify-center transition-all cursor-pointer shadow-xs shrink-0"
            >
              <Send className="w-4 h-4" />
            </button>
          </form>
        </>
      ) : (
        /* ================== TAB: FIELD NOTES & MAINTENANCE POSTS ================== */
        <div className="flex-1 overflow-y-auto p-3 sm:p-4 space-y-3">
          {/* Add Note Button / Form Header */}
          <div className="bg-slate-50 dark:bg-slate-950/40 rounded-xl p-3 border border-slate-100 dark:border-slate-800 space-y-2">
            <div className="flex items-center justify-between">
              <div>
                <h3 className="text-xs font-bold text-slate-900 dark:text-slate-100">
                  سجل الملاحظات والمنشورات الميدانية
                </h3>
                <p className="text-[10px] text-slate-500 dark:text-slate-400">
                  مشاركة تقارير الصيانة، فحوصات الكابلات، وتحديثات الراوتر مع الفريق
                </p>
              </div>

              <button
                type="button"
                onClick={() => setShowAddPost(!showAddPost)}
                className="px-2.5 py-1 rounded-lg bg-blue-600 text-white text-xs font-semibold inline-flex items-center gap-1 cursor-pointer hover:bg-blue-700"
              >
                <Plus className="w-3.5 h-3.5" />
                <span>{showAddPost ? 'إلغاء' : 'إضافة ملاحظة'}</span>
              </button>
            </div>

            {showAddPost && (
              <form onSubmit={handleAddPost} className="pt-2 border-t border-slate-200 dark:border-slate-800 space-y-2">
                <div className="flex gap-1.5 overflow-x-auto no-scrollbar">
                  {postTags.map((tag) => (
                    <button
                      key={tag}
                      type="button"
                      onClick={() => setNewPostTag(tag)}
                      className={`px-2 py-0.5 rounded text-[10.5px] font-medium whitespace-nowrap cursor-pointer ${
                        newPostTag === tag
                          ? 'bg-blue-600 text-white'
                          : 'bg-slate-200 dark:bg-slate-800 text-slate-700 dark:text-slate-300'
                      }`}
                    >
                      {tag}
                    </button>
                  ))}
                </div>

                <textarea
                  value={newPostContent}
                  onChange={(e) => setNewPostContent(e.target.value)}
                  placeholder="اكتب تفاصيل الملاحظة الميدانية أو فحص الكابلات أو تحديث الراوتر..."
                  rows={2}
                  className="w-full p-2.5 rounded-lg bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 text-xs text-slate-900 dark:text-slate-100 placeholder:text-slate-400 focus:outline-none focus:ring-1 focus:ring-blue-500"
                />

                <div className="flex justify-end">
                  <button
                    type="submit"
                    disabled={!newPostContent.trim()}
                    className="px-4 py-1.5 rounded-lg bg-blue-600 text-white text-xs font-bold disabled:opacity-50 hover:bg-blue-700 cursor-pointer"
                  >
                    نشر الملاحظة للفريق
                  </button>
                </div>
              </form>
            )}
          </div>

          {/* Posts List */}
          <div className="space-y-2.5">
            {posts.map((post) => (
              <div
                key={post.id}
                className="bg-white dark:bg-slate-900 rounded-xl p-3 border border-slate-200 dark:border-slate-800 shadow-xs space-y-2"
              >
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-2">
                    <div className="w-7 h-7 rounded-lg bg-blue-600/10 text-blue-600 dark:text-blue-400 font-bold text-xs flex items-center justify-center">
                      {post.author.slice(0, 1)}
                    </div>
                    <div>
                      <div className="flex items-center gap-1.5">
                        <span className="text-xs font-bold text-slate-900 dark:text-slate-100">
                          {post.author}
                        </span>
                        {post.verified && <Verified className="w-3.5 h-3.5 text-blue-500" />}
                      </div>
                      <span className="text-[10px] text-slate-500 dark:text-slate-400">{post.role}</span>
                    </div>
                  </div>

                  <span className="px-2 py-0.5 rounded-md text-[10px] font-bold bg-indigo-500/10 text-indigo-600 dark:text-indigo-400">
                    {post.tag}
                  </span>
                </div>

                <p className="text-[11.5px] text-slate-800 dark:text-slate-200 leading-relaxed font-sans">
                  {post.text}
                </p>

                <div className="pt-1.5 border-t border-slate-100 dark:border-slate-800 flex items-center justify-between text-[10px] text-slate-500 dark:text-slate-400">
                  <span>{post.timestamp}</span>

                  <button
                    type="button"
                    onClick={() => handleLikePost(post.id)}
                    className="inline-flex items-center gap-1 px-2 py-1 rounded hover:bg-slate-100 dark:hover:bg-slate-800 text-blue-600 dark:text-blue-400 font-semibold cursor-pointer"
                  >
                    <ThumbsUp className="w-3 h-3" />
                    <span>{post.likes} تأكيد واستلام</span>
                  </button>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
};
