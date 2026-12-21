package it.scatti.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.scatti.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val Paper = Color(0xFFF7F7EF)
internal val Ink = Color(0xFF182016)
internal val Lime = Color(0xFFC4F54D)
internal val Muted = Color(0xFF566051)
internal val Rule = Color(0xFFD8DCD0)
internal val Pale = Color(0xFFEBEEE3)
internal val Selected = Color(0xFFE5F6BD)
internal val Danger = Color(0xFF9B2B20)
internal val Amber = Color(0xFF834500)
internal val WarningBackground = Color(0xFFFFE6B9)
internal val Good = Color(0xFF3B5D06)
internal val PagePadding = 22.dp
internal val NumberStyle = TextStyle(
    fontWeight = FontWeight.Bold,
    fontFeatureSettings = "tnum",
    letterSpacing = (-0.5).sp,
)
internal val ScattiColors = lightColorScheme(
    primary = Ink,
    onPrimary = Paper,
    primaryContainer = Lime,
    onPrimaryContainer = Ink,
    secondary = Muted,
    onSecondary = Paper,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    surfaceContainerHigh = Paper,
    onSurface = Ink,
    onSurfaceVariant = Muted,
    surfaceVariant = Pale,
    outline = Muted,
    outlineVariant = Rule,
    error = Danger,
)

@Composable
internal fun TrainingPage(
    footer: @Composable ColumnScope.() -> Unit,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
    mapPanel: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth >= 470.dp && maxHeight < 460.dp
        if (landscape) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    Modifier.weight(1.3f).verticalScroll(rememberScrollState()).padding(bottom = 10.dp),
                    content = mapPanel ?: content,
                )
                Column(
                    Modifier.weight(1f).padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val details = if (mapPanel == null) extra else content
                    if (details != null) {
                        Column(
                            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                            content = details,
                        )
                    }
                    footer()
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = PagePadding)) {
                BoxWithConstraints(Modifier.weight(1f)) {
                    val viewport = maxHeight
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = viewport),
                    ) {
                        content()
                        mapPanel?.invoke(this)
                        if (extra != null) {
                            Spacer(Modifier.weight(1f))
                            extra()
                        }
                    }
                }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    content = footer,
                )
            }
        }
    }
}

@Composable
internal fun TopBar(
    title: String,
    onBack: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 70.dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro")
        }
        BasicText(
            title,
            Modifier.weight(1f).padding(horizontal = 4.dp),
            style = NumberStyle.copy(color = Ink, letterSpacing = (-0.7).sp),
            autoSize = TextAutoSize.StepBased(14.sp, 24.sp, 1.sp),
            maxLines = 1,
        )
        trailing()
    }
}

@Composable
internal fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    iconContent: (@Composable () -> Unit)? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp),
        shape = RoundedCornerShape(22.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Ink),
    ) {
        when {
            iconContent != null -> iconContent()
            icon != null -> Icon(icon, null, Modifier.size(26.dp))
        }
        if (iconContent != null || icon != null) Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun SectionTitle(label: String, modifier: Modifier = Modifier) {
    Text(
        label,
        modifier,
        fontSize = 21.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    )
}

@Composable
internal fun Kicker(label: String, color: Color = Muted) {
    Text(
        label.uppercase(Locale.ITALIAN),
        color = color,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.2.sp,
    )
}

@Composable
internal fun WarningLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.clip(RoundedCornerShape(10.dp))
            .background(WarningBackground)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        color = Amber,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
internal fun ConfirmAction(
    title: String,
    message: String,
    action: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(message, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(action, color = Danger, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text("Annulla") }
        },
    )
}

/** Le corsie riprendono il rettilineo e la curva del marchio. */
@Composable
internal fun TrackPanel(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Ink)) {
        Canvas(Modifier.matchParentSize()) {
            val step = size.width * 0.049f
            val radius = 6.7f * step
            val cx = size.width
            val cy = (size.height + radius) / 2f
            repeat(6) { index ->
                val r = radius - index * step
                val lane = Path().apply {
                    moveTo(cx - r, size.height)
                    lineTo(cx - r, cy)
                    cubicTo(cx - r, cy - r * 0.5523f, cx - r * 0.5523f, cy - r, cx, cy - r)
                }
                drawPath(
                    lane,
                    if (index == 2) Lime else Color(0xFF637558),
                    style = Stroke(width = if (index == 2) step * 0.34f else 1.3.dp.toPx()),
                )
            }
        }
        content()
    }
}

@Composable
internal fun MapAction(title: String, note: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Pale)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 14.dp, end = 10.dp, top = 13.dp, bottom = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RouteIcon()
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
            Text(note, color = Muted, fontSize = 14.sp, lineHeight = 19.sp)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(24.dp))
    }
}

@Composable
private fun RouteIcon() {
    Canvas(Modifier.size(30.dp)) {
        val d = size.minDimension
        val pen = Stroke(d * 0.075f, cap = StrokeCap.Round)
        drawPath(
            Path().apply {
                moveTo(d * 0.24f, d * 0.84f)
                lineTo(d * 0.70f, d * 0.84f)
                cubicTo(d * 0.92f, d * 0.84f, d * 0.92f, d * 0.56f, d * 0.70f, d * 0.56f)
                lineTo(d * 0.33f, d * 0.56f)
                cubicTo(d * 0.08f, d * 0.56f, d * 0.08f, d * 0.27f, d * 0.33f, d * 0.27f)
                lineTo(d * 0.58f, d * 0.27f)
            },
            Ink, style = pen,
        )
        drawCircle(Ink, radius = d * 0.14f, center = Offset(d * 0.17f, d * 0.84f))
        drawCircle(Lime, radius = d * 0.063f, center = Offset(d * 0.17f, d * 0.84f))
        drawLine(Ink, Offset(d * 0.61f, d * 0.04f), Offset(d * 0.61f, d * 0.39f), pen.width)
        drawRect(Ink, Offset(d * 0.61f, d * 0.04f), Size(d * 0.33f, d * 0.19f))
    }
}

@Composable
internal fun BrandMark(modifier: Modifier = Modifier, color: Color = Ink) {
    val mark = painterResource(R.drawable.ic_lanes)
    Canvas(modifier) {
        // Draw at the actual resolution, excluding the margins reserved for launcher masks.
        val target = size * 1.85f
        translate((size.width - target.width) / 2, (size.height - target.height) / 2) {
            with(mark) { draw(size = target, colorFilter = ColorFilter.tint(color)) }
        }
    }
}

private val dateFormat = DateTimeFormatter.ofPattern("d MMMM yyyy · HH:mm", Locale.ITALIAN)

internal fun workoutDate(startedAtMs: Long): String =
    Instant.ofEpochMilli(startedAtMs).atZone(ZoneId.systemDefault()).format(dateFormat)
