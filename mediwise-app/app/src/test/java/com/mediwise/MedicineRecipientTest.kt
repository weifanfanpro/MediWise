package com.mediwise

import com.mediwise.data.model.FamilyRelation
import com.mediwise.data.model.buildMedicineRecipients
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MedicineRecipientTest {

    @Test
    fun recipients_includeSelfAndAcceptedPartnersInBothDirections() {
        val relations = listOf(
            FamilyRelation(id = 1, ownerUserId = "me", memberUserId = "mom", status = "accepted", nickName = "妈妈"),
            FamilyRelation(id = 2, ownerUserId = "dad", memberUserId = "me", status = "accepted", nickName = "爸爸"),
            FamilyRelation(id = 3, ownerUserId = "me", memberUserId = "stranger", status = "pending", nickName = "陌生人")
        )

        val options = buildMedicineRecipients("me", relations)

        assertEquals(listOf(null, "mom", "dad"), options.map { it.userId })
        assertEquals(listOf("我自己", "妈妈", "爸爸"), options.map { it.label })
    }

    @Test
    fun recipients_deduplicateAndNeverIncludeSelf() {
        val relations = listOf(
            FamilyRelation(id = 1, ownerUserId = "me", memberUserId = "me", status = "accepted", nickName = "自己"),
            FamilyRelation(id = 2, ownerUserId = "me", memberUserId = "sis", status = "accepted", nickName = "姐姐"),
            FamilyRelation(id = 3, ownerUserId = "sis", memberUserId = "me", status = "accepted", nickName = "姐姐")
        )

        val options = buildMedicineRecipients("me", relations)

        assertEquals(2, options.size)
        assertEquals("sis", options[1].userId)
        assertTrue(options.none { it.userId == "me" })
    }

    @Test
    fun recipients_fallbackLabelWhenNicknameBlank() {
        val relations = listOf(
            FamilyRelation(id = 1, ownerUserId = "me", memberUserId = "u2", status = "accepted", nickName = " ")
        )
        assertEquals("家人", buildMedicineRecipients("me", relations)[1].label)
    }
}
