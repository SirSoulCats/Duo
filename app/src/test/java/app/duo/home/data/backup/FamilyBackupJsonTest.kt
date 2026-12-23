package app.duo.home.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FamilyBackupJsonTest {

    @Test
    fun `encode decode round trip keeps documents and ids`() {
        val collections = mapOf(
            "tasks" to listOf(
                "t1" to mapOf<String, Any?>("title" to "Купить молоко", "done" to false, "dueDate" to 1_700_000_000_000L, "priority" to 2L),
                "t2" to mapOf<String, Any?>("title" to "Оплатить ЖКХ", "done" to true, "tags" to listOf("дом", "счета"), "note" to null),
            ),
            "shoppingItems" to listOf(
                "s1" to mapOf<String, Any?>("name" to "Хлеб", "quantity" to 1.5, "checked" to false),
            ),
            "empty" to emptyList(),
        )
        val json = FamilyBackup.encode(
            familyName = "Наш дом",
            relationshipStartDate = "2024-05-01",
            collections = collections,
            exportedAt = 1234567890L,
        )

        val decoded = FamilyBackup.decode(json)
        assertEquals("Наш дом", decoded.familyName)
        assertEquals("2024-05-01", decoded.relationshipStartDate)

        val tasks = decoded.collections.getValue("tasks").docs.toMap()
        assertEquals(2, tasks.size)
        assertEquals("Купить молоко", tasks.getValue("t1")["title"])
        assertEquals(false, tasks.getValue("t1")["done"])
        assertEquals(1_700_000_000_000L, tasks.getValue("t1")["dueDate"])
        assertEquals(listOf("дом", "счета"), tasks.getValue("t2")["tags"])
        assertEquals(null, tasks.getValue("t2")["note"])

        val shop = decoded.collections.getValue("shoppingItems").docs.toMap()
        assertEquals(1.5, shop.getValue("s1")["quantity"])
        assertTrue(decoded.collections.getValue("empty").docs.isEmpty())
    }

    @Test
    fun `decode rejects foreign files`() {
        assertThrows(IllegalArgumentException::class.java) { FamilyBackup.decode("{\"hello\":\"world\"}") }
        assertThrows(IllegalArgumentException::class.java) { FamilyBackup.decode("not json at all") }
        assertThrows(IllegalArgumentException::class.java) { FamilyBackup.decode("{\"duoBackup\":1}") }
    }

    @Test
    fun `decode rejects newer backup version`() {
        val json = """{"duoBackup":99,"family":{},"collections":{}}"""
        val e = assertThrows(IllegalArgumentException::class.java) { FamilyBackup.decode(json) }
        assertTrue(e.message!!.contains("99"))
    }

    @Test
    fun `value conversion keeps numbers strings and lists`() {
        val original = mapOf<String, Any?>(
            "s" to "строка",
            "l" to 42L,
            "d" to 3.25,
            "b" to true,
            "n" to null,
            "list" to listOf(1L, "two", false),
            "map" to mapOf("inner" to 7L),
        )
        val json = FamilyBackup.encode("f", null, mapOf("docs" to listOf("id1" to original)), 1L)
        val back = FamilyBackup.decode(json).collections.getValue("docs").docs.single().second
        assertEquals(original, back)
    }
}
