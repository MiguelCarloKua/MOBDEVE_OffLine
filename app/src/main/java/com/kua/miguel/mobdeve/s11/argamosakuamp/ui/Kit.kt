package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kua.miguel.mobdeve.s11.argamosakuamp.Graph
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.Words
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.artFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

val LocalGraph = staticCompositionLocalOf<Graph> { error("No graph") }

@Composable
@android.annotation.SuppressLint("ResourceType") // Words is only made with the kind that fits
fun tr(w: Words): String = if (w.count != null) pluralStringResource(w.id, w.count, *w.list.toTypedArray()) else stringResource(w.id, *w.list.toTypedArray())

// ---- Screens ----

/** One whole screen: a header, a body, and bars that stay at the bottom. [overlay] covers it, as sheets do. */
@Composable
fun Screen(
    modifier: Modifier = Modifier,
    header: @Composable ColumnScope.() -> Unit = {},
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    top: Color? = null,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    body: @Composable BoxScope.() -> Unit,
) {
    val p = LocalPalette.current
    Box(modifier.fillMaxSize().background(p.bg)) {
        Column(
            // While a sheet is open, what is behind it cannot be reached or read out.
            (if (overlay != null) Modifier.clearAndSetSemantics { } else Modifier).fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            Column(Modifier.background(top ?: p.bg).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).fillMaxWidth(), content = header)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                body()
                SnackHost(Modifier.align(Alignment.BottomCenter))
            }
            Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))) { bottom?.invoke(this) }
        }
        overlay?.invoke(this)
    }
}

@Composable
fun Wordmark(size: Int = 23, color: Color = LocalPalette.current.ink) {
    val density = LocalDensity.current
    // It is a logo, so it does not grow with the text size.
    CompositionLocalProvider(LocalDensity provides Density(density.density, 1f)) {
        val style = TextStyle(fontFamily = Wordmark, fontSize = size.sp, lineHeight = size.sp, color = color, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        val name = stringResource(R.string.app_name)
        Row(Modifier.clearAndSetSemantics { contentDescription = name }.height((size * 1.3f).dp)) {
            Text("Off-", style = style)
            Text("Line", style = style, modifier = Modifier.drawBehind {
                val w = (size * 0.055f).dp.toPx()
                drawRect(color, Offset(0f, this.size.height + w), Size(this.size.width, w))
            })
            Text("!", style = style)
        }
    }
}

/** The bar of a screen you came to from another one. */
@Composable
fun BackBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBtn(R.drawable.ic_back, stringResource(R.string.back), onBack)
        Text(title, style = Type.bar, modifier = Modifier.weight(1f).padding(start = 4.dp).semantics { heading() }, maxLines = 2, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

enum class Tab(@StringRes val label: Int, @DrawableRes val icon: Int, val route: String) {
    LIST(R.string.tab_list, R.drawable.ic_list, "list"),
    KITCHEN(R.string.tab_kitchen, R.drawable.ic_kitchen, "kitchen"),
    PAST(R.string.tab_past, R.drawable.ic_history, "past"),
    PROFILE(R.string.tab_profile, R.drawable.ic_profile, "profile"),
}

@Composable
fun NavBar(current: Tab, go: (Tab) -> Unit) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    Line()
    // Four labels side by side: they grow with the text size only as far as they still fit.
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) {
        Row(Modifier.fillMaxWidth().heightIn(min = 76.dp)) {
            for (t in Tab.entries) {
                val on = t == current
                val color = if (on) p.link else p.muted
                Column(
                    Modifier.weight(1f).heightIn(min = 76.dp).selectable(on, role = Role.Tab, onClick = { go(t) }),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    Icon(painterResource(t.icon), null, tint = color, modifier = Modifier.size(24.dp))
                    Text(
                        stringResource(t.label), style = Type.tiny, color = color, maxLines = 1,
                        modifier = Modifier.drawBehind { if (on) drawRect(color, Offset(0f, size.height + 3.dp.toPx()), Size(size.width, 3.dp.toPx())) }.padding(bottom = 1.dp),
                    )
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}

@Composable
fun Line(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(LocalPalette.current.line))

/** Buttons that stay at the bottom, under a thin line. */
@Composable
fun BottomBar(content: @Composable ColumnScope.() -> Unit) {
    Line()
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), Arrangement.spacedBy(10.dp), content = content)
}

// ---- Buttons ----

enum class Look { PRIMARY, SOFT, RED, PLAIN }

@Composable
fun Btn(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, look: Look = Look.PRIMARY, @DrawableRes icon: Int? = null,
    enabled: Boolean = true, busy: Boolean = false, wide: Boolean = true,
) {
    val p = LocalPalette.current
    val (bg, fg) = when (look) {
        Look.PRIMARY -> p.primary to p.onPrimary
        Look.SOFT -> p.soft to p.onSoft
        Look.RED -> Color.Transparent to p.red
        Look.PLAIN -> Color.Transparent to p.ink
    }
    val quiet = !enabled && !busy
    val color = if (quiet) p.muted else fg
    Row(
        (if (wide) modifier.fillMaxWidth() else modifier).defaultMinSize(minHeight = 56.dp).clip(RoundedCornerShape(14.dp))
            .background(if (quiet) p.stepper else bg).clickable(enabled && !busy, role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = color, strokeWidth = 3.dp)
        else if (icon != null) Icon(painterResource(icon), null, tint = color, modifier = Modifier.size(24.dp))
        Text(text, style = Type.button, color = color, textAlign = TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
    }
}

@Composable
fun IconBtn(@DrawableRes icon: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, tint: Color? = null, size: Dp = 24.dp) {
    val p = LocalPalette.current
    Box(
        modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled, onClickLabel = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), null, tint = if (enabled) tint ?: LocalContentColor.current else p.off, modifier = Modifier.size(size)) }
}

@Composable
fun LinkBtn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = LocalPalette.current.link) {
    Box(modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.CenterStart) {
        Text(
            text, style = Type.body.copy(fontWeight = Strong), color = color,
            modifier = Modifier.drawBehind { drawRect(color, Offset(0f, size.height + 1.dp.toPx()), Size(size.width, 2.dp.toPx())) },
        )
    }
}

@Composable
fun Chip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, on: Boolean? = null, @DrawableRes icon: Int? = null, tint: Color? = null) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    val bg = if (on == true) p.primary else p.bg
    val fg = if (on == true) p.onPrimary else p.ink
    val click = if (on != null) Modifier.selectable(on, role = Role.RadioButton, onClick = onClick) else Modifier.clickable(role = Role.Button, onClick = onClick)
    Row(
        modifier.heightIn(min = 48.dp).clip(shape).background(bg).border(2.dp, if (on == true) p.primary else p.chipLine, shape).then(click).padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, tint = tint ?: fg, modifier = Modifier.size(20.dp))
        Text(text, style = Type.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = fg, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Chips(label: String? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) Text(label, style = Type.label)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

// ---- Fields ----

@Composable
fun Field(
    label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, hint: String = "", max: Int = 200, counter: Boolean = false,
    error: String? = null, help: String? = null, keyboard: KeyboardType = KeyboardType.Text, ime: ImeAction = ImeAction.Next, onDone: (() -> Unit)? = null,
    capital: KeyboardCapitalization = KeyboardCapitalization.Sentences, lines: Int = 1, prefix: String? = null, secret: Boolean = false, enabled: Boolean = true,
) {
    val p = LocalPalette.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    var shown by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).clearAndSetSemantics { }, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = Type.label, modifier = Modifier.weight(1f, false))
            if (counter) Text(stringResource(R.string.of_count, value.length, max), style = Type.small, color = p.muted)
        }
        BasicTextField(
            value, { onChange(it.take(max)) }, enabled = enabled, interactionSource = source, singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else lines + 6,
            textStyle = Type.lead.copy(color = if (enabled) p.ink else p.muted), cursorBrush = SolidColor(p.primary),
            visualTransformation = if (secret && !shown) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                capitalization = if (secret || keyboard != KeyboardType.Text) KeyboardCapitalization.None else capital,
                autoCorrect = !secret && keyboard == KeyboardType.Text, keyboardType = if (secret) KeyboardType.Password else keyboard, imeAction = if (lines > 1) ImeAction.Default else ime,
            ),
            keyboardActions = KeyboardActions(onDone = onDone?.let { d -> { d() } }, onGo = onDone?.let { d -> { d() } }),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label; if (error != null) error(error) },
            decorationBox = { inner ->
                Row(
                    Modifier.heightIn(min = 56.dp).background(p.field, shape)
                        .border(if (focused || error != null) 3.dp else 2.dp, if (error != null) p.red else if (focused) p.primary else p.fieldLine, shape)
                        .padding(start = 14.dp, end = if (secret) 4.dp else 14.dp, top = if (lines > 1) 12.dp else 4.dp, bottom = if (lines > 1) 12.dp else 4.dp),
                    verticalAlignment = if (lines > 1) Alignment.Top else Alignment.CenterVertically,
                ) {
                    if (prefix != null) Text(prefix, style = Type.lead, color = p.muted, modifier = Modifier.padding(end = 6.dp))
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && hint.isNotEmpty()) Text(hint, style = Type.lead, color = p.muted, maxLines = if (lines == 1) 1 else 4, overflow = TextOverflow.Ellipsis)
                        inner()
                    }
                    if (secret) Box(
                        Modifier.heightIn(min = 48.dp).widthIn(min = 64.dp).clip(shape).clickable(role = Role.Button) { shown = !shown },
                        contentAlignment = Alignment.Center,
                    ) {
                        val what = stringResource(if (shown) R.string.hide_password else R.string.show_password)
                        Text(
                            stringResource(if (shown) R.string.hide else R.string.show), style = Type.body.copy(fontWeight = Strong), color = p.link,
                            modifier = Modifier.semantics { contentDescription = what },
                        )
                    }
                }
            },
        )
        if (error != null) Row(Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(R.drawable.ic_alert), null, tint = p.red, modifier = Modifier.size(20.dp))
            Text(error, style = Type.small, color = p.red)
        } else if (help != null) Text(help, style = Type.small, color = p.muted, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
fun Stepper(
    text: String, spoken: String, onLess: () -> Unit, onMore: () -> Unit, canLess: Boolean, lessLabel: String, moreLabel: String,
    modifier: Modifier = Modifier, unit: String? = null, boxed: Boolean = false, onText: (() -> Unit)? = null, textLabel: String? = null,
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    Row(
        if (boxed) modifier.clip(RoundedCornerShape(12.dp)).background(p.stepper).heightIn(min = 56.dp).padding(horizontal = 4.dp) else modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBtn(R.drawable.ic_minus, lessLabel, { haptic(); onLess() }, enabled = canLess, size = 20.dp)
        Column(
            Modifier.widthIn(min = if (boxed) 40.dp else 28.dp).then(if (onText != null) Modifier.heightIn(min = 48.dp).clickable(onClickLabel = textLabel, onClick = onText) else Modifier)
                .clearAndSetSemantics { contentDescription = spoken; liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Text(text, style = Type.number, maxLines = 1)
            if (unit != null) Text(unit, style = Type.tiny, color = p.muted, maxLines = 1)
        }
        IconBtn(R.drawable.ic_plus_bold, moreLabel, { haptic(); onMore() }, size = 20.dp)
    }
}

/** The switch from the design. The whole row it sits in is the touch target. */
@Composable
fun SwitchMark(on: Boolean) {
    val p = LocalPalette.current
    Box(Modifier.size(60.dp, 34.dp).clip(CircleShape).background(if (on) p.primary else if (p.dark) p.barOff.copy(alpha = .45f) else Color(0xFF6D7361))) {
        Box(Modifier.offset(x = if (on) 30.dp else 4.dp, y = 4.dp).size(26.dp).background(if (on) p.onPrimary else Color(0xFFFFFEED), CircleShape))
    }
}

@Composable
fun SwitchRow(title: String, on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, help: String? = null) {
    val haptic = rememberHaptic()
    Row(
        modifier.fillMaxWidth().heightIn(min = 64.dp).toggleable(on, role = Role.Switch, onValueChange = { haptic(); onChange(it) }).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.section)
            if (help != null) Text(help, style = Type.small, color = LocalPalette.current.muted)
        }
        SwitchMark(on)
    }
}

/** A row that opens something. [value] is what is chosen now. */
@Composable
fun OpenRow(title: String, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, value: String? = null, red: Boolean = false, chevron: Boolean = true) {
    val p = LocalPalette.current
    Row(
        modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, tint = if (red) p.red else p.onSoft, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.section, color = if (red) p.red else p.ink)
            if (!value.isNullOrEmpty()) Text(value, style = Type.small, color = p.muted)
        }
        if (chevron) Icon(painterResource(R.drawable.ic_chevron), null, tint = p.muted, modifier = Modifier.size(22.dp))
    }
}

/** One of several choices, on its own line. */
@Composable
fun ChoiceRow(title: String, on: Boolean, onClick: () -> Unit, help: String? = null, @DrawableRes icon: Int? = null) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).selectable(on, role = Role.RadioButton, onClick = onClick).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, tint = p.onSoft, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.section)
            if (help != null) Text(help, style = Type.small, color = p.muted)
        }
        Box(Modifier.size(26.dp).border(2.5.dp, if (on) p.primary else p.muted, CircleShape), contentAlignment = Alignment.Center) {
            if (on) Box(Modifier.size(14.dp).background(p.primary, CircleShape))
        }
    }
}

@Composable
fun TickRow(text: String, on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Row(
        modifier.heightIn(min = 48.dp).toggleable(on, role = Role.Checkbox, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        TickBox(on, 26.dp, 7.dp)
        Text(text, style = Type.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = p.ink)
    }
}

@Composable
fun TickBox(on: Boolean, size: Dp = 36.dp, corner: Dp = 10.dp, crossed: Boolean = false) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(corner)
    Box(
        Modifier.size(size).background(if (on) p.primary else Color.Transparent, shape).border(if (size > 30.dp) 3.dp else 2.5.dp, if (on) p.primary else p.muted, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Icon(painterResource(R.drawable.ic_check), null, tint = p.onPrimary, modifier = Modifier.size(size * .67f))
        else if (crossed) Icon(painterResource(R.drawable.ic_close), null, tint = p.muted, modifier = Modifier.size(size * .67f))
    }
}

// ---- Small pieces ----

@Composable
fun SectionHead(text: String, modifier: Modifier = Modifier, end: String? = null) {
    val p = LocalPalette.current
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp).semantics(mergeDescendants = true) { heading() }, Arrangement.SpaceBetween) {
        Text(text, style = Type.label, color = p.muted, modifier = Modifier.weight(1f, false))
        if (end != null) Text(end, style = Type.label, color = p.muted)
    }
}

/** A message in the page itself. */
@Composable
fun Notice(title: String, text: String?, @DrawableRes icon: Int, modifier: Modifier = Modifier, warn: Boolean = false, red: Boolean = false, action: String? = null, onAction: () -> Unit = {}) {
    val p = LocalPalette.current
    val bg = if (red) p.redSoft else if (warn) p.warnSoft else p.soft
    val fg = if (red) p.red else if (warn) p.onWarnSoft else p.onSoft
    val below = LocalDensity.current.fontScale > 1.25f // large text needs the whole width
    Row(
        modifier.fillMaxWidth().background(bg).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = fg, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = fg)
            if (text != null) Text(text, style = Type.small, color = fg)
            if (action != null && below) LinkBtn(action, onAction, color = fg)
        }
        if (action != null && !below) LinkBtn(action, onAction, color = fg)
    }
}

@Composable
fun Empty(title: String, text: String, art: List<Int>, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    val p = LocalPalette.current
    Column(modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.padding(bottom = 10.dp)) { art.forEach { ArtTile(it, 88.dp) } }
        Text(title, style = Type.title, modifier = Modifier.semantics { heading() })
        Text(text, style = Type.lead, color = p.muted)
        if (action != null) Btn(action, onAction, look = Look.SOFT, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
fun ArtTile(@DrawableRes res: Int, size: Dp) = Image(painterResource(res), null, Modifier.size(size))

fun artRes(art: String?): Int? = when (art) {
    "bananas" -> R.drawable.art_bananas
    "bread" -> R.drawable.art_bread
    "milk" -> R.drawable.art_milk
    "eggs" -> R.drawable.art_eggs
    "rice" -> R.drawable.art_rice
    "pasta" -> R.drawable.art_pasta
    "oil" -> R.drawable.art_oil
    "mangoes" -> R.drawable.art_mangoes
    else -> null
}

fun aisleRes(icon: String?): Int = when (icon) {
    "fruit" -> R.drawable.aisle_fruit
    "bakery" -> R.drawable.aisle_bakery
    "dairy" -> R.drawable.aisle_dairy
    "meat" -> R.drawable.aisle_meat
    "pantry" -> R.drawable.aisle_pantry
    "frozen" -> R.drawable.aisle_frozen
    "drinks" -> R.drawable.aisle_drinks
    "home" -> R.drawable.aisle_home
    "health" -> R.drawable.aisle_health
    "baby" -> R.drawable.aisle_baby
    "pet" -> R.drawable.aisle_pet
    else -> R.drawable.aisle_other
}

private val pictures = object : LruCache<String, Bitmap>(24 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
}

/** A photo of this account, or null while it loads or when it is not on this phone and cannot be fetched. */
@Composable
fun photoBitmap(name: String?, max: Int): Bitmap? {
    val graph = LocalGraph.current
    val key = "$name/$max"
    val bitmap by produceState(name?.let { pictures[key] }, name) {
        value = name?.let { pictures[key] }
        if (value == null && name != null) value = graph.photo(name)?.let { f -> withContext(Dispatchers.IO) { graph.photos.thumb(f, max) } }?.also { pictures.put(key, it) }
    }
    return bitmap
}

/** The picture of an item: its photo, else our drawing of it, else the icon of its aisle. */
@Composable
fun Tile(name: String, icon: String?, photo: String?, modifier: Modifier = Modifier, faded: Boolean = false, description: String? = null, max: Int = 256) {
    val p = LocalPalette.current
    val bitmap = photoBitmap(photo, max)
    val art = artRes(artFor(name))
    Box(modifier.background(p.tile), contentAlignment = Alignment.Center) {
        val m = Modifier.matchParentSize()
        val alpha = if (faded) .45f else 1f
        when {
            bitmap != null -> Image(bitmap.asImageBitmap(), description, m, contentScale = ContentScale.Crop, alpha = alpha)
            art != null -> Image(painterResource(art), description, m, contentScale = ContentScale.Crop, alpha = alpha)
            else -> Icon(painterResource(aisleRes(icon)), description, m, tint = p.tileInk.copy(alpha = alpha))
        }
    }
}

// ---- Sheet and message ----

/** A panel from the bottom. Back, the close button and tapping outside all close it. */
@Composable
fun BoxScope.Sheet(title: String, onClose: () -> Unit, footer: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(220)) }
    BackHandler(onBack = onClose)
    Box(Modifier.matchParentSize().zIndex(2f)) {
        Box(Modifier.matchParentSize().background(Color(0xFF1B1F17).copy(alpha = .62f * shown.value)).clickable(remember { MutableInteractionSource() }, null, onClick = onClose).clearAndSetSemantics { })
        Column(
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(top = 24.dp)
                .widthIn(max = 640.dp).fillMaxWidth().offset { androidx.compose.ui.unit.IntOffset(0, ((1 - shown.value) * 200.dp.toPx()).toInt()) }
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(p.sheet)
                .clickable(remember { MutableInteractionSource() }, null, onClick = {}).semantics { paneTitle = title }
                .imePadding().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
        ) {
            Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = Type.title, modifier = Modifier.weight(1f).semantics { heading() })
                IconBtn(R.drawable.ic_close, stringResource(R.string.close), onClose)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(18.dp), content = content)
            if (footer != null) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 20.dp, top = 4.dp), Arrangement.spacedBy(10.dp), content = footer) else Spacer(Modifier.height(8.dp))
        }
    }
}

/** A question with a clear yes. */
@Composable
fun BoxScope.Ask(title: String, text: String, yes: String, onYes: () -> Unit, onClose: () -> Unit, no: String = stringResource(R.string.cancel), red: Boolean = false, busy: Boolean = false) =
    Sheet(title, onClose, footer = {
        Btn(yes, onYes, look = if (red) Look.RED else Look.PRIMARY, busy = busy)
        Btn(no, onClose, look = Look.SOFT)
    }) { Text(text, style = Type.lead, color = LocalPalette.current.muted) }

@Composable
fun SnackHost(modifier: Modifier = Modifier) {
    val graph = LocalGraph.current
    val snack by graph.snack.collectAsState()
    val s = snack ?: return
    val p = LocalPalette.current
    val access = LocalAccessibilityManager.current
    LaunchedEffect(s.key) {
        delay(access?.calculateRecommendedTimeoutMillis(6000, containsText = true, containsControls = s.action != null) ?: 6000)
        graph.snack.compareAndSet(s, null)
    }
    Row(
        modifier.padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.snack).heightIn(min = 56.dp).padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(tr(s.words), style = Type.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = p.onSnack, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        if (s.action != null) Box(
            Modifier.heightIn(min = 48.dp).widthIn(min = 64.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) {
                graph.snack.compareAndSet(s, null)
                graph.launch { s.run?.invoke() }
            }.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(s.action), style = Type.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = p.snackAction) }
    }
}

/** A short buzz, when the person has not turned that off. */
@Composable
fun rememberHaptic(): () -> Unit {
    val on = LocalSettings.current.haptics
    val h = LocalHapticFeedback.current
    return remember(on, h) { { if (on) h.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }
}
