package com.myform.ai.ui.library

import android.app.Activity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import com.myform.ai.data.local.ExerciseMediaEntity
import com.myform.ai.domain.i18n.tr
import com.myform.ai.service.ExerciseService
import com.myform.ai.ui.components.FitCard
import com.myform.ai.ui.components.InfoNote
import com.myform.ai.ui.theme.Fit
import android.content.pm.ActivityInfo
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.FullscreenListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

/**
 * Plays a YouTube video inside the app with YouTube's official IFrame player (no download, no
 * scraping; ads and view counts stay with YouTube). [onError] reports videos that are gone or whose
 * owner disabled embedding, so the screen can offer the next one or open YouTube instead.
 */
@Composable
fun YouTubePlayerBox(videoId: String, modifier: Modifier = Modifier, onError: (PlayerConstants.PlayerError) -> Unit = {}) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentOnError by rememberUpdatedState(onError)
    var player by remember { mutableStateOf<YouTubePlayer?>(null) }
    var fullscreen by remember { mutableStateOf<Pair<View, () -> Unit>?>(null) }

    val view = remember {
        YouTubePlayerView(context).apply {
            enableAutomaticInitialization = false
            val options = IFramePlayerOptions.Builder(context).controls(1).fullscreen(1).rel(0).ivLoadPolicy(3).build()
            initialize(object : AbstractYouTubePlayerListener() {
                override fun onReady(youTubePlayer: YouTubePlayer) { player = youTubePlayer }
                override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) { currentOnError(error) }
            }, options)
            addFullscreenListener(object : FullscreenListener {
                override fun onEnterFullscreen(fullscreenView: View, exitFullscreen: () -> Unit) { fullscreen = fullscreenView to exitFullscreen }
                override fun onExitFullscreen() { fullscreen = null }
            })
        }
    }

    DisposableEffect(lifecycle, view) {
        lifecycle.addObserver(view)
        onDispose {
            lifecycle.removeObserver(view)
            view.release()
        }
    }

    LaunchedEffect(videoId, player) { player?.cueVideo(videoId, 0f) }

    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black),
    ) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
    }

    fullscreen?.let { (fsView, exit) ->
        val activity = context as? Activity
        DisposableEffect(fsView) {
            val previous = activity?.requestedOrientation
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose { if (previous != null) activity.requestedOrientation = previous }
        }
        Dialog(onDismissRequest = exit, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        setBackgroundColor(android.graphics.Color.BLACK)
                        (fsView.parent as? ViewGroup)?.removeView(fsView)
                        addView(fsView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                    }
                },
                onRelease = { it.removeAllViews() },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}


/**
 * The exercise's YouTube videos: one plays in the app, "Another video" moves to the next one (and
 * asks the backend for more when the list runs out), and every title is listed below the player.
 */
@Composable
fun ExerciseVideos(
    youtube: List<ExerciseMediaEntity>,
    search: VideoSearchState,
    onFindMore: () -> Unit,
    onOpenYouTube: (String) -> Unit,
    onDelete: (ExerciseMediaEntity) -> Unit,
    youtubeSearchUrl: String,
) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val failed = remember { mutableStateListOf<String>() }
    val playable = youtube.filter { it.id !in failed }
    val current = playable.firstOrNull { it.id == selectedId } ?: playable.firstOrNull()
    var waitingForMore by remember { mutableStateOf(false) }

    // When a search adds videos after "Another video", move to the first new one.
    LaunchedEffect(youtube.size, search) {
        if (waitingForMore && search != VideoSearchState.SEARCHING) {
            waitingForMore = false
            val idx = playable.indexOfFirst { it.id == current?.id }
            playable.getOrNull(idx + 1)?.let { selectedId = it.id }
        }
    }

    FitCard(padding = PaddingValues(12.dp)) {
        Text(tr("Video demonstration", "فيديو الشرح"), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.size(8.dp))
        if (current == null) {
            when {
                search == VideoSearchState.SEARCHING -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(tr("Looking for a video on YouTube…", "جارٍ البحث عن فيديو في يوتيوب…"), style = MaterialTheme.typography.bodyMedium)
                }
                search == VideoSearchState.NOT_CONFIGURED -> InfoNote(
                    tr(
                        "No chosen video for this exercise yet. Automatic video search needs your MyForm AI server with a YouTube API key (Settings › AI coach). Meanwhile you can search YouTube and add a link with \"Add link\" below; it will play here.",
                        "لا يوجد فيديو مختار لهذا التمرين بعد. البحث التلقائي عن الفيديو يحتاج خادم MyForm AI الخاص بك مع مفتاح YouTube API (الإعدادات › المدرب الذكي). حتى ذلك الحين ابحث في يوتيوب وأضف الرابط من \"أضف رابطًا\" بالأسفل، وسيُشغَّل هنا.",
                    ),
                )
                failed.isNotEmpty() -> InfoNote(tr("None of the saved videos can be played inside the app.", "لا يمكن تشغيل أي من الفيديوهات المحفوظة داخل التطبيق."))
                else -> InfoNote(tr("No video found for this exercise yet.", "لم يُعثر على فيديو لهذا التمرين بعد."))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                if (search != VideoSearchState.NOT_CONFIGURED && search != VideoSearchState.SEARCHING) {
                    OutlinedButton(onClick = onFindMore) { Text(tr("Search again", "ابحث مجددًا")) }
                }
                TextButton(onClick = { onOpenYouTube(youtubeSearchUrl) }) { Text(tr("Search on YouTube", "ابحث في يوتيوب")) }
            }
            return@FitCard
        }

        key(current.id) {
            YouTubePlayerBox(
                videoId = ExerciseService.youtubeId(current.url)!!,
                onError = { failed += current.id; selectedId = null },
            )
        }
        Text(current.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(
            tr("${current.sourceName} · YouTube · ${playable.indexOf(current) + 1} of ${playable.size}", "${current.sourceName} · يوتيوب · ${playable.indexOf(current) + 1} من ${playable.size}"),
            style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted,
        )
        if (failed.isNotEmpty()) Text(
            tr("${failed.size} video(s) skipped: removed from YouTube or not allowed in other apps.", "تم تخطي ${failed.size} فيديو: محذوف من يوتيوب أو لا يسمح صاحبه بتشغيله خارج يوتيوب."),
            style = MaterialTheme.typography.labelSmall, color = Fit.colors.warn,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            val idx = playable.indexOf(current)
            val hasNext = idx < playable.lastIndex
            OutlinedButton(
                enabled = hasNext || (search != VideoSearchState.SEARCHING && search != VideoSearchState.NOT_CONFIGURED),
                onClick = {
                    if (hasNext) selectedId = playable[idx + 1].id
                    else if (search == VideoSearchState.NOTHING_NEW) selectedId = playable.first().id
                    else { waitingForMore = true; onFindMore() }
                },
            ) {
                if (search == VideoSearchState.SEARCHING) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.SkipNext, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("Another video", "فيديو آخر"))
            }
            TextButton(onClick = { onOpenYouTube(current.url) }) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(tr("YouTube app", "تطبيق يوتيوب"))
            }
        }
        if (playable.size > 1) {
            Column(Modifier.padding(top = 4.dp)) {
                playable.forEach { m ->
                    Row(
                        Modifier.fillMaxWidth().clickable { selectedId = m.id }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.PlayCircle, null, tint = if (m.id == current.id) Fit.colors.accent else Fit.colors.muted, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(m.sourceName, style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                        }
                        if (m.isUserAdded) IconButton(onClick = { onDelete(m) }) { Icon(Icons.Default.Delete, tr("Remove video", "إزالة الفيديو"), Modifier.size(18.dp)) }
                    }
                }
            }
        }
        Text(
            tr("Played with YouTube's official player; nothing is downloaded.", "يُشغَّل بمشغّل يوتيوب الرسمي، ولا يُنزَّل أي شيء."),
            style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 4.dp),
        )
    }
}
