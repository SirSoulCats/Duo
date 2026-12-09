# Firebase, Hilt и WorkManager поставляют собственные consumer-rules.
# Здесь оставляем только базовые атрибуты для корректной работы R8.
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions
-dontwarn kotlinx.coroutines.**
# На Фазе 0 минификация выключена; файл подготовлен к Фазе 11.
