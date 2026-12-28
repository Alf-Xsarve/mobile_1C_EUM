package kg.euromashina.mobile.common.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kg.euromashina.mobile.R

@Composable
fun EuroIcon(
    @DrawableRes id: Int,
    description: String? = null,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) = Icon(painterResource(id), description, modifier, tint)

private val ButtonPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)

@Composable
private fun ButtonLabel(text: String, icon: Int?) {
    if (icon != null) {
        EuroIcon(icon, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Dimens.small))
    }
    Text(text, textAlign = TextAlign.Center)
}

/** The main action of a screen; there is only one on each. */
@Composable
fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: Int? = null) =
    Button(
        onClick,
        modifier.heightIn(min = Dimens.mainButton),
        enabled,
        shape = MaterialTheme.shapes.medium,
        contentPadding = ButtonPadding,
    ) { ButtonLabel(text, icon) }

@Composable
fun SecondButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: Int? = null) =
    OutlinedButton(
        onClick,
        modifier.heightIn(min = Dimens.touch),
        enabled,
        shape = MaterialTheme.shapes.medium,
        contentPadding = ButtonPadding,
    ) { ButtonLabel(text, icon) }

@Composable
fun SearchField(query: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) = OutlinedTextField(
    query,
    onChange,
    modifier.fillMaxWidth(),
    placeholder = { Text(hint) },
    leadingIcon = { EuroIcon(R.drawable.ic_search) },
    singleLine = true,
)

/** Looks like a text field, but opens a list or a calendar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickerField(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    chosen: Boolean = true,
    icon: Int = R.drawable.ic_chevron_right,
) {
    val interaction = remember { MutableInteractionSource() }
    val colors = OutlinedTextFieldDefaults.colors()
    val textColor = when {
        !enabled -> colors.disabledTextColor
        chosen -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraSmall)
            .clickable(interaction, LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(top = 8.dp)
            .defaultMinSize(minHeight = 56.dp),
        propagateMinConstraints = true,
    ) {
        OutlinedTextFieldDefaults.DecorationBox(
            value = value,
            innerTextField = { Text(value, color = textColor, style = MaterialTheme.typography.bodyLarge) },
            enabled = enabled,
            singleLine = false,
            visualTransformation = VisualTransformation.None,
            interactionSource = interaction,
            label = { Text(label) },
            trailingIcon = { EuroIcon(icon) },
            colors = colors,
        )
    }
}

/** Two equal choices at the top of a list. [options] are pairs of a label and a test tag. */
@Composable
fun SwitchTabs(options: List<Pair<String, String>>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(Modifier.selectableGroup().height(IntrinsicSize.Min)) {
            options.forEachIndexed { index, (label, tag) ->
                SwitchTab(label, active = index == selected, Modifier.weight(1f).testTag(tag)) { onSelect(index) }
            }
        }
    }
}

@Composable
private fun SwitchTab(label: String, active: Boolean, modifier: Modifier, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxHeight()
            .heightIn(min = Dimens.touch)
            .clip(MaterialTheme.shapes.medium)
            .selectable(active, role = Role.Tab, onClick = onSelect)
            .padding(3.dp),
        propagateMinConstraints = true,
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = if (active) colors.primaryContainer else Color.Transparent,
            contentColor = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
        ) {
            Box(Modifier.padding(horizontal = Dimens.tiny), contentAlignment = Alignment.Center) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun Badge(text: String, colors: BadgeColors, modifier: Modifier = Modifier) =
    Surface(modifier, shape = MaterialTheme.shapes.small, color = colors.container, contentColor = colors.content) {
        Text(
            text,
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun ErrorNote(text: String, modifier: Modifier = Modifier) = Surface(
    modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.errorContainer,
    contentColor = MaterialTheme.colorScheme.onErrorContainer,
) {
    Text(text, Modifier.padding(Dimens.gap), style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun EmptyNote(icon: Int, title: String, hint: String?, modifier: Modifier = Modifier) = Column(
    modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(Dimens.small),
) {
    EuroIcon(icon, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.outline)
    Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    if (hint != null) Text(
        hint,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

/** White card with a thin border, the same on every screen. */
@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick == null) OutlinedCard(modifier.fillMaxWidth(), colors = colors, border = border, content = content)
    else OutlinedCard(onClick, modifier.fillMaxWidth(), colors = colors, border = border, content = content)
}

/** Stays at the bottom of the screen, next to the thumb. */
@Composable
fun BottomPanel(content: @Composable ColumnScope.() -> Unit) =
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                Modifier.padding(horizontal = Dimens.screen, vertical = Dimens.gap),
                verticalArrangement = Arrangement.spacedBy(Dimens.small),
                content = content,
            )
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenBar(
    title: String,
    onClose: () -> Unit,
    closeLabel: String = "Закрыть",
    closeIcon: Int = R.drawable.ic_close,
    closeTag: String = "screen-close",
    enabled: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) = TopAppBar(
    title = { Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    expandedHeight = 56.dp,
    navigationIcon = { IconButton(onClose, Modifier.testTag(closeTag), enabled) { EuroIcon(closeIcon, closeLabel) } },
    actions = actions,
)

@Composable
fun FullScreenDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    closeTag: String = "screen-close",
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) = Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().fillMaxSize()) {
            ScreenBar(title, onDismiss, closeTag = closeTag, actions = actions)
            content()
        }
    }
}
