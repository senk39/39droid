package io.github.senk39.droid39.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.senk39.droid39.App
import io.github.senk39.droid39.core.Text as T
import io.github.senk39.droid39.data.TrackRow
import io.github.senk39.droid39.ui.Icons39
import io.github.senk39.droid39.ui.Nav
import io.github.senk39.droid39.ui.Route
import io.github.senk39.droid39.ui.theme.C39
import io.github.senk39.droid39.ui.theme.LocalAccent
import kotlinx.coroutines.delay

/** Komunikat w aplikacji (zamiast systemowego dymka): panel nad mini-odtwarzaczem, z opcjonalnym przyciskiem. */
data class Notice(
    val title: String,
    val text: String? = null,
    val icon: ImageVector = Icons39.Queue,
    val actionLabel: String? = null,
    val action: (() -> Unit)? = null,
    val id: Long = System.nanoTime(),
)

object Notices {
    var current by mutableStateOf<Notice?>(null)
        private set

    fun show(n: Notice) { current = n }
    fun dismiss(n: Notice? = null) { if (n == null || current?.id == n.id) current = null }
}

/**
 * Dodanie utworów do kolejki użytkownika ([next] – „Odtwórz następny”, inaczej na koniec kolejki) z komunikatem
 * w stylu aplikacji i przyciskiem „Pokaż kolejkę”.
 */
fun addToQueue(rows: List<TrackRow>, next: Boolean) {
    if (rows.isEmpty()) return
    val player = App.graph.player
    if (next) player.playNext(rows) else player.enqueue(rows)
    Notices.show(
        Notice(
            title = if (next) "Zagrają jako następne" else "Dodano do kolejki",
            text = if (rows.size == 1) "${rows[0].title.ifEmpty { rows[0].rel.substringAfterLast('/') }} – ${rows[0].artist}"
            else T.tracks(rows.size),
            icon = if (next) Icons39.PlaylistPlay else Icons39.Queue,
            actionLabel = "Pokaż kolejkę",
            action = { Nav.playerOpen = false; Nav.go(Route.Queue) },
        )
    )
}

/** Miejsce na komunikaty – na dole ekranu, nad mini-odtwarzaczem; znika po kilku sekundach albo przesunięciem w dół. */
@Composable
fun NoticeHost(modifier: Modifier = Modifier) {
    val n = Notices.current
    var last by remember { mutableStateOf<Notice?>(null) }
    if (n != null) last = n
    LaunchedEffect(n?.id) {
        if (n != null) {
            delay(4500)
            Notices.dismiss(n)
        }
    }
    AnimatedVisibility(
        visible = n != null,
        modifier = modifier,
        enter = slideInVertically { it / 2 } + fadeIn(),
        exit = slideOutVertically { it / 2 } + fadeOut(),
    ) {
        val shown = last ?: return@AnimatedVisibility
        NoticePanel(shown)
    }
}

@Composable
private fun NoticePanel(n: Notice) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.padding(horizontal = 12.dp).widthIn(max = 520.dp).fillMaxWidth()
            .shadow(10.dp, shape).clip(shape).background(C39.Surface)
            .border(1.dp, accent.copy(alpha = 0.35f), shape)
            .pointerInput(n.id) { detectVerticalDragGestures { _, drag -> if (drag > 12) Notices.dismiss(n) } }
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(n.icon, null, Modifier.size(20.dp), tint = accent)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(n.title, color = C39.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (n.text != null) Text(n.text, color = C39.Text2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (n.actionLabel != null && n.action != null) {
            Text(
                n.actionLabel,
                Modifier.clip(RoundedCornerShape(50)).background(accent.copy(alpha = 0.14f))
                    .clickable { Notices.dismiss(n); n.action.invoke() }.padding(horizontal = 12.dp, vertical = 8.dp),
                color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            )
        }
        SmallIconButton(Icons39.Close, "Zamknij", tint = C39.Text3, size = 18.dp) { Notices.dismiss(n) }
    }
}
