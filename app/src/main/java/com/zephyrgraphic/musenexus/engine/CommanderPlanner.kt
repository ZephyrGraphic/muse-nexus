package com.zephyrgraphic.musenexus.engine

import com.zephyrgraphic.musenexus.protocol.MiniJson

/**
 * Pure-Kotlin Commander Dispatch planner & parser (v3.0, ported from MAAM `group_orchestrator.rs`).
 *
 * Lifecycle in RoomMode.COMMANDER (1–3 rounds):
 * 1. Commander receives [buildCommanderInstruction] and breaks the user's goal into worker subtasks.
 * 2. [parseCommanderPlan] extracts either a [CommanderPlan.Dispatch] (fenced JSON/dispatch block
 *    OR `@Member: task` / multi-line bullet fallback) or a direct [CommanderPlan.FinalAnswer].
 * 3. Assigned workers run in parallel (when proxy-safe / native) using [buildWorkerInstruction].
 * 4. Commander receives [buildSynthesisInstruction] to merge outputs into the final answer
 *    or follow up if any worker failed.
 */
data class CommanderWorker(
    val accountId: String,
    val slot: String,
    val displayName: String,
    val providerTag: String,
    val role: String? = null
)

data class CommanderDispatch(
    val targetAccountId: String,
    val targetSlot: String,
    val targetDisplayName: String,
    val instruction: String
)

sealed interface CommanderPlan {
    data class Dispatch(
        val summary: String,
        val tasks: List<CommanderDispatch>
    ) : CommanderPlan

    data class FinalAnswer(val text: String) : CommanderPlan
}

object CommanderPlanner {

    private const val MAX_DISPATCHES_PER_ROUND = 6

    fun slotLabel(index: Int): String =
        if (index in 0..25) ('A' + index).toString() else "M${index + 1}"

    fun buildCommanderInstruction(
        round: Int,
        maxRounds: Int,
        userGoal: String,
        workers: List<CommanderWorker>
    ): String {
        val goalTrim = userGoal.trim()
        if (workers.isEmpty()) return goalTrim

        val firstTag = workers[0].displayName.trim()
        val exampleLines = if (workers.size >= 2) {
            val secondTag = workers[1].displayName.trim()
            "@$firstTag: Tugas spesifik dan output yang diminta untuk $firstTag\n@$secondTag: Tugas spesifik dan output yang diminta untuk $secondTag"
        } else {
            "@$firstTag: Tugas spesifik dan output yang diminta untuk $firstTag"
        }

        val roster = workers.joinToString("\n") { w ->
            val roleSuffix = w.role?.trim()?.takeIf { it.isNotEmpty() }?.let { " (Peran: $it)" }.orEmpty()
            "- @${w.displayName} [Slot ${w.slot} | ${w.providerTag}]$roleSuffix"
        }

        return buildString {
            append("Kamu adalah Komandan Orkestrasi (Ronde $round/$maxRounds). ")
            append("Pecah tujuan pengguna berikut menjadi subtugas paralel untuk anggota tim.\n\n")
            append("Tujuan Pengguna:\n$goalTrim\n\n")
            append("Anggota Tim yang Tersedia:\n$roster\n\n")
            append("Aturan Wajib:\n")
            append("1. Fokus memecah dan membagi tugas ke anggota tim; jangan langsung menulis seluruh hasil akhir sendiri.\n")
            append("2. Tulis 1 baris perintah per anggota dengan format:\n$exampleLines\n")
            append("   (Atau gunakan blok ```dispatch JSON {\"summary\":\"...\",\"tasks\":[{\"member\":\"...\",\"task\":\"...\"}]}\n")
            append("3. Hanya jawab langsung tanpa @-dispatch jika pesan pengguna sekadar sapaan ringan tanpa tugas.")
        }
    }

    fun buildWorkerInstruction(
        commanderName: String,
        userGoal: String,
        subtask: String,
        workerRole: String? = null
    ): String {
        val goalClip = userGoal.trim().take(1200)
        val taskClip = subtask.trim().take(3000)
        return buildString {
            append("Tujuan Utama Tim:\n$goalClip\n\n")
            if (!workerRole.isNullOrBlank()) {
                append("Peranmu: ${workerRole.trim()}\n\n")
            }
            append("Subtugas dari Komandan ($commanderName):\n$taskClip\n\n")
            append("Fokus selesaikan subtugasmu secara lengkap, akurat, dan terstruktur.")
        }
    }

    fun buildSynthesisInstruction(
        round: Int,
        maxRounds: Int,
        userGoal: String,
        results: List<Triple<CommanderWorker, String?, String?>>
    ): String {
        val goalClip = userGoal.trim().take(1000)
        val joined = results.joinToString("\n\n") { (worker, output, error) ->
            val header = "### Hasil @${worker.displayName} [Slot ${worker.slot}]"
            if (!output.isNullOrBlank()) {
                "$header\n${output.trim().take(2800)}"
            } else {
                "$header\n[Gagal dieksekusi: ${error ?: "tidak ada respons"}]"
            }
        }
        val firstName = results.firstOrNull()?.first?.displayName ?: "Anggota"
        val hint = if (round < maxRounds) {
            "Ini evaluasi ronde $round/$maxRounds: jika hasil tim sudah cukup, langsung sintesiskan jawaban final yang lengkap (JANGAN tulis baris `@$firstName:` lagi). " +
                "Hanya jika ada anggota gagal atau informasi krusial kurang, kirim dispatch susulan `@$firstName: tugas tambahan`."
        } else {
            "Batas ronde tercapai ($round/$maxRounds). Langsung gabungkan seluruh hasil tim di atas menjadi jawaban final yang utuh (JANGAN tulis baris `@$firstName:` lagi)."
        }
        return "Tujuan Pengguna:\n$goalClip\n\nLaporan Hasil Tim:\n$joined\n\n$hint"
    }

    /**
     * Parses Commander reply using:
     * Strategy 1: Fenced ```` ```dispatch ```` or ```` ```json ```` block with `{"tasks":[...]}`.
     * Strategy 2: Inline `@Member: task` / numbered bullet directives (supporting multi-line body).
     * Never dispatches back to [commanderAccountId]; deduplicates targets; caps at 6 tasks.
     */
    fun parseCommanderPlan(
        reply: String,
        workers: List<CommanderWorker>,
        commanderAccountId: String
    ): CommanderPlan {
        val trimmed = reply.trim()
        if (trimmed.isEmpty() || workers.isEmpty()) {
            return CommanderPlan.FinalAnswer(trimmed)
        }

        // Strategy 1: Fenced JSON/dispatch block
        val fenced = extractDispatchFencedBlock(trimmed)
        if (fenced != null) {
            val (beforeFence, jsonBlock) = fenced
            val parsedObj = MiniJson.parseOrNull(jsonBlock)?.asObj()
            val rawTasks = parsedObj?.arr("tasks")?.items
            if (!rawTasks.isNullOrEmpty()) {
                val dispatches = mutableListOf<CommanderDispatch>()
                val seenIds = mutableSetOf<String>()
                for (item in rawTasks) {
                    if (dispatches.size >= MAX_DISPATCHES_PER_ROUND) break
                    val obj = item.asObj() ?: continue
                    val memberName = obj.str("member") ?: obj.str("target") ?: obj.str("name") ?: continue
                    val taskText = (obj.str("task") ?: obj.str("instruction") ?: obj.str("prompt"))?.trim().orEmpty()
                    if (taskText.isEmpty()) continue
                    val worker = matchWorker(memberName, workers, commanderAccountId, allowBareSlot = true) ?: continue
                    if (!seenIds.add(worker.accountId)) continue
                    dispatches.add(
                        CommanderDispatch(
                            targetAccountId = worker.accountId,
                            targetSlot = worker.slot,
                            targetDisplayName = worker.displayName,
                            instruction = taskText
                        )
                    )
                }
                if (dispatches.isNotEmpty()) {
                    val summary = parsedObj.str("summary")?.trim()?.takeIf { it.isNotEmpty() }
                        ?: beforeFence.trim().takeIf { it.isNotEmpty() }
                        ?: "Komandan membagi ${dispatches.size} subtugas ke tim."
                    return CommanderPlan.Dispatch(summary = summary, tasks = dispatches)
                }
            }
        }

        // Strategy 2: Inline `@Member: task` directives (with multi-line continuation support)
        val summaryLines = mutableListOf<String>()
        val dispatches = mutableListOf<CommanderDispatch>()
        val seenIds = mutableSetOf<String>()
        var currentWorker: CommanderWorker? = null
        val currentBody = StringBuilder()

        fun flushCurrent() {
            val w = currentWorker ?: return
            val body = currentBody.toString().trim()
            if (body.isNotEmpty() && dispatches.size < MAX_DISPATCHES_PER_ROUND && seenIds.add(w.accountId)) {
                dispatches.add(
                    CommanderDispatch(
                        targetAccountId = w.accountId,
                        targetSlot = w.slot,
                        targetDisplayName = w.displayName,
                        instruction = body
                    )
                )
            }
            currentWorker = null
            currentBody.setLength(0)
        }

        for (rawLine in trimmed.lines()) {
            val directive = parseDirectiveLine(rawLine, workers, commanderAccountId)
            if (directive != null) {
                flushCurrent()
                currentWorker = directive.first
                if (directive.second.isNotEmpty()) {
                    currentBody.append(directive.second)
                }
            } else if (currentWorker != null) {
                val lineTrim = rawLine.trim()
                if (lineTrim.isNotEmpty()) {
                    if (currentBody.isNotEmpty()) currentBody.append('\n')
                    currentBody.append(lineTrim)
                }
            } else if (rawLine.isNotBlank()) {
                summaryLines.add(rawLine.trim())
            }
        }
        flushCurrent()

        if (dispatches.isNotEmpty()) {
            val summary = summaryLines.joinToString("\n").trim()
                .ifEmpty { "Komandan membagi ${dispatches.size} subtugas ke tim." }
            return CommanderPlan.Dispatch(summary = summary, tasks = dispatches)
        }

        return CommanderPlan.FinalAnswer(trimmed)
    }

    private fun extractDispatchFencedBlock(reply: String): Pair<String, String>? {
        val candidates = mutableListOf<Triple<Int, String, String>>()
        var offset = 0
        while (true) {
            val start = reply.indexOf("```", offset)
            if (start < 0) break
            val nl = reply.indexOf('\n', start + 3)
            if (nl < 0) break
            val lang = reply.substring(start + 3, nl).trim().lowercase()
            val end = reply.indexOf("```", nl + 1)
            if (end < 0) break
            val block = reply.substring(nl + 1, end).trim()
            candidates.add(Triple(start, lang, block))
            offset = end + 3
        }
        val chosen = candidates.firstOrNull { it.second == "dispatch" }
            ?: candidates.firstOrNull { (it.second == "json" || it.second.isEmpty()) && it.third.contains("\"tasks\"") }
            ?: return null
        return reply.substring(0, chosen.first) to chosen.third
    }

    private fun parseDirectiveLine(
        rawLine: String,
        workers: List<CommanderWorker>,
        commanderAccountId: String
    ): Pair<CommanderWorker, String>? {
        val afterList = stripListPrefix(rawLine)
        val s = afterList.trimStart('*', '_', '`', ' ')
        if (!s.startsWith("@") && !s.startsWith("Slot ", ignoreCase = true)) return null

        val colonIdx = listOf(s.indexOf(':'), s.indexOf('：')).filter { it >= 0 }.minOrNull() ?: return null
        val before = s.substring(0, colonIdx).trim().trimEnd('*', '_', '`', ' ')
        if (before.isEmpty() || before.length > 96 || before.any { it in ",.!?" }) return null

        val worker = matchWorker(before, workers, commanderAccountId, allowBareSlot = false) ?: return null
        val after = s.substring(colonIdx + 1).trimStart('*', '_', '`', ' ').trim()
        return worker to after
    }

    private fun stripListPrefix(line: String): String {
        var s = line.trimStart()
        while (true) {
            val before = s
            for (marker in listOf("- ", "* ", "• ")) {
                if (s.startsWith(marker)) s = s.removePrefix(marker).trimStart()
            }
            val digits = s.takeWhile { it.isDigit() }
            if (digits.length in 1..2 && s.length > digits.length) {
                val sep = s[digits.length]
                if (sep == '.' || sep == ')') {
                    s = s.substring(digits.length + 1).trimStart()
                }
            }
            if (s == before) break
        }
        return s
    }

    private fun matchWorker(
        rawName: String,
        workers: List<CommanderWorker>,
        commanderAccountId: String,
        allowBareSlot: Boolean
    ): CommanderWorker? {
        val trimmed = rawName.trim().trim('*', '_', '`', ' ')
        if (trimmed.isEmpty()) return null
        val hasAt = trimmed.startsWith("@")
        val clean = trimmed.removePrefix("@").trim()
        if (clean.isEmpty()) return null
        val baseCandidate = stripTrailingParens(clean)
        val eligible = workers.filter { it.accountId != commanderAccountId }
        if (eligible.isEmpty()) return null

        // 1. Exact displayName match
        eligible.firstOrNull {
            it.displayName.trim().equals(clean, ignoreCase = true) ||
                it.displayName.trim().equals(baseCandidate, ignoreCase = true)
        }?.let { return it }

        // 2. Slot match (@A, Slot A, or bare A when allowed in JSON)
        val slotCandidate = when {
            baseCandidate.startsWith("Slot ", ignoreCase = true) -> baseCandidate.substring(5).trim()
            hasAt || allowBareSlot -> baseCandidate
            else -> null
        }
        if (!slotCandidate.isNullOrEmpty()) {
            eligible.firstOrNull { it.slot.equals(slotCandidate, ignoreCase = true) }?.let { return it }
        }

        // 3. Unique prefix match (>= 2 chars)
        val lower = baseCandidate.lowercase()
        if (lower.length >= 2) {
            val prefixHits = eligible.filter { it.displayName.trim().lowercase().startsWith(lower) }
            if (prefixHits.size == 1) return prefixHits.first()
        }
        return null
    }

    private fun stripTrailingParens(raw: String): String {
        val t = raw.trim()
        for ((open, close) in listOf('(' to ')', '[' to ']')) {
            if (t.endsWith(close)) {
                val idx = t.lastIndexOf(open)
                if (idx > 0) {
                    val prefix = t.substring(0, idx).trim()
                    if (prefix.isNotEmpty()) return prefix
                }
            }
        }
        return t
    }
}
