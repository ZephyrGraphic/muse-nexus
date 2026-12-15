package com.zephyrgraphic.musenexus.protocol

/**
 * Auto-Approve safety guard ported from MAAM:
 * Automatically allows safe read/fetch/search tool permissions while strictly
 * blocking destructive, account-modifying, credential, or financial actions.
 */
object ApprovalSafetyPolicy {

    private val BLOCKED_PATTERNS = listOf(
        "delete", "remove", "rm -", "unlink", "truncate", "drop table", "format",
        "logout", "log out", "sign out", "signout", "deactivate", "close account",
        "payment", "pay ", "checkout", "purchase", "billing", "wallet", "transfer", "withdraw",
        "password", "passwd", "secret", "api_key", "private key", "revoke", "token",
        "hapus", "bayar", "pembayaran", "dompet", "keluar akun", "sandi", "ganti password"
    )

    data class Decision(
        val shouldAutoApprove: Boolean,
        val wireDecision: String,
        val reason: String
    )

    fun evaluate(summary: String, hint: String?, availableDecisions: List<String>): Decision {
        val combined = "${summary.lowercase()} ${(hint ?: "").lowercase()}"
        val hit = BLOCKED_PATTERNS.firstOrNull { combined.contains(it) }
        if (hit != null) {
            return Decision(
                shouldAutoApprove = false,
                wireDecision = "deny",
                reason = "Diblokir demi keamanan (terdeteksi kata sensitif: $hit)"
            )
        }
        val preferred = listOf("allow_once", "allow_session", "allow")
            .firstOrNull { p -> availableDecisions.any { it.equals(p, ignoreCase = true) } }
            ?: "allow_once"
        return Decision(
            shouldAutoApprove = true,
            wireDecision = preferred,
            reason = "Izin aman disetujui otomatis ($preferred)"
        )
    }
}
