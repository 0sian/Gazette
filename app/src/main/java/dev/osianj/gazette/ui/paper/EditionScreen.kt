package dev.osianj.gazette.ui.paper

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.osianj.gazette.engine.PageKind
import dev.osianj.gazette.ui.theme.Paper
import dev.osianj.gazette.ui.theme.paperBackground
import kotlinx.coroutines.delay

/** Callbacks for the menu revealed by tapping the paper. */
data class PaperMenuActions(
    val onRefresh: () -> Unit,
    val onArchive: () -> Unit,
    val onSettings: () -> Unit,
)

const val MENU_AUTO_HIDE_MS = 3_000L

/**
 * Today's paper, full screen and chrome-free. Swipe to turn pages; tap anywhere that isn't a
 * story to reveal the menu button, which hides itself again after a few seconds.
 */
@Composable
fun EditionScreen(
    edition: EditionUi,
    now: Long,
    onOpenArticle: (ArticleUi) -> Unit,
    menu: PaperMenuActions,
    modifier: Modifier = Modifier,
    status: String? = null,
    pagerState: PagerState = rememberPagerState { edition.layout.pages.size },
    reduceMotion: Boolean = rememberReduceMotion(),
    initialMenuVisible: Boolean = false,
) {
    var menuVisible by rememberSaveable { mutableStateOf(initialMenuVisible) }
    val shadow = Paper.colors.shadow
    Box(
        modifier
            .fillMaxSize()
            .background(Paper.colors.shadow.copy(alpha = 0.85f)),
    ) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            key = { it },
        ) { index ->
            val page = edition.layout.pages[index]
            val pageModifier = Modifier
                .fillMaxSize()
                .pageTurn(pagerState, index, enabled = !reduceMotion, shadow = shadow)
                .pointerInput(Unit) { detectTapGestures(onTap = { menuVisible = !menuVisible }) }
            if (page.kind == PageKind.END) {
                EndPage(edition, pageModifier)
            } else {
                StoryPage(edition, page, pageNumber = index + 1, now = now, onOpen = onOpenArticle, modifier = pageModifier)
            }
        }

        MenuOverlay(visible = menuVisible, actions = menu, onDismiss = { menuVisible = false })

        status?.let { StatusSlip(it, Modifier.align(Alignment.BottomCenter)) }
    }
}

@Composable
private fun MenuOverlay(visible: Boolean, actions: PaperMenuActions, onDismiss: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    // Auto-hide, unless the menu itself is open.
    LaunchedEffect(visible, expanded) {
        if (visible && !expanded) {
            delay(MENU_AUTO_HIDE_MS)
            onDismiss()
        }
    }
    val colors = Paper.colors
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(10.dp), contentAlignment = Alignment.TopEnd) {
        AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
            Box {
                IconButton(
                    onClick = { expanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.ink.copy(alpha = 0.88f))
                        .semantics { contentDescription = "Menu" },
                ) {
                    Icon(Icons.Rounded.Menu, contentDescription = null, tint = colors.paper)
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = {
                        expanded = false
                        onDismiss()
                    },
                    modifier = Modifier.background(colors.paper),
                ) {
                    fun item(label: String, action: () -> Unit) = @Composable {
                        DropdownMenuItem(
                            text = { Text(label, style = Paper.type.body.copy(color = colors.ink)) },
                            onClick = {
                                expanded = false
                                onDismiss()
                                action()
                            },
                        )
                    }
                    item("Refresh today's edition", actions.onRefresh)()
                    item("Archive", actions.onArchive)()
                    item("Settings", actions.onSettings)()
                }
            }
        }
    }
}

/** A small printed slip at the foot of the page, e.g. "Updating today's edition…". */
@Composable
private fun StatusSlip(text: String, modifier: Modifier = Modifier) {
    val colors = Paper.colors
    Box(
        modifier
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(bottom = 34.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(colors.ink.copy(alpha = 0.9f))
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        BasicText(text, style = Paper.type.kicker.copy(color = colors.paper))
    }
}

/** A full-screen paper page for when there's no edition to show. */
@Composable
fun PaperMessage(
    title: String,
    body: String,
    menu: PaperMenuActions,
    modifier: Modifier = Modifier,
    status: String? = null,
    /** An optional button under the message, e.g. "Add feeds" on first run. */
    action: Pair<String, () -> Unit>? = null,
) {
    var menuVisible by rememberSaveable { mutableStateOf(true) }
    val type = Paper.type
    val colors = Paper.colors
    Box(
        modifier
            .fillMaxSize()
            .paperBackground()
            .pointerInput(Unit) { detectTapGestures(onTap = { menuVisible = !menuVisible }) },
    ) {
        Column(
            Modifier.align(Alignment.Center).padding(horizontal = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(MASTHEAD_TITLE, style = type.masthead.copy(color = colors.ink))
            Spacer(Modifier.height(10.dp))
            Rule(1.dp)
            Spacer(Modifier.height(28.dp))
            BasicText(title, style = type.secondaryHeadline.copy(color = colors.ink, textAlign = TextAlign.Center))
            Spacer(Modifier.height(10.dp))
            BasicText(body, style = type.body.copy(color = colors.inkMuted, textAlign = TextAlign.Center))
            action?.let { (label, onClick) ->
                Spacer(Modifier.height(26.dp))
                BasicText(
                    label.uppercase(),
                    style = type.kicker.copy(color = colors.paper, fontSize = 13.sp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.ink)
                        .clickable(role = Role.Button, onClick = onClick)
                        .padding(horizontal = 22.dp, vertical = 13.dp),
                )
            }
        }
        MenuOverlay(visible = menuVisible, actions = menu, onDismiss = { menuVisible = false })
        status?.let { StatusSlip(it, Modifier.align(Alignment.BottomCenter)) }
    }
}

/** True when the system's animator duration scale is zero ("Remove animations"). */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}
