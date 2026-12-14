package com.movexa.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.movexa.app.data.ContentRow
import com.movexa.app.data.MediaItem
import com.movexa.app.data.MediaKind
import com.movexa.app.data.formatViews

@Composable
fun PosterImage(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    Box(modifier.background(NovaColors.SurfaceElevated)) {
        if (url.isNullOrBlank()) {
            Icon(
                Icons.Filled.Movie,
                contentDescription = null,
                tint = NovaColors.TextTertiary,
                modifier = Modifier.align(Alignment.Center).size(36.dp),
            )
        } else {
            AsyncImage(
                model = url,
                contentDescription = title,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun Badge(text: String, container: Color, content: Color = Color.White) {
    Box(
        Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(container)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = content, maxLines = 1)
    }
}

@Composable
fun MediaCard(item: MediaItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    Column(modifier.clickable(onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.76f)
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, Brush.verticalGradient(listOf(LocalAccent.current.primary.copy(alpha = 0.8f), NovaColors.CardBorder)), RoundedCornerShape(16.dp))
        ) {
            PosterImage(item.posterUrl, item.title, Modifier.fillMaxSize())
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.72f),
                        )
                    )
            )
            if (item.kind == MediaKind.LIVE) {
                Box(Modifier.align(Alignment.TopStart).padding(7.dp)) {
                    Badge("LIVE", Color(0xFFE53935))
                }
            }
            Row(
                Modifier.align(Alignment.BottomStart).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape)
                        .background(accent.primary.copy(alpha = 0.92f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.PlayArrow, contentDescription = "Play",
                        tint = Color.White, modifier = Modifier.size(15.dp),
                    )
                }
                item.runtime?.let {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        it, style = MaterialTheme.typography.labelSmall, color = Color.White,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            item.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = NovaColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = listOfNotNull(
            item.year,
            item.views?.let { formatViews(it) },
            item.group,
        ).joinToString("  ·  ")
        if (meta.isNotBlank()) {
            Text(
                meta,
                style = MaterialTheme.typography.bodySmall,
                color = NovaColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ChannelCard(item: MediaItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(NovaColors.Surface)
            .border(1.dp, NovaColors.CardBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.94f)),
            contentAlignment = Alignment.Center,
        ) {
            if (item.posterUrl.isNullOrBlank()) {
                Icon(
                    Icons.Filled.LiveTv, contentDescription = null,
                    tint = NovaColors.TextTertiary, modifier = Modifier.size(34.dp),
                )
            } else {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            item.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = NovaColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFE53935)))
            Text(
                item.group ?: "Live",
                style = MaterialTheme.typography.bodySmall,
                color = NovaColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ContentRowSection(row: ContentRow, onItem: (MediaItem) -> Unit, onSeeAll: () -> Unit = {}) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (row.title.contains("trend", ignoreCase = true) || row.title.contains("popular", ignoreCase = true)) Icons.Filled.TrendingUp else Icons.Filled.LocalFireDepartment,
                contentDescription = null,
                tint = LocalAccent.current.primary,
                modifier = Modifier.size(25.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(row.title, style = MaterialTheme.typography.titleLarge, color = NovaColors.TextPrimary, modifier = Modifier.weight(1f))
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onSeeAll).padding(start = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("See all", style = MaterialTheme.typography.labelLarge, color = LocalAccent.current.primary)
                Icon(Icons.Filled.KeyboardArrowRight, contentDescription = "See all", tint = LocalAccent.current.primary, modifier = Modifier.size(21.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            items(row.items, key = { it.key }) { item ->
                if (item.kind == MediaKind.LIVE) {
                    ChannelCard(item, onClick = { onItem(item) }, modifier = Modifier.width(150.dp))
                } else {
                    MediaCard(item, onClick = { onItem(item) }, modifier = Modifier.width(148.dp))
                }
            }
        }
    }
}

@Composable
fun ShimmerBox(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val offset by transition.animateFloat(
        initialValue = -400f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmerOffset",
    )
    Box(
        modifier.background(
            Brush.linearGradient(
                colors = listOf(
                    NovaColors.SurfaceElevated,
                    Color(0xFF2A2A3A),
                    NovaColors.SurfaceElevated,
                ),
                start = Offset(offset, 0f),
                end = Offset(offset + 420f, 0f),
            )
        )
    )
}

@Composable
fun HomeSkeleton() {
    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        ShimmerBox(
            Modifier.fillMaxWidth().height(430.dp)
        )
        Spacer(Modifier.height(26.dp))
        ShimmerBox(
            Modifier.padding(horizontal = 18.dp).width(180.dp).height(22.dp)
                .clip(RoundedCornerShape(6.dp))
        )
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            repeat(3) {
                Column {
                    ShimmerBox(
                        Modifier.width(128.dp).aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(Modifier.height(8.dp))
                    ShimmerBox(Modifier.width(105.dp).height(14.dp).clip(RoundedCornerShape(4.dp)))
                }
            }
        }
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.ErrorOutline, contentDescription = null,
            tint = NovaColors.TextTertiary, modifier = Modifier.size(52.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            "Something went wrong",
            style = MaterialTheme.typography.titleLarge,
            color = NovaColors.TextPrimary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = NovaColors.TextSecondary,
        )
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(containerColor = LocalAccent.current.primary),
            shape = RoundedCornerShape(12.dp),
        ) { Text("Try again", color = Color.White) }
    }
}

@Composable
fun EmptyState(title: String, message: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.Movie, contentDescription = null,
            tint = NovaColors.TextTertiary, modifier = Modifier.size(52.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = NovaColors.TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = NovaColors.TextSecondary,
        )
    }
}

@Composable
fun ProgressBarWithLabel(progress: Float, label: String) {
    Column {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
            color = LocalAccent.current.primary,
            trackColor = NovaColors.SurfaceElevated,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = NovaColors.TextSecondary,
        )
    }
}
