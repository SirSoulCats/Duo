// Стабы для LinkSorter: реальные классы тянут DataStore/Hilt — для CPU-бенчмарка не нужны.
package app.duo.home.data.preferences

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class LocalStatePreferences {
    val geminiApiKey: Flow<String> = flowOf("")
}
