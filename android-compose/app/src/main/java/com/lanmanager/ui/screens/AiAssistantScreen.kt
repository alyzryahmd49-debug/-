package com.lanmanager.ui.screens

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanmanager.model.DeviceStatus
import com.lanmanager.model.NetworkDevice
import com.lanmanager.model.NetworkSettings
import com.lanmanager.ui.components.AppCard
import com.lanmanager.ui.components.LiveConnectionBadge
import com.lanmanager.ui.theme.BrandTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AiChatMessage(
    val id: String = System.currentTimeMillis().toString(),
    val sender: String,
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
    val sem = BrandTheme.colors

    var userInput by remember { mutableStateOf("") }
    var isGenerating by remember { mutableStateOf(false) }
    var copiedMessageId by remember { mutableStateOf<String?>(null) }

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
            delay(450)
            initialMessages.add(AiChatMessage(sender = "ai", text = responseText))
            isGenerating = false
            listState.animateScrollToItem(initialMessages.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Refined Header Card
        AppCard(cornerRadius = 16.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(BrandTheme.GradientStart, BrandTheme.GradientMid, BrandTheme.GradientEnd)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "مساعد شبكتي الذكي",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Text(
                        text = "تحليل أعطال MikroTik · م. راضي العيزري (771180895)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                LiveConnectionBadge(isOnline = true, onlineLabel = "جاهز")
            }
        }

        // Quick Prompts Horizontal Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            quickPrompts.forEach { prompt ->
                Surface(
                    shape = RoundedCornerShape(11.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .clip(RoundedCornerShape(11.dp))
                        .clickable {
                            if (!isGenerating) {
                                initialMessages.add(AiChatMessage(sender = "user", text = prompt))
                                generateAiResponse(prompt)
                            }
                        }
                ) {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        maxLines = 1
                    )
                }
            }
        }

        // Messages Feed
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(initialMessages, key = { it.id }) { msg ->
                val isUser = msg.sender == "user"
                val isCopied = copiedMessageId == msg.id

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
                    verticalAlignment = Alignment.Bottom
                ) {
                    if (!isUser) {
                        Box(
                            modifier = Modifier
                                .padding(end = 6.dp, bottom = 2.dp)
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Psychology,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    val bubbleShape = RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (isUser) 16.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 16.dp
                    )

                    Surface(
                        shape = bubbleShape,
                        color = if (isUser) Color.Transparent else MaterialTheme.colorScheme.surface,
                        border = if (!isUser) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                        modifier = Modifier
                            .widthIn(max = 310.dp)
                            .then(
                                if (isUser) {
                                    Modifier
                                        .clip(bubbleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(BrandTheme.GradientStart, BrandTheme.GradientMid)
                                            )
                                        )
                                } else Modifier
                            )
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isUser) username else "مساعد شبكتي",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isUser) Color.White.copy(alpha = 0.92f) else MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = msg.timestamp,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isUser) Color.White.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp
                                )
                            }

                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.5.sp,
                                    lineHeight = 19.sp
                                ),
                                color = if (isUser) Color.White else MaterialTheme.colorScheme.onSurface
                            )

                            if (!isUser) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = {
                                            clipboardManager.setText(AnnotatedString(msg.text))
                                            copiedMessageId = msg.id
                                            scope.launch {
                                                delay(1800)
                                                if (copiedMessageId == msg.id) copiedMessageId = null
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        modifier = Modifier.height(26.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                                            contentDescription = "نسخ النص",
                                            modifier = Modifier.size(13.dp),
                                            tint = if (isCopied) sem.success else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (isCopied) "تم النسخ" else "نسخ",
                                            fontSize = 10.5.sp,
                                            color = if (isCopied) sem.success else MaterialTheme.colorScheme.onSurfaceVariant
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
                        modifier = Modifier.padding(start = 34.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "جارٍ تحليل بيانات الشبكة وإعداد الرد...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Bottom Composer Row
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = userInput,
                    onValueChange = { userInput = it },
                    placeholder = { Text("اسأل المساعد أو اطلب أوامر MikroTik...", fontSize = 12.5.sp) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                )

                val canSend = userInput.isNotBlank() && !isGenerating
                IconButton(
                    onClick = {
                        val text = userInput.trim()
                        if (text.isNotBlank() && !isGenerating) {
                            initialMessages.add(AiChatMessage(sender = "user", text = text))
                            userInput = ""
                            generateAiResponse(text)
                        }
                    },
                    enabled = canSend,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (canSend) Brush.linearGradient(listOf(BrandTheme.GradientStart, BrandTheme.GradientEnd))
                            else Brush.linearGradient(listOf(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.surfaceVariant))
                        )
                ) {
                    Icon(
                        imageVector = Icons.Default.Send,
                        contentDescription = "إرسال",
                        tint = if (canSend) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
