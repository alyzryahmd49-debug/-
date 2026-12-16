package com.lanmanager.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanmanager.model.DeviceStatus
import com.lanmanager.model.NetworkDevice
import com.lanmanager.model.NetworkSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AiChatMessage(
    val id: String = System.currentTimeMillis().toString(),
    val sender: String, // "user" or "ai"
    val text: String,
    val timestamp: String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()),
    val isCommand: Boolean = false
)

@Composable
fun AiAssistantScreen(
    devices: List<NetworkDevice>,
    networkSettings: NetworkSettings,
    isMikroTikConfigured: Boolean,
    username: String
) {
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val clipboardManager = LocalClipboardManager.current

    var userInput by remember { mutableStateOf("") }
    var isGenerating by remember { mutableStateOf(false) }

    val initialMessages = remember {
        mutableStateListOf(
            AiChatMessage(
                sender = "ai",
                text = "مرحباً بك يا $username! أنا مساعد شبكتي الذكي (LAN AI Assistant). أستطيع مساعدتك في تحليل أداء الشبكة، فحص الأجهزة المتوقفة، اقتراح أوامر MikroTik RouterOS، وحل مشاكل عناوين IP والـ Gateway."
            )
        )
    }

    val quickPrompts = listOf(
        "تحليل حالة واستقرار الشبكة حالياً",
        "أوامر MikroTik لإعادة تشغيل الواجهات المتوقفة",
        "فحص أمان المنافذ والـ Firewall",
        "طريقة حل تعارض عناوين IP (IP Conflict)",
        "اقتراح توزيع نطاقات الـ Subnet"
    )

    fun generateAiResponse(query: String) {
        val q = query.lowercase().trim()
        val abnormal = devices.filter { it.status == DeviceStatus.ABNORMAL }
        val onlineCount = devices.count { it.status == DeviceStatus.ONLINE }

        val responseText = when {
            q.contains("مهندس") || q.contains("راضي") || q.contains("عيزري") || q.contains("اتصال") || q.contains("رقم") || q.contains("دعم") -> {
                "👨‍🔧 **الدعم الفني المباشر وهندسة الشبكات:**\n\n" +
                "في حال واجهتك أي مشكلة مستعصية في الشبكة أو أجهزة MikroTik أو إعدادات السويتشات، يمكنك التواصل المباشر مع مسؤول الشبكة:\n\n" +
                "👤 **المهندس راضي العيزري**\n" +
                "📞 **رقم الهاتف / واتساب:** 771180895\n" +
                "🕒 متاح لمساندة الفريق الميداني وحل الأعطال الطارئة فورياً."
            }
            q.contains("تحليل") || q.contains("استقرار") || q.contains("حالة") -> {
                buildString {
                    append("📊 **تقرير التحليل الذكي للشبكة المحلية:**\n\n")
                    append("• إجمالي الأجهزة المرصودة: ${devices.size}\n")
                    append("• الأجهزة المتصلة والمستجيبة: $onlineCount\n")
                    append("• البوابة الافتراضية (Gateway): ${networkSettings.gatewayIp}\n")
                    append("• خادم الـ DNS: ${networkSettings.dnsPrimary}\n\n")
                    if (abnormal.isNotEmpty()) {
                        append("⚠️ **تنبيه:** تم رصد ${abnormal.size} أجهزة غير مستقرة:\n")
                        abnormal.forEach { append("  - ${it.name} (${it.ipAddress}) على الواجهة ${it.interfaceName}\n") }
                        append("\n💡 التوصية: قم بفحص كابل الشبكة أو تشغيل الأمر `/ping ${abnormal.first().ipAddress}`.\n")
                        append("📞 عند استمرار المشكلة: تواصل مع المهندس راضي العيزري على الرقم 771180895.")
                    } else {
                        append("✅ الشبكة مستقرة تماماً ولا توجد أجهزة متوقفة عن الاستجابة.")
                    }
                }
            }
            q.contains("mikrotik") || q.contains("راوتر") || q.contains("أوامر") -> {
                buildString {
                    append("⚙️ **أوامر MikroTik RouterOS الموصى بها:**\n\n")
                    append("1. فحص جدول عناوين IP والواجهات:\n")
                    append("```bash\n/ip address print\n/interface print\n```\n\n")
                    append("2. إعادة تمكين واجهة Ethernet:\n")
                    append("```bash\n/interface enable ether1\n```\n\n")
                    append("3. رصد العملاء النشطين على DHCP:\n")
                    append("```bash\n/ip dhcp-server lease print\n```\n\n")
                    append("📞 لمزيد من المساعدة المتقدمة في السكربتات: اتصل بالمهندس راضي العيزري (771180895).")
                }
            }
            q.contains("أمان") || q.contains("منفذ") || q.contains("firewall") -> {
                buildString {
                    append("🛡️ **توصيات أمان وحماية الشبكة:**\n\n")
                    append("1. تأكد من إغلاق المنافذ غير المستخدمة (مثل Telnet 23 و FTP 21).\n")
                    append("2. تغيير منفذ إدارة MikroTik API من 8728 إلى منفذ مخصص مشفر 8729 (SSL).\n")
                    append("3. تفعيل جدار الحماية ضد هجمات الـ DoS والـ Port Scanning:\n")
                    append("```bash\n/ip firewall filter add chain=input protocol=tcp psd=21,3s,3,1 action=drop\n```")
                }
            }
            q.contains("تعارض") || q.contains("conflict") || q.contains("ip") -> {
                "💡 **خطوات حل تعارض عناوين IP:**\n\n" +
                "1. تحقق من عدم وجود جهاز يحمل عنوان ثابت (Static IP) مكرر في الشبكة.\n" +
                "2. احذف سجل الـ ARP المؤقت من موجه الأوامر: `arp -d *`.\n" +
                "3. قم بتفعيل خاصية `Add ARP For Leases` في سيرفر MikroTik DHCP لمنع تكرار العناوين.\n\n" +
                "📞 للدعم الميداني: تواصل مع المهندس راضي العيزري على الرقم 771180895."
            }
            else -> {
                "🤖 تلقيت استفسارك بخصوص: \"$query\".\n\n" +
                "بناءً على إعدادات شبكتك الحالية (${networkSettings.networkName} على البوابة ${networkSettings.gatewayIp}):\n" +
                "• يمكنك فحص استجابة أي جهاز فورياً عبر أداة الـ Ping في الشاشة الرئيسية.\n" +
                "• لمزيد من الإجراءات المتقدمة، تأكد من استقرار راوتر MikroTik (${if (isMikroTikConfigured) "متصل" else "غير مهيأ"}).\n\n" +
                "📞 للدعم الفني والهندسي المباشر: اتصل بالمهندس راضي العيزري على الرقم 771180895."
            }
        }

        scope.launch {
            isGenerating = true
            delay(500)
            initialMessages.add(AiChatMessage(sender = "ai", text = responseText))
            isGenerating = false
            listState.animateScrollToItem(initialMessages.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Ultra-Compact AI Header Card - Slim Single Row
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF4F46E5), Color(0xFF06B6D4))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "مساعد شبكتي الذكي (LAN AI)",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "تحليل أعطال MikroTik · م. راضي العيزري (771180895)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xFF10B981).copy(alpha = 0.12f)
                ) {
                    Text(
                        text = "نشط",
                        color = Color(0xFF047857),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }

        // Quick Suggestion Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickPrompts.forEach { prompt ->
                SuggestionChip(
                    onClick = {
                        initialMessages.add(AiChatMessage(sender = "user", text = prompt))
                        generateAiResponse(prompt)
                    },
                    label = { Text(prompt, style = MaterialTheme.typography.labelSmall) },
                    shape = RoundedCornerShape(8.dp),
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                )
            }
        }

        // Messages List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(initialMessages) { msg ->
                val isUser = msg.sender == "user"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    Card(
                        shape = RoundedCornerShape(
                            topStart = 14.dp,
                            topEnd = 14.dp,
                            bottomStart = if (isUser) 14.dp else 2.dp,
                            bottomEnd = if (isUser) 2.dp else 14.dp
                        ),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
                        ),
                        border = if (!isUser) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                        modifier = Modifier.widthIn(max = 320.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isUser) username else "مساعد شبكتي الذكي",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isUser) Color.White.copy(alpha = 0.9f) else MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = msg.timestamp,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isUser) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp
                                ),
                                color = if (isUser) Color.White else MaterialTheme.colorScheme.onSurface
                            )

                            if (!isUser) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    IconButton(
                                        onClick = { clipboardManager.setText(AnnotatedString(msg.text)) },
                                        modifier = Modifier.size(22.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = "نسخ النص",
                                            modifier = Modifier.size(13.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isGenerating) {
                item {
                    Row(
                        modifier = Modifier.padding(start = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "المساعد يحلل بيانات الشبكة...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        // Bottom Input Row - Ultra-Compact & Side-by-Side
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = userInput,
                onValueChange = { userInput = it },
                placeholder = { Text("اسأل الذكاء الاصطناعي أو اطلب المساعدة...", fontSize = 11.5.sp) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
            )

            IconButton(
                onClick = {
                    val text = userInput.trim()
                    if (text.isNotBlank() && !isGenerating) {
                        initialMessages.add(AiChatMessage(sender = "user", text = text))
                        userInput = ""
                        generateAiResponse(text)
                    }
                },
                enabled = userInput.isNotBlank() && !isGenerating,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (userInput.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Icon(
                    imageVector = Icons.Default.Send,
                    contentDescription = "إرسال",
                    tint = if (userInput.isNotBlank()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
