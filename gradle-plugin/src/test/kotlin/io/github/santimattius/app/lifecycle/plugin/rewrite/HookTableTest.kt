package io.github.santimattius.app.lifecycle.plugin.rewrite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class HookTableTest {

    @Test
    fun defaultTableHasThirtyEightRulesGroupedByReceiverKind() {
        val rules = HookTable.default().rules
        assertEquals(38, rules.size)
        assertEquals(6, rules.count { it.receiverOwner == "android/content/Context" })
        assertEquals(14, rules.count { it.receiverOwner == "android/app/Activity" })
        assertEquals(5, rules.count { it.receiverOwner == "androidx/fragment/app/Fragment" })
        assertEquals(5, rules.count { it.receiverOwner == "android/app/Fragment" })
        assertEquals(8, rules.count { it.receiverOwner == "android/app/PendingIntent" })
    }

    @Test
    fun parsesRulesIgnoringCommentsAndBlankLines() {
        val table = HookTable.parse(
            """
            # comment

            android/content/Context startActivity (Landroid/content/Intent;)V h/Hooks startActivity (Landroid/content/Context;Landroid/content/Intent;Ljava/lang/String;Ljava/lang/String;)V
            """.trimIndent(),
        )
        assertEquals(1, table.rules.size)
        assertEquals("h/Hooks", table.rules.single().hookOwner)
    }

    @Test
    fun rejectsMalformedLines() {
        try {
            HookTable.parse("only three columns here")
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!, e.message!!.contains("line 1"))
        }
    }

    @Test
    fun rejectsAHookDescriptorThatIsNotTheOriginalPlusReceiverAndTwoStrings() {
        try {
            HookTable.parse("a/Recv m (I)V h/Hooks m (La/Recv;I)V")
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!, e.message!!.contains("descriptor"))
        }
    }

    @Test
    fun findsCandidatesByMethodNameAndDescriptor() {
        val table = HookTable.default()
        val owners = table.candidates("startActivity", "(Landroid/content/Intent;)V").map { it.receiverOwner }
        assertEquals(listOf("android/content/Context", "androidx/fragment/app/Fragment", "android/app/Fragment"), owners)
        assertTrue(table.candidates("startActivity", "(Ljava/lang/String;)V").isEmpty())
    }

    @Test
    fun rejectsDuplicateReceiverNameDescriptorRows() {
        val row = "a/Recv m (I)V h/Hooks m (La/Recv;ILjava/lang/String;Ljava/lang/String;)V"
        try {
            HookTable.parse("$row\n$row")
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!, e.message!!.contains("duplicate"))
        }
    }

    @Test
    fun rejectsMalformedOriginalDescriptors() {
        for (bad in listOf("(Lfoo)V", "I)V", "(I", "()", "(I)Vx", "(Q)V")) {
            try {
                HookTable.parse("a/Recv m $bad h/Hooks m (La/Recv;Ljava/lang/String;Ljava/lang/String;)V")
                fail("expected IllegalArgumentException for $bad")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message!!, e.message!!.contains("line 1"))
            }
        }
    }

    @Test
    fun defaultTableIsACachedSingleton() {
        assertTrue(HookTable.default() === HookTable.default())
    }
}
