package com.nefto.notavozia.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Sistema de diseño DeepNote: fondo negro OLED puro, botones y acentos
// en violeta #5B2EE5. La app es SIEMPRE oscura: no depende del modo del
// teléfono. Todas las pantallas usan estos tokens
// (MaterialTheme.colorScheme / typography / shapes); no hay colores
// hardcodeados sueltos en la UI.
//
// Estilo iOS (Liquid Glass, iOS 26/27): superficies translúcidas tipo
// cristal esmerilado sobre el negro OLED, bordes sutiles claros con
// alpha bajo, esquinas grandes (28-32dp en tarjetas, 20dp en controles)
// y controles en forma de píldora. Las superficies de cristal usan los
// tokens Glass* de abajo; el resto usa el colorScheme.
private val Violet = Color(0xFF5B2EE5)
private val VioletLight = Color(0xFF7C5CFC)
private val VioletSoft = Color(0xFF9D86FF)
// Negro OLED de verdad: el píxel se apaga. Las superficies usan los
// grises del sistema iOS en modo oscuro (#1C1C1E, #2C2C2E, #3A3A3C).
private val OledBlack = Color(0xFF000000)
private val IosSurface = Color(0xFF1C1C1E)
private val IosSurfaceVariant = Color(0xFF2C2C2E)
private val IosSecondaryLabel = Color(0xFFAEAEB2)

/** Cristal esmerilado: gris iOS translúcido sobre el negro OLED. */
val GlassFill = Color(0xFF2C2C2E).copy(alpha = 0.55f)
/** Cristal más opaco, para la barra inferior flotante. */
val GlassFillStrong = Color(0xFF2C2C2E).copy(alpha = 0.78f)
/** Borde sutil claro de las superficies de cristal. */
val GlassBorder = Color.White.copy(alpha = 0.14f)
/** Separador fino entre filas, estilo iOS. */
val GlassSeparator = Color.White.copy(alpha = 0.10f)
/** Gris del interruptor iOS cuando está apagado. */
val IosTrackGray = Color(0xFF3A3A3C)

private val OledColors = darkColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3A2B6B),
    onPrimaryContainer = Color(0xFFE4DEFF),
    secondary = VioletLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF3A2B6B),
    onSecondaryContainer = Color(0xFFE4DEFF),
    tertiary = VioletSoft,
    background = OledBlack,
    onBackground = Color.White,
    surface = IosSurface,
    onSurface = Color.White,
    surfaceVariant = IosSurfaceVariant,
    onSurfaceVariant = IosSecondaryLabel,
    surfaceContainerLowest = OledBlack,
    surfaceContainerLow = IosSurface,
    surfaceContainer = IosSurfaceVariant,
    surfaceContainerHigh = Color(0xFF3A3A3C),
    surfaceContainerHighest = Color(0xFF48484A),
    outline = Color.White.copy(alpha = 0.14f),
    outlineVariant = Color.White.copy(alpha = 0.08f),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF1E1040),
    errorContainer = Color(0xFF4A1F1B),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val NotaVozShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private val NotaVozTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 56.sp,
        lineHeight = 60.sp
    ),
    displayMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 44.sp,
        lineHeight = 48.sp
    ),
    // Título grande estilo iOS ("large title"): 34sp en negrita.
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 41.sp
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 18.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 17.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun NotaVozTheme(
    content: @Composable () -> Unit
) {
    // Fondo negro OLED siempre, sin depender del modo del sistema.
    MaterialTheme(
        colorScheme = OledColors,
        shapes = NotaVozShapes,
        typography = NotaVozTypography,
        content = content
    )
}
