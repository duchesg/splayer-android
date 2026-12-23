package app.splayer.mobile.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.splayer.mobile.Haptics
import app.splayer.mobile.NavTab
import app.splayer.mobile.R

@Composable
internal fun MusicNavigation(tabs: List<NavTab>, selectedTab: Int, onSelect: (Int) -> Unit) {
    val view = LocalView.current
    val active = if (selectedTab == 3) 0 else selectedTab
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 7.dp, vertical = 4.dp)) {
        val slot = maxWidth / tabs.size
        val barWidth = minOf(slot - 4.dp, 55.dp)
        val position by animateDpAsState(
            targetValue = slot * tabs.indexOfFirst { it.index == active }.coerceAtLeast(0) + (slot - barWidth) / 2,
            animationSpec = spring(dampingRatio = .85f, stiffness = 610f), label = "navigationSlide",
        )
        Box(Modifier.offset(x = position, y = 1.dp).size(barWidth, 31.dp)
            .background(colors.primary.copy(alpha = .13f), CircleShape))
        Row(Modifier.selectableGroup()) {
            tabs.forEach { tab ->
                val selected = active == tab.index
                val color by animateColorAsState(if (selected) colors.primary else colors.onSurfaceVariant, label = "navColor")
                val scale by animateFloatAsState(if (selected) 1.07f else 1f,
                    spring(dampingRatio = .63f, stiffness = 530f), label = "navIcon")
                val icon = when {
                    selected && tab.index == 1 -> R.drawable.ic_heart_fill
                    selected && tab.index == 2 -> R.drawable.ic_bookmark_fill
                    else -> tab.iconRes
                }
                Column(Modifier.weight(1f).clip(MaterialTheme.shapes.large)
                    .selectable(selected, role = Role.Tab) {
                        if (selectedTab != tab.index) Haptics.tick(view)
                        onSelect(tab.index)
                    }.heightIn(min = 55.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(33.dp), contentAlignment = Alignment.Center) {
                        Icon(painterResource(icon), null, Modifier.size(21.dp).graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }, tint = color)
                    }
                    Text(tab.label, color = color, style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
