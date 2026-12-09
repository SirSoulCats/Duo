package com.sirsoulcats.duo.domain.usecase

import com.sirsoulcats.duo.domain.model.Family
import com.sirsoulcats.duo.domain.repository.FamilyRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveFamilyUseCase @Inject constructor(
    private val familyRepository: FamilyRepository,
) {
    operator fun invoke(): Flow<Result<Family>> = familyRepository.observeFamily()
}
