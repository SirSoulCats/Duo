package app.duo.home.domain.repository

import app.duo.home.data.model.SavedLink

interface DashboardRepository {
    suspend fun updateLink(familyId: String, link: SavedLink): Result<Unit>
}
