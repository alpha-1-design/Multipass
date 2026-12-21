package com.multipass.lockscreen.ui.video

import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.multipass.lockscreen.data.FocusVideo
import com.multipass.lockscreen.data.VideoCatalog
import com.multipass.lockscreen.ui.theme.MultiPassTheme

/**
 * Productivity-only video shelf, played inside MultiPass.
 *
 * Videos stream through YouTube's own privacy-enhanced embed player
 * (youtube-nocookie.com). There is no search, no feed, no recommendations —
 * the only things that play are the curated shelf and the user's own
 * additions. The WebView refuses to navigate anywhere outside YouTube's
 * player ecosystem, so this screen stays exactly what it says it is.
 */
class FocusVideosActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MultiPassTheme {
                Surface(Modifier.fillMaxSize()) {
                    VideoApp()
                }
            }
        }
    }
}

@Composable
private fun VideoApp() {
    val context = LocalContext.current
    val app = context.applicationContext
    var reload by remember { mutableStateOf(0) }
    var playing by remember { mutableStateOf<FocusVideo?>(null) }
    var showAdd by remember { mutableStateOf(false) }

    val videos = remember(reload) { VideoCatalog.all(app) }

    val current = playing
    if (current != null) {
        PlayerPane(video = current, onBack = { playing = null })
        return
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp)) {
        Text(
            "Focus videos",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 26.dp),
        )
        Text(
            "Productivity only. These play inside MultiPass through YouTube's " +
                "own player — no feed, no recommendations, no rabbit hole.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
        )
        OutlinedButton(onClick = { showAdd = true }) { Text("Add a video link") }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 12.dp),
        ) {
            items(videos, key = { it.id }) { video ->
                Card(
                    onClick = { playing = video },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(video.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    video.channel,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (video.userAdded) {
                                TextButton(onClick = {
                                    VideoCatalog.remove(app, video.id)
                                    reload++
                                }) { Text("Remove") }
                            }
                        }
                        if (video.note.isNotBlank()) {
                            Text(
                                video.note,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.padding(bottom = 20.dp)) }
        }
    }

    if (showAdd) {
        var link by remember { mutableStateOf("") }
        var title by remember { mutableStateOf("") }
        val parsedId = VideoCatalog.parseVideoId(link)
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add a focus video") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Paste a YouTube link. Only this video will play here, " +
                            "through YouTube's own player.",
                        fontSize = 13.sp,
                    )
                    OutlinedTextField(
                        value = link,
                        onValueChange = { link = it },
                        label = { Text("YouTube link or video ID") },
                        singleLine = true,
                    )
                    if (link.isNotBlank() && parsedId == null) {
                        Text(
                            "That does not look like a YouTube link yet.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it.take(80) },
                        label = { Text("What it is (optional)") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = parsedId != null,
                    onClick = {
                        VideoCatalog.add(
                            app,
                            FocusVideo(
                                id = parsedId!!, // checked above
                                title = title.ifBlank { "Your video" },
                                channel = "Your library",
                                note = "",
                                userAdded = true,
                            ),
                        )
                        showAdd = false
                        reload++
                    },
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun PlayerPane(video: FocusVideo, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack) { Text("Back") }
            Spacer(Modifier.weight(1f))
        }
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp)),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest,
                        ): Boolean {
                            // Allow only YouTube's player ecosystem; anything
                            // else (share links, embed logos, ads) is refused
                            // so this screen cannot become a browser.
                            val url = request.url.toString()
                            val allowed =
                                url.startsWith("https://www.youtube-nocookie.com") ||
                                    url.startsWith("https://www.youtube.com") ||
                                    url.startsWith("https://s.ytimg.com") ||
                                    url.startsWith("https://i.ytimg.com") ||
                                    url.startsWith("https://www.google.com") ||
                                    url.contains("googlevideo.com")
                            return !allowed
                        }
                    }
                    val html = "<html><body style=\"margin:0;padding:0;background:#000;\">" +
                        "<iframe width=\"100%\" height=\"100%\" " +
                        "src=\"https://www.youtube-nocookie.com/embed/${video.id}?rel=0&playsinline=1&modestbranding=1\" " +
                        "frameborder=\"0\" allow=\"accelerometer; autoplay; encrypted-media; " +
                        "gyroscope; picture-in-picture; fullscreen\" allowfullscreen></iframe>" +
                        "</body></html>"
                    loadDataWithBaseURL(
                        "https://www.youtube-nocookie.com",
                        html,
                        "text/html",
                        "utf-8",
                        null,
                    )
                }
            },
            onRelease = { it.destroy() },
        )
        Column(Modifier.padding(20.dp)) {
            Text(video.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                video.channel,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (video.note.isNotBlank()) {
                Text(
                    video.note,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}
