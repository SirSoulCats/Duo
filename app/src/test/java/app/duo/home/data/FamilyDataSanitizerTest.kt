package app.duo.home.data

import app.duo.home.data.maintenance.FamilyDataSanitizer
import app.duo.home.data.maintenance.FamilyDataSanitizer.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Чистая логика санитайзера: кого считать фейком, что удалять, что чинить. Фикстуры — partnerA (я) и partnerB (она). */
class FamilyDataSanitizerTest {
    private val me = "partnerA"
    private val her = "partnerB"
    private val members = listOf(me, her)
    private val fakes = setOf("dev-partner")

    @Test
    fun `fake uid markers, never myself`() {
        assertTrue(FamilyDataSanitizer.isFakeUid("dev-partner", me))
        assertTrue(FamilyDataSanitizer.isFakeUid("demo-123", me))
        assertTrue(FamilyDataSanitizer.isFakeUid("FakeUser", me))
        assertFalse(FamilyDataSanitizer.isFakeUid(her, me))
        assertFalse(FamilyDataSanitizer.isFakeUid("alice-fake", "alice-fake"))
        assertFalse(FamilyDataSanitizer.isFakeUid("", me))
    }

    @Test
    fun `real partner named like the test account stays if she is in memberUids`() {
        val data = mapOf("displayName" to "Алиса", "email" to "real@mail.ru")
        assertFalse(FamilyDataSanitizer.isFakeMember(her, data, me, members))
        // ...а вне списка участников такой профиль — фантом.
        assertTrue(FamilyDataSanitizer.isFakeMember("ghost", data, me, members))
        // Тестовый телефон / почта выдают фейк даже с обычным uid.
        assertTrue(FamilyDataSanitizer.isFakeMember("x1", mapOf("devices" to listOf(mapOf("deviceId" to "dev-partner-phone"))), me, listOf(me, "x1")))
        assertTrue(FamilyDataSanitizer.isFakeMember("x2", mapOf("email" to "test-partner@duo.local"), me, listOf(me, "x2")))
        assertFalse(FamilyDataSanitizer.isFakeMember(me, mapOf("displayName" to "Алиса"), me, emptyList()))
    }

    @Test
    fun `demo docs are deleted, real docs with orphan refs are repaired`() {
        assertEquals(Verdict.Delete, FamilyDataSanitizer.classify("demo-milk", mapOf("name" to "Молоко"), fakes, me))
        assertEquals(Verdict.Delete, FamilyDataSanitizer.classify("abc", mapOf("createdByUid" to "dev-partner"), fakes, me))
        assertEquals(Verdict.Delete, FamilyDataSanitizer.classify("abc", mapOf("addedByUid" to "dev-partner"), fakes, me))
        assertEquals(Verdict.Delete, FamilyDataSanitizer.classify("poke1", mapOf("fromUid" to "dev-partner", "toUid" to me), fakes, me))
        assertEquals(Verdict.Keep, FamilyDataSanitizer.classify("abc", mapOf("createdByUid" to her, "assigneeUid" to me), fakes, me))

        val task = FamilyDataSanitizer.classify("t1", mapOf("createdByUid" to me, "assigneeUid" to "dev-partner", "nudgedByUid" to "dev-partner", "nudgedAt" to 5L), fakes, me)
        assertEquals(Verdict.Repair(mapOf("assigneeUid" to "", "nudgedByUid" to "", "nudgedAt" to null)), task)

        val expense = FamilyDataSanitizer.classify("e1", mapOf("createdByUid" to her, "paidByUid" to "dev-partner"), fakes, me)
        assertEquals(Verdict.Repair(mapOf("paidByUid" to me)), expense)
    }

    @Test
    fun `nothing to do without fakes`() {
        assertEquals(Verdict.Keep, FamilyDataSanitizer.classify("abc", mapOf("createdByUid" to her), emptySet(), me))
        assertTrue(FamilyDataSanitizer.Report().isEmpty)
        assertEquals(3, FamilyDataSanitizer.Report(deletedProfiles = 1, deletedDocs = 1, repairedDocs = 1).total)
    }
}
