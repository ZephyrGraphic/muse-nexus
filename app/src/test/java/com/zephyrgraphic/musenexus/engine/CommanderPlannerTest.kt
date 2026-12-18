package com.zephyrgraphic.musenexus.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommanderPlannerTest {

    private val workers = listOf(
        CommanderWorker("w1", "A", "Muse Riset", "MUSE", "Riset pasar"),
        CommanderWorker("w2", "B", "DeepSeek Kode", "API", "Arsitek backend")
    )

    @Test
    fun parsesFencedDispatchJsonAndExcludesCommanderSelf() {
        val reply = """
            Baik, saya pecah tugas menjadi 2 bagian paralel.
            ```dispatch
            {
              "summary": "Pembagian riset & implementasi",
              "tasks": [
                {"member": "Komandan", "task": "Jangan pernah dispatch ke diri sendiri"},
                {"member": "Muse Riset", "task": "Analisis 3 kompetitor utama"},
                {"member": "B", "task": "Buat skema SQLite dan endpoint REST"}
              ]
            }
            ```
        """.trimIndent()

        val plan = CommanderPlanner.parseCommanderPlan(reply, workers, commanderAccountId = "cmd1")
        assertTrue(plan is CommanderPlan.Dispatch)
        val dispatch = plan as CommanderPlan.Dispatch
        assertEquals("Pembagian riset & implementasi", dispatch.summary)
        assertEquals(2, dispatch.tasks.size)
        assertEquals("w1", dispatch.tasks[0].targetAccountId)
        assertEquals("w2", dispatch.tasks[1].targetAccountId)
    }

    @Test
    fun parsesInlineMentionDirectivesWithMultiLineBullets() {
        val reply = """
            Rencana kerja ronde 1:
            1. @Muse Riset: Kumpulkan data harga terbaru
               Fokus pada paket Pro dan Enterprise.
            2. @DeepSeek Kode: Tulis benchmark performa query
        """.trimIndent()

        val plan = CommanderPlanner.parseCommanderPlan(reply, workers, commanderAccountId = "cmd1")
        assertTrue(plan is CommanderPlan.Dispatch)
        val dispatch = plan as CommanderPlan.Dispatch
        assertEquals(2, dispatch.tasks.size)
        assertTrue(dispatch.tasks[0].instruction.contains("Enterprise"))
        assertEquals("Tulis benchmark performa query", dispatch.tasks[1].instruction)
    }

    @Test
    fun returnsFinalAnswerWhenNoDispatchDirectivesPresent() {
        val reply = "Halo! Semua hasil tim sudah digabungkan menjadi kesimpulan final."
        val plan = CommanderPlanner.parseCommanderPlan(reply, workers, commanderAccountId = "cmd1")
        assertTrue(plan is CommanderPlan.FinalAnswer)
        assertEquals(reply, (plan as CommanderPlan.FinalAnswer).text)
    }
}
