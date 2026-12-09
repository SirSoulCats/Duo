package com.sirsoulcats.duo.domain.usecase

import com.sirsoulcats.duo.domain.model.Family
import com.sirsoulcats.duo.domain.repository.FamilyRepository
import javax.inject.Inject

class RefreshFamilyUseCase @Inject constructor(
    private val familyRepository: FamilyRepository,
) {
    suspend operator fun invoke(): Result<Family> = familyRepository.refreshFamily()
}
