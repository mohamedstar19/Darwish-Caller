package com.darwishtech.caller.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darwishtech.caller.R

val Ink = Color(0xFF0B2A2E)
val Ground = Color(0xFFF1F7F6)
val Faience = Color(0xFF6FDACB)
val Deep = Color(0xFF0A6B63)
val Pale = Color(0xFFD5F3EE)
val Blue = Color(0xFF1034A6)
val Red = Color(0xFFB42318)
val PaleRed = Color(0xFFFBE6E3)
val Muted = Color(0xFF48626A)
val Line = Color(0xFFCFDEDC)
val Neutral = Color(0xFFDCE6E5)

val Plex = FontFamily(
    Font(R.font.plex_regular, FontWeight.Normal),
    Font(R.font.plex_medium, FontWeight.Medium),
    Font(R.font.plex_semibold, FontWeight.SemiBold),
)

@OptIn(ExperimentalTextApi::class)
val Alexandria = FontFamily(
    Font(R.font.alexandria, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.alexandria, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800))),
)

/** The app is Arabic whatever the phone's language is, so it always reads right to left. */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val body = TextStyle(fontFamily = Plex, fontSize = 16.sp, lineHeight = 26.sp, textDirection = TextDirection.ContentOrRtl)
    MaterialTheme(
        colorScheme = lightColorScheme(primary = Deep, onPrimary = Color.White, background = Ground, surface = Color.White, onSurface = Ink, onBackground = Ink, error = Red, outline = Line),
        typography = Typography(bodyLarge = body, bodyMedium = body, labelLarge = body.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold)),
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, LocalContentColor provides Ink, content = content)
    }
}

@Composable
fun Headline(text: String, modifier: Modifier = Modifier, size: Int = 30) =
    Text(text, modifier, fontFamily = Alexandria, fontWeight = FontWeight.ExtraBold, fontSize = size.sp, lineHeight = (size * 1.35).sp)

@Composable
fun Subhead(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, fontFamily = Alexandria, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 27.sp)

@Composable
fun Note(text: String, modifier: Modifier = Modifier, color: Color = Muted, align: TextAlign? = null) =
    Text(text, modifier, color = color, fontSize = 15.sp, lineHeight = 24.sp, textAlign = align)

/** Digits always run left to right, but sit on the right edge like the text around them. */
@Composable
fun PhoneText(phone: String, modifier: Modifier = Modifier, size: Int = 17, color: Color = Ink) =
    Text(phone, modifier, color = color, fontSize = size.sp, lineHeight = (size * 1.5).sp, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr), textAlign = TextAlign.Right)

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = Ink, onClick: () -> Unit) =
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 56.dp), enabled, RoundedCornerShape(14.dp), ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White)) {
        Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = Ink, onClick: () -> Unit) =
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), enabled, RoundedCornerShape(12.dp), ButtonDefaults.outlinedButtonColors(contentColor = color), border = BorderStroke(1.5.dp, if (enabled) color else Line), contentPadding = PaddingValues(horizontal = 16.dp)) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }

@Composable
fun Choice(text: String, selected: Boolean, modifier: Modifier = Modifier, accent: Color = Ink, onClick: () -> Unit) =
    OutlinedButton(
        onClick, modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = if (selected) accent else Color.White, contentColor = if (selected) Color.White else Ink),
        border = BorderStroke(1.5.dp, if (selected) accent else Line), contentPadding = PaddingValues(horizontal = 16.dp),
    ) { Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, placeholder: String = "",
    keyboard: KeyboardOptions = KeyboardOptions.Default, actions: KeyboardActions = KeyboardActions.Default, digits: Boolean = false, hintDigits: Boolean = digits, leading: @Composable (() -> Unit)? = null,
) = OutlinedTextField(
    value, onChange, modifier.fillMaxWidth(), label = { Text(label) },
    placeholder = { Text(placeholder, color = Muted, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge.copy(textDirection = if (hintDigits) TextDirection.Ltr else TextDirection.Rtl)) },
    leadingIcon = leading, singleLine = true, keyboardOptions = keyboard, keyboardActions = actions, shape = RoundedCornerShape(14.dp),
    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, textDirection = if (digits) TextDirection.Ltr else TextDirection.ContentOrRtl, textAlign = if (digits) TextAlign.Left else TextAlign.Start),
    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, unfocusedBorderColor = Line, focusedBorderColor = Deep, unfocusedLabelColor = Muted, focusedLabelColor = Deep),
)

@Composable
fun Toggle(description: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) = Switch(
    on, onChange, Modifier.semantics { contentDescription = description }, enabled = enabled,
    colors = SwitchDefaults.colors(checkedTrackColor = Deep, uncheckedTrackColor = Color(0xFF7C9398), uncheckedThumbColor = Color.White, uncheckedBorderColor = Color(0xFF7C9398)),
)

@Composable
fun SettingRow(title: String, note: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) = Column {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Note(note)
        }
        Toggle(title, on, enabled, onChange)
    }
    HorizontalDivider(color = Line)
}

@Composable
fun Panel(modifier: Modifier = Modifier, color: Color = Color.White, content: @Composable () -> Unit) =
    Column(modifier.fillMaxWidth().background(color, RoundedCornerShape(18.dp)).padding(20.dp), Arrangement.spacedBy(12.dp)) { content() }

object Icons {
    const val PHONE = "M5 3h4l2 5-2.5 1.5a11 11 0 0 0 6 6L16 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 5a2 2 0 0 1 2-2z"
    const val TAG = "M20 12l-8 8-9-9V3h8zM7.5 7.5v.1"
    const val CARD = "M5.5 5h13a2.5 2.5 0 0 1 2.5 2.5v9a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 16.5v-9A2.5 2.5 0 0 1 5.500 5zM14 11a2 2 0 1 0 4 0 2 2 0 1 0-4 0M6 10h5M6 14h4"
    const val SHIELD = "M12 3l8 3v6c0 4.5-3.4 7.7-8 9-4.6-1.3-8-4.5-8-9V6z"
    const val SEARCH = "M4.500 11a6.5 6.5 0 1 0 13 0 6.5 6.5 0 1 0-13 0M16 16l4.5 4.5"
    const val BACK = "M9 5l7 7-7 7"
    const val TRASH = "M4 7h16M9.5 7V4h5v3M6.5 7l1 13h9l1-13M10.500 11v5M13.5 11v5"
    const val WARNING = "M12 4l9 16H3zM12 10v4M12 17v.1"
}

@Composable
fun Icon(path: String, color: Color = Ink, size: Int = 24, description: String? = null) {
    val shape = PathParser().parsePathString(path).toPath()
    Box(Modifier.size(size.dp).then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)) {
        Canvas(Modifier.size(size.dp)) {
            scale(this.size.width / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                drawPath(shape, color, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}
