package com.sirsoulcats.duo.domain.usecase

import com.sirsoulcats.duo.domain.model.DuoErrorKind
import com.sirsoulcats.duo.domain.model.DuoException
import com.sirsoulcats.duo.domain.model.Family
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FamilyMembershipVerifierTest {

    private val family = Family(
        id = "duo-family",
        name = "Duo",
        memberUids = listOf("uid-one", "uid-two"),
    )

    @Test
    fun `member of complete family passes`() {
        val result = FamilyMembershipVerifier.verify(family, "uid-one")

        assertTrue(result.isSuccess)
        assertEquals(family, result.getOrNull())
    }

    @Test
    fun `missing family document is not found`() {
        val result = FamilyMembershipVerifier.verify(null, "uid-one")

        assertEquals(DuoErrorKind.NOT_FOUND, (result.exceptionOrNull() as DuoException).kind)
    }

    @Test
    fun `family with one member is rejected`() {
        val result = FamilyMembershipVerifier.verify(family.copy(memberUids = listOf("uid-one")), "uid-one")

        assertEquals(DuoErrorKind.ACCESS_DENIED, (result.exceptionOrNull() as DuoException).kind)
    }

    @Test
    fun `family with three members is rejected`() {
        val extended = family.copy(memberUids = listOf("uid-one", "uid-two", "uid-three"))
        val result = FamilyMembershipVerifier.verify(extended, "uid-one")

        assertEquals(DuoErrorKind.ACCESS_DENIED, (result.exceptionOrNull() as DuoException).kind)
    }

    @Test
    fun `duplicate uids do not make a complete family`() {
        val duplicated = family.copy(memberUids = listOf("uid-one", "uid-one"))
        val result = FamilyMembershipVerifier.verify(duplicated, "uid-one")

        assertEquals(DuoErrorKind.ACCESS_DENIED, (result.exceptionOrNull() as DuoException).kind)
    }

    @Test
    fun `foreign uid is rejected`() {
        val result = FamilyMembershipVerifier.verify(family, "uid-three")

        assertEquals(DuoErrorKind.ACCESS_DENIED, (result.exceptionOrNull() as DuoException).kind)
    }
}
