package com.runner.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Единая сетка отступов. В интерфейсе используем только эти значения,
 * чтобы экраны не разъезжались на 13, 14 и 15 dp в соседних блоках.
 */
object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

/**
 * Шкала форм (Material 3 Expressive). Единые мягкие скругления для всех карточек,
 * кнопок, медиа-превью и шторок без случайных квадратных углов.
 */
object RunnerShapes {
    val tiny = RoundedCornerShape(8.dp)
    val small = RoundedCornerShape(12.dp)
    val medium = RoundedCornerShape(16.dp)
    val large = RoundedCornerShape(20.dp)
    val extraLarge = RoundedCornerShape(28.dp)

    /** Превью изображений и медиа в ленте сообщений. */
    val media = RoundedCornerShape(20.dp)

    /** Нижняя шторка: скругляем только верх. */
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

    /** Пузырь пользователя: три мягких угла, нижний правый с деликатным хвостом. */
    val userBubble = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = 20.dp,
        bottomEnd = 6.dp
    )

    /** Круглые кнопки, бейджи и пилюли. */
    val pill = RoundedCornerShape(50)
}

/**
 * Рабочая типографическая шкала. Display-размеры остаются в Typography,
 * а здесь только то, что реально встречается в карточках и настройках.
 */
object TypeScale {
    val micro = 11.sp
    val caption = 12.sp
    val label = 13.sp
    val body = 14.sp
    val bodyLarge = 15.sp
    val title = 16.sp
    val headline = 20.sp
}
