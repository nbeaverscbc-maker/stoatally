package com.tribixbite.stoatally.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.tribixbite.stoatally.R

/**
 * Extra UI font families for the Settings > Appearance > Typeface picker.
 *
 * The web client lets users pick from a long list of faces; the Android fork
 * mirrors that mechanism with the families we can bundle as TTF assets.
 * Ubuntu, Poppins and Comic Neue are all OFL-licensed.
 */
val Ubuntu = FontFamily(
    Font(R.font.ubuntu_light, FontWeight.Light),
    Font(R.font.ubuntu_regular, FontWeight.Normal),
    Font(R.font.ubuntu_medium, FontWeight.Medium),
    Font(R.font.ubuntu_bold, FontWeight.Bold),
    Font(R.font.ubuntu_italic, FontWeight.Normal, FontStyle.Italic),
)

val Poppins = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_mediumitalic, FontWeight.Medium, FontStyle.Italic),
    Font(R.font.poppins_bold, FontWeight.Bold),
    Font(R.font.poppins_bolditalic, FontWeight.Bold, FontStyle.Italic),
)

val ComicNeue = FontFamily(
    Font(R.font.comicneue_regular, FontWeight.Normal),
    Font(R.font.comicneue_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.comicneue_bold, FontWeight.Bold),
    Font(R.font.comicneue_bolditalic, FontWeight.Bold, FontStyle.Italic),
)

/** Returns a copy of this [Typography] with every style using [family]. */
internal fun Typography.withFamily(family: FontFamily): Typography = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

val UbuntuTypography: Typography = StoatTypography.withFamily(Ubuntu)
val PoppinsTypography: Typography = StoatTypography.withFamily(Poppins)
val ComicNeueTypography: Typography = StoatTypography.withFamily(ComicNeue)