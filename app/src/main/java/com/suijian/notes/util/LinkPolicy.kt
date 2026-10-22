package com.suijian.notes.util

import android.net.Uri
import java.util.Locale

/**
 * Link policy for rendered Markdown. Only schemes that are safe to hand to the system are allowed.
 * Anything else (javascript:, data:, file:, intent:, content:, unknown schemes) is rejected.
 */
object LinkPolicy {
    private val allowedSchemes = setOf("http", "https", "mailto")

    sealed interface Result {
        data class Open(val uri: String) : Result
        data class InternalAttachment(val attachmentId: String) : Result
        data class Rejected(val reason: String) : Result
    }

    fun resolve(raw: String): Result {
        val value = raw.trim()
        if (value.isEmpty()) return Result.Rejected("链接为空")
        if (value.startsWith("attachment:", ignoreCase = true)) {
            val id = value.substringAfter(':').trim()
            return if (id.isEmpty()) Result.Rejected("附件链接无效") else Result.InternalAttachment(id)
        }
        // Relative links are not meaningful inside a local note; reject rather than guess a host.
        val uri = runCatching { Uri.parse(value) }.getOrNull()
            ?: return Result.Rejected("链接格式无效")
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
            ?: return Result.Rejected("仅支持以 http://、https:// 或 mailto: 开头的链接")
        if (scheme !in allowedSchemes) {
            return Result.Rejected("出于安全考虑，不支持打开 $scheme: 链接")
        }
        if ((scheme == "http" || scheme == "https") && uri.host.isNullOrBlank()) {
            return Result.Rejected("链接缺少有效地址")
        }
        return Result.Open(value)
    }
}
