import React, { useState, useRef, useEffect } from 'react';
import {
  Bot,
  Send,
  Terminal,
  ShieldCheck,
  AlertCircle,
  Cpu,
  Copy,
  Check,
  Sparkles,
  Zap,
  Phone,
} from 'lucide-react';
import { NetworkDevice, NetworkSettings } from '../data/mockNetwork';

interface AiMessage {
  id: string;
  sender: 'user' | 'ai';
  text: string;
  timestamp: string;
  isCommand?: boolean;
}

interface AiAssistantScreenProps {
  devices: NetworkDevice[];
  networkSettings: NetworkSettings;
  isMikroTikConfigured: boolean;
  username: string;
}

export const AiAssistantScreen: React.FC<AiAssistantScreenProps> = ({
  devices,
  networkSettings,
  isMikroTikConfigured,
  username,
}) => {
  const [messages, setMessages] = useState<AiMessage[]>([
    {
      id: 'welcome',
      sender: 'ai',
      text: `مرحباً بك يا ${username}! أنا مساعد شبكتي الذكي (LAN AI Assistant). أستطيع مساعدتك في تحليل أداء واستقرار الشبكة، اقتراح أوامر MikroTik RouterOS، واستكشاف أعطال المنافذ والـ Gateway.`,
      timestamp: new Date().toLocaleTimeString('ar-EG', { hour: '2-digit', minute: '2-digit' }),
    },
  ]);
  const [input, setInput] = useState('');
  const [isTyping, setIsTyping] = useState(false);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const messagesEndRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, isTyping]);

  const quickPrompts = [
    'تحليل حالة واستقرار الشبكة',
    'أوامر فحص السويتش في MikroTik',
    'فحص أمان المنافذ والـ Firewall',
    'حل مشكلة تعارض عناوين IP',
    'التواصل مع مهندس الدعم الفني',
  ];

  const handleCopy = (id: string, text: string) => {
    navigator.clipboard.writeText(text);
    setCopiedId(id);
    setTimeout(() => setCopiedId(null), 2000);
  };

  const generateAiResponse = (query: string): string => {
    const q = query.toLowerCase();
    const onlineCount = devices.filter((d) => d.status === 'online').length;
    const abnormalCount = devices.filter((d) => d.status === 'abnormal').length;

    if (q.includes('مهندس') || q.includes('راضي') || q.includes('عيزري') || q.includes('اتصال') || q.includes('رقم') || q.includes('دعم')) {
      return `👨‍🔧 **الدعم الفني المباشر وهندسة الشبكات:**

في حال واجهتك أي مشكلة مستعصية في الشبكة أو أجهزة MikroTik أو إعدادات السويتشات، يمكنك التواصل المباشر مع مسؤول الشبكة:

👤 **المهندس راضي العيزري**
📞 **رقم الهاتف / واتساب:** 771180895
🕒 متاح لمساندة الفريق الميداني وحل الأعطال الطارئة فورياً.`;
    }

    if (q.includes('تحليل') || q.includes('حالة') || q.includes('استقرار')) {
      return `📊 **تقرير فحص الشبكة الذكي:**
- عدد الأجهزة النشطة حالياً: ${onlineCount} جهاز.
- الأجهزة التي تواجه مشاكل أو تأخير: ${abnormalCount} جهاز.
- البوابة الافتراضية (Gateway): \`${networkSettings.gatewayIp}\`.
- خادم DNS النشط: \`${networkSettings.dnsPrimary}\`.
${
  abnormalCount > 0
    ? `⚠️ توصية فورية: تم رصد أجهزة متوقفة عن الاستجابة. يُنصح بعمل Ping على عنوان الـ IP والتحقق من كابل السويتش المقابل.
📞 عند استمرار المشكلة: تواصل مع المهندس راضي العيزري على الرقم 771180895.`
    : `✅ الشبكة في حالة ممتازة ومثالية مع استقرار تام لجميع المنافذ.`
}`;
    }

    if (q.includes('أوامر') || q.includes('mikrotik') || q.includes('رواتر')) {
      return `⚙️ **أوامر MikroTik Terminal الموصى بها:**

\`\`\`bash
# 1. عرض جميع واجهات الشبكة وحالتها
/interface print

# 2. فحص استهلاك المعالج والذاكرة
/system resource print

# 3. جدول عناوين IP والربط النشط
/ip arp print

# 4. إعادة تشغيل واجهة السويتش عند التعليق
/interface enable ether2
\`\`\`
📞 للمساعدة المتقدمة في السكربتات: اتصل بالمهندس راضي العيزري (771180895).`;
    }

    if (q.includes('أمان') || q.includes('منافذ') || q.includes('firewall') || q.includes('port')) {
      return `🛡️ **فحص أمان المنافذ والـ Firewall:**
- منفذ الإدارة 80 / 443: محمي بجدار ناري.
- منفذ WinBox 8291: مقيد بنطاق الإدارة المحلي.
- تفعيل خاصية DHCP Snooping لمنع تعارض الراوترات.
- قاعدة صد هجمات الـ Port Scan:
\`\`\`bash
/ip firewall filter add chain=input protocol=tcp psd=21,3s,3,1 action=drop
\`\`\``;
    }

    if (q.includes('ip') || q.includes('تعارض') || q.includes('conflict')) {
      return `🔧 **خطوات حل تعارض عناوين IP (IP Conflict):**
1. فحص جدول ARP في الراوتر لمعرفة عناوين الـ MAC المتطابقة.
2. تفريغ كاش الـ ARP عبر الأمر: \`arp -d *\`.
3. تفعيل خيار \`Add ARP For Leases\` في سيرفر DHCP.
📞 للدعم الميداني: تواصل مع المهندس راضي العيزري على الرقم 771180895.`;
    }

    return `تم استلام استفسارك: "${query}".
شبكتك (${networkSettings.networkName}) تضم حالياً ${devices.length} أجهزة معروفة على البوابة ${networkSettings.gatewayIp}.
يمكنك استخدام أدوات الفحص الفوري من لوحة التحكم، أو طلب المساعدة من المهندس راضي العيزري على الرقم 771180895.`;
  };

  const handleSend = (textToSend?: string) => {
    const text = textToSend || input;
    if (!text.trim()) return;

    const userMsg: AiMessage = {
      id: Date.now().toString(),
      sender: 'user',
      text: text.trim(),
      timestamp: new Date().toLocaleTimeString('ar-EG', { hour: '2-digit', minute: '2-digit' }),
    };

    setMessages((prev) => [...prev, userMsg]);
    if (!textToSend) setInput('');
    setIsTyping(true);

    setTimeout(() => {
      const responseText = generateAiResponse(text);
      const aiMsg: AiMessage = {
        id: (Date.now() + 1).toString(),
        sender: 'ai',
        text: responseText,
        timestamp: new Date().toLocaleTimeString('ar-EG', { hour: '2-digit', minute: '2-digit' }),
      };
      setMessages((prev) => [...prev, aiMsg]);
      setIsTyping(false);
    }, 600);
  };

  return (
    <div className="flex flex-col h-[calc(100vh-140px)] max-w-4xl mx-auto bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm overflow-hidden">
      {/* Ultra-Compact Top Header */}
      <div className="px-3.5 py-2 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between bg-slate-50/70 dark:bg-slate-950/40">
        <div className="flex items-center gap-2.5">
          <div className="w-7 h-7 rounded-lg bg-gradient-to-br from-indigo-500 to-cyan-500 flex items-center justify-center text-white shadow-xs">
            <Sparkles className="w-3.5 h-3.5" />
          </div>
          <div>
            <div className="flex items-center gap-2">
              <h2 className="text-xs font-bold text-slate-900 dark:text-slate-100">
                مساعد شبكتي الذكي (LAN AI)
              </h2>
              <span className="inline-flex items-center gap-1 px-1.5 py-0.2 rounded-full text-[10px] font-semibold bg-emerald-500/10 text-emerald-600 dark:text-emerald-400">
                <span className="w-1.5 h-1.5 rounded-full bg-emerald-500" />
                نشط
              </span>
            </div>
            <p className="text-[10px] text-slate-500 dark:text-slate-400">
              تحليل أعطال MikroTik · م. راضي العيزري (771180895)
            </p>
          </div>
        </div>
      </div>

      {/* Quick Prompts Bar */}
      <div className="px-3 py-1.5 bg-slate-50/50 dark:bg-slate-950/20 border-b border-slate-100 dark:border-slate-800 flex gap-1.5 overflow-x-auto no-scrollbar">
        {quickPrompts.map((p, idx) => (
          <button
            key={idx}
            type="button"
            onClick={() => handleSend(p)}
            className="px-2.5 py-1 rounded-lg bg-slate-100 dark:bg-slate-800 hover:bg-slate-200 dark:hover:bg-slate-700 text-slate-700 dark:text-slate-300 text-[11px] whitespace-nowrap transition-colors cursor-pointer shrink-0"
          >
            {p}
          </button>
        ))}
      </div>

      {/* Messages Scroll Area */}
      <div className="flex-1 overflow-y-auto p-3 sm:p-4 space-y-3">
        {messages.map((msg) => (
          <div
            key={msg.id}
            className={`flex items-start gap-2 ${msg.sender === 'user' ? 'flex-row-reverse' : 'flex-row'}`}
          >
            <div
              className={`w-6 h-6 rounded-lg flex items-center justify-center shrink-0 ${
                msg.sender === 'user'
                  ? 'bg-blue-600 text-white'
                  : 'bg-gradient-to-br from-indigo-600 to-cyan-600 text-white'
              }`}
            >
              {msg.sender === 'user' ? <Terminal className="w-3 h-3" /> : <Bot className="w-3 h-3" />}
            </div>

            <div
              className={`max-w-[85%] sm:max-w-[78%] rounded-xl px-3 py-2 text-[11.5px] leading-relaxed shadow-xs ${
                msg.sender === 'user'
                  ? 'bg-blue-600 text-white rounded-tr-none'
                  : 'bg-slate-50 dark:bg-slate-800/80 text-slate-900 dark:text-slate-100 border border-slate-100 dark:border-slate-700/60 rounded-tl-none'
              }`}
            >
              <div className="flex items-center justify-between gap-3 mb-1 text-[10px] opacity-75">
                <span className="font-semibold">{msg.sender === 'user' ? username : 'مساعد شبكتي'}</span>
                <span>{msg.timestamp}</span>
              </div>

              <div className="whitespace-pre-wrap font-sans">{msg.text}</div>

              {msg.sender === 'ai' && (
                <div className="mt-1 pt-1 border-t border-slate-200/50 dark:border-slate-700/50 flex justify-end">
                  <button
                    type="button"
                    onClick={() => handleCopy(msg.id, msg.text)}
                    className="inline-flex items-center gap-1 text-[10px] text-slate-500 dark:text-slate-400 hover:text-slate-800 dark:hover:text-slate-200 cursor-pointer"
                  >
                    {copiedId === msg.id ? (
                      <>
                        <Check className="w-3 h-3 text-emerald-500" />
                        <span>تم النسخ</span>
                      </>
                    ) : (
                      <>
                        <Copy className="w-3 h-3" />
                        <span>نسخ</span>
                      </>
                    )}
                  </button>
                </div>
              )}
            </div>
          </div>
        ))}

        {isTyping && (
          <div className="flex items-center gap-2 text-xs text-slate-400">
            <Bot className="w-4 h-4 animate-bounce text-indigo-500" />
            <span>المساعد يحلل بيانات الشبكة...</span>
          </div>
        )}
        <div ref={messagesEndRef} />
      </div>

      {/* Side-by-side Ultra-Compact Input Bar */}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          handleSend();
        }}
        className="p-2 border-t border-slate-100 dark:border-slate-800 bg-white dark:bg-slate-900 flex items-center gap-2"
      >
        <input
          type="text"
          value={input}
          onChange={(e) => setInput(e.target.value)}
          placeholder="اسأل الذكاء الاصطناعي أو اطلب المساعدة..."
          className="flex-1 h-9 px-3 rounded-lg bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-xs text-slate-900 dark:text-slate-100 placeholder:text-slate-400 focus:outline-none focus:ring-1 focus:ring-blue-500"
        />

        <button
          type="submit"
          disabled={!input.trim() || isTyping}
          className="w-9 h-9 rounded-lg bg-blue-600 hover:bg-blue-700 disabled:opacity-50 text-white flex items-center justify-center transition-all cursor-pointer shadow-xs shrink-0"
        >
          <Send className="w-4 h-4" />
        </button>
      </form>
    </div>
  );
};
