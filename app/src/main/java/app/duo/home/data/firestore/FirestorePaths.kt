package app.duo.home.data.firestore

/** Единая точка правды для имён коллекций Firestore. */
object FirestorePaths {
    const val USERS = "users"
    const val FAMILIES = "families"

    const val MEMBERS = "members"
    const val STATUSES = "statuses"
    const val TASKS = "tasks"
    const val TASK_TEMPLATES = "taskTemplates"
    const val POKES = "pokes"
    const val SHOPPING_ITEMS = "shoppingItems"
    const val PURCHASE_HISTORY = "purchaseHistory"
    const val PANTRY = "pantry"
    const val HOUSEHOLD = "household"
    const val RECIPES = "recipes"
    const val MENU_PLAN = "menuPlan"
    const val EXPENSES = "expenses"
    const val RECURRING_PAYMENTS = "recurringPayments"
    const val METER_READINGS = "meterReadings"
    const val FINANCE_SETTINGS = "financeSettings"
    const val PROMOCODES = "promocodes"
    const val PARCELS = "parcels"
    const val WIKI = "wiki"
    const val MEDICINE = "medicine"
    const val MAINTENANCE = "maintenance"
    const val IMPORTANT_DATES = "importantDates"
    const val LINKS = "links"
    const val DOCUMENTS = "documents"
    const val VPN = "vpn"
    const val VPN_SHARED_CONFIG = "sharedConfig"

    // Поля, по которым строятся запросы
    const val FIELD_MEMBER_COUNT = "memberCount"
    const val FIELD_INVITE_CODE = "inviteCode"
    const val FIELD_MEMBER_UIDS = "memberUids"
    const val FIELD_FAMILY_ID = "familyId"
}
