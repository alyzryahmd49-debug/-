package com.lanmanager.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MediaUtils {
    private const val MAX_BASE64_IMAGE_BYTES = 380_000
    const val MAX_ATTACHMENT_BYTES = 420_000

    fun decodeBase64BitmapSafe(base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        return runCatching {
            val clean = if (base64.contains(",")) base64.substringAfter(",") else base64
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            if (bytes.isEmpty()) return null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    fun compressImageUriToBase64(
        context: Context,
        uri: Uri,
        maxDimension: Int = 720,
        initialQuality: Int = 60
    ): String? {
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            var sampleSize = 1
            while (boundsOpts.outWidth / sampleSize > maxDimension * 2 ||
                boundsOpts.outHeight / sampleSize > maxDimension * 2
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val original = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val scaled = if (original.width > maxDimension || original.height > maxDimension) {
                val ratio = minOf(
                    maxDimension.toFloat() / original.width.toFloat(),
                    maxDimension.toFloat() / original.height.toFloat()
                )
                val w = (original.width * ratio).toInt().coerceAtLeast(1)
                val h = (original.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(original, w, h, true)
            } else {
                original
            }

            val baos = ByteArrayOutputStream()
            var quality = initialQuality
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            while (baos.size() > MAX_BASE64_IMAGE_BYTES && quality > 20) {
                baos.reset()
                quality -= 10
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            }

            if (scaled !== original) {
                original.recycle()
            }

            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }

    fun getFileName(context: Context, uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && cursor.moveToFirst()) {
                    cursor.getString(nameIndex)
                } else null
            } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "ملف مرفق"
        }.getOrDefault("ملف مرفق")
    }

    fun readSmallFileToBase64(context: Context, uri: Uri): Result<Pair<String, String>> {
        return runCatching {
            val fileName = getFileName(context, uri)
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw Exception("تعذر قراءة الملف المحدد")
            if (bytes.isEmpty()) throw Exception("الملف فارغ")
            if (bytes.size > MAX_ATTACHMENT_BYTES) {
                throw Exception("حجم الملف أكبر من الحد المسموح (400 كيلوبايت)")
            }
            fileName to Base64.encodeToString(bytes, Base64.NO_WRAP)
        }
    }

    fun encodeFileBytesToBase64(bytes: ByteArray): String? {
        if (bytes.isEmpty() || bytes.size > MAX_ATTACHMENT_BYTES) return null
        return runCatching {
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        }.getOrNull()
    }

    fun formatDuration(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        val mins = safe / 60
        val secs = safe % 60
        return String.format(Locale.US, "%d:%02d", mins, secs)
    }

    fun formatMessageDateTime(timeMs: Long, fallback: String = ""): String {
        if (timeMs <= 0L) return fallback
        return runCatching {
            val sdfDate = SimpleDateFormat("yyyy/MM/dd", Locale.US)
            val today = sdfDate.format(Date())
            val msgDate = sdfDate.format(Date(timeMs))
            val timeStr = SimpleDateFormat("hh:mm a", Locale.US).format(Date(timeMs))
            if (msgDate == today) timeStr else "$msgDate $timeStr"
        }.getOrDefault(fallback)
    }

    fun formatDayHeader(timeMs: Long): String {
        if (timeMs <= 0L) return ""
        return runCatching {
            val sdfKey = SimpleDateFormat("yyyyMMdd", Locale.US)
            val now = System.currentTimeMillis()
            val msgKey = sdfKey.format(Date(timeMs))
            val todayKey = sdfKey.format(Date(now))
            val yesterdayKey = sdfKey.format(Date(now - 86_400_000L))
            when (msgKey) {
                todayKey -> "اليوم"
                yesterdayKey -> "أمس"
                else -> SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date(timeMs))
            }
        }.getOrDefault("")
    }

    fun formatLastSeen(timeMs: Long, isOnline: Boolean): String {
        val now = System.currentTimeMillis()
        if (isOnline && timeMs > 0L && now - timeMs < 120_000L) {
            return "متصل الآن"
        }
        if (timeMs <= 0L) return "غير متصل حالياً"
        val diffMin = ((now - timeMs) / 60_000L).coerceAtLeast(0L)
        return when {
            diffMin < 1L -> "آخر ظهور: قبل لحظات"
            diffMin < 60L -> "آخر ظهور: قبل $diffMin دقيقة"
            diffMin < 1440L -> {
                val hours = diffMin / 60L
                "آخر ظهور: قبل $hours ساعة"
            }
            else -> "آخر ظهور: ${SimpleDateFormat("yyyy/MM/dd hh:mm a", Locale.US).format(Date(timeMs))}"
        }
    }
}
