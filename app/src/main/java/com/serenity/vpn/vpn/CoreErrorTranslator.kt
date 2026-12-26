package com.serenity.vpn.vpn

import java.util.Locale

/**
 * Translates raw `sing-box` / `libbox` error strings into clear diagnostic categories
 * and EN/RU explanations for the step-by-step diagnostics view (`P2-03`).
 */
enum class DiagnosticErrorKind {
    DPI_CUT,
    TLS_OR_CLOCK,
    SUBSCRIPTION_403,
    NO_NETWORK,
    CONFIG_INVALID,
    UNKNOWN,
}

data class DiagnosticHint(
    val kind: DiagnosticErrorKind,
    val messageEn: String,
    val messageRu: String,
)

object CoreErrorTranslator {
    fun classify(rawError: String?): DiagnosticHint {
        val lower = rawError.orEmpty().lowercase(Locale.ROOT)
        return when {
            lower.contains("403") || lower.contains("forbidden") || lower.contains("unauthorized") -> DiagnosticHint(
                kind = DiagnosticErrorKind.SUBSCRIPTION_403,
                messageEn = "subscription error (403 / access denied)",
                messageRu = "ошибка подписки (403 / доступ запрещён)",
            )
            lower.contains("x509") || lower.contains("certificate") || lower.contains("expired") || lower.contains("not yet valid") -> DiagnosticHint(
                kind = DiagnosticErrorKind.TLS_OR_CLOCK,
                messageEn = "certificate expired or device clock is wrong",
                messageRu = "истёк сертификат или сбиты часы устройства",
            )
            lower.contains("connection reset") || lower.contains("broken pipe") || lower.contains("eof") || lower.contains("tls handshake timeout") -> DiagnosticHint(
                kind = DiagnosticErrorKind.DPI_CUT,
                messageEn = "connection dropped or blocked by dpi",
                messageRu = "соединение обрезано dpi или провайдером",
            )
            lower.contains("network is unreachable") || lower.contains("no route to host") || lower.contains("enonet") || lower.contains("offline") -> DiagnosticHint(
                kind = DiagnosticErrorKind.NO_NETWORK,
                messageEn = "no active network connection",
                messageRu = "нет активного подключения к сети",
            )
            lower.contains("decode config") || lower.contains("invalid config") || lower.contains("unknown field") -> DiagnosticHint(
                kind = DiagnosticErrorKind.CONFIG_INVALID,
                messageEn = "invalid core configuration",
                messageRu = "некорректная конфигурация ядра",
            )
            else -> DiagnosticHint(
                kind = DiagnosticErrorKind.UNKNOWN,
                messageEn = "connection error",
                messageRu = "ошибка соединения",
            )
        }
    }
}
