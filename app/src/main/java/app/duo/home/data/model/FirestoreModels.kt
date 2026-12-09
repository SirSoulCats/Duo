package app.duo.home.data.model

import com.google.firebase.Timestamp

/**
 * Схема Firestore для всех фаз, заложенная с Phase 0.
 * Путь: families/{familyId}/{коллекция}/{docId}
 */

data class DeviceInfo(
    val deviceId: String = "",
    val deviceName: String = "",
    val fcmToken: String = "",
    val isPrimaryForStatus: Boolean = false,
    val lastActiveAt: Timestamp? = null
)

data class Member(
    val userId: String = "",
    val name: String = "",
    val avatarColor: Long = 0L,
    val activeStatusDeviceId: String? = null,
    val devices: List<DeviceInfo> = emptyList()
)

data class PartnerStatus(
    val userId: String = "",
    val statusText: String = "",
    val emoji: String = "💬",
    val etaMinutes: Int? = null,
    val batteryLevel: Int? = null,
    val sourceDeviceName: String? = null,
    val updatedAt: Timestamp? = null
)

data class Task(
    val id: String = "",
    val title: String = "",
    val assigneeUid: String? = null,
    val dueDate: Timestamp? = null,
    val repeatRule: String? = null,
    val priority: Int = 0,
    val tags: List<String> = emptyList(),
    val subtasks: List<Subtask> = emptyList(),
    val done: Boolean = false,
    val doneByUid: String? = null,
    val doneAt: Timestamp? = null
)

data class Subtask(val title: String = "", val done: Boolean = false)

data class ShoppingItem(
    val id: String = "",
    val name: String = "",
    val quantity: String = "",
    val unit: String = "",
    val category: String = "Прочее",
    val checked: Boolean = false,
    val checkedByUid: String? = null,
    val addedFromRecipeId: String? = null
)

data class PurchaseHistoryItem(
    val id: String = "",
    val name: String = "",
    val category: String = "",
    val lastBoughtAt: Timestamp? = null,
    val buyCount: Int = 0
)

data class PantryItem(
    val id: String = "",
    val name: String = "",
    val expiresAt: Timestamp? = null,
    val quantity: String = ""
)

data class Ingredient(val name: String = "", val qty: String = "", val unit: String = "")

data class Recipe(
    val id: String = "",
    val title: String = "",
    val photoBase64Webp: String? = null,
    val ingredients: List<Ingredient> = emptyList(),
    val steps: List<String> = emptyList(),
    val sourceUrl: String? = null,
    val portions: Int = 2
)

data class MenuPlanEntry(
    val id: String = "",
    val date: Timestamp? = null,
    val recipeId: String = "",
    val mealType: String = "Ужин"
)

data class Expense(
    val id: String = "",
    val title: String = "",
    val amount: Double = 0.0,
    val paidByUid: String = "",
    val splitRatio: Double = 0.5,
    val category: String = "Прочее",
    val date: Timestamp? = null,
    val receiptFnQrRaw: String? = null
)

data class RecurringPayment(
    val id: String = "",
    val title: String = "",
    val amount: Double = 0.0,
    val dayOfMonth: Int = 1,
    val category: String = "ЖКХ",
    val active: Boolean = true
)

data class MeterReading(
    val id: String = "",
    val type: String = "вода_хол",
    val value: Double = 0.0,
    val date: Timestamp? = null
)

data class Promocode(
    val id: String = "",
    val shop: String = "",
    val code: String = "",
    val discount: String = "",
    val expiresAt: Timestamp? = null,
    val used: Boolean = false,
    val sourcePackage: String? = null
)

data class Parcel(
    val id: String = "",
    val shop: String = "",
    val qrImageBase64Webp: String? = null,
    val barcodeValue: String? = null,
    val pickupCodeDigits: String? = null,
    val pickupAddress: String? = null,
    val comment: String? = null,
    val storageDeadline: Timestamp? = null,
    val status: String = "ожидается"
)

data class WikiArticle(
    val id: String = "",
    val title: String = "",
    val category: String = "",
    val content: String = "",
    val updatedAt: Timestamp? = null
)

data class MedicineItem(
    val id: String = "",
    val name: String = "",
    val expiresAt: Timestamp? = null,
    val quantity: String = "",
    val purpose: String = ""
)

data class MaintenanceItem(
    val id: String = "",
    val title: String = "",
    val intervalDays: Int = 0,
    val lastDoneAt: Timestamp? = null,
    val nextDueAt: Timestamp? = null
)

data class ImportantDate(
    val id: String = "",
    val title: String = "",
    val date: Timestamp? = null,
    val remindDaysBefore: Int = 7,
    val repeatYearly: Boolean = true
)

data class LinkItem(
    val id: String = "",
    val url: String = "",
    val category: String = "",
    val title: String = "",
    val previewImageUrl: String? = null
)
