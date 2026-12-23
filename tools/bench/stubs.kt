// Мини-стабы Android/Firebase для бенчмарка (реальные классы — в Android SDK).
package android.content

class Context {
    fun getSystemService(name: String): Any? = null
    companion object { const val CLIPBOARD_SERVICE = "clipboard" }
}

class ClipboardManager {
    fun hasPrimaryClip(): Boolean = false
    val primaryClip: ClipData? = null
}

class ClipData {
    val itemCount: Int = 0
    fun getItemAt(index: Int): Item = Item()
    class Item { fun coerceToText(context: Context): CharSequence? = null }
}
