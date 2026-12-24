package com.rcst20.currentmusic.engine

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** A separate score block: value first, source and voters alongside, no fabricated distribution. */
@Composable
internal fun CtDetailRatingSection(video: CtVideo, tv: OpenCtViewModel, onResolved: (CtVideo) -> Unit) {
    var film by remember(video.key) { mutableStateOf(tv.restoreSubject(video)) }
    var candidates by remember(video.key) { mutableStateOf(emptyList<CtVideo>()) }
    var loading by remember(video.key) { mutableStateOf(false) }
    var message by remember(video.key) { mutableStateOf<String?>(null) }
    var attempt by remember(video.key) { mutableIntStateOf(0) }
    var choose by remember(video.key) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    val ratingAccent = ctRatingColor(dark)
    suspend fun load(subject: CtVideo) {
        loading = true; message = null
        try {
            val resolved = tv.metadata.subject(subject, force = attempt > 0)
            film = ctWithSubject(film, resolved)
            tv.rememberSubject(film)
            onResolved(film)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { message = "豆瓣评分暂时无法更新" }
        finally { loading = false }
    }
    LaunchedEffect(video.key, video.year, video.subjectId, attempt) {
        film = tv.restoreSubject(ctWithDoubanSubject(video, film))
        onResolved(film)
        message = null
        if (film.subjectSite == "douban" && film.subjectId.isNotBlank()) load(film)
        else {
            loading = true
            try {
                candidates = tv.metadata.suggestions(video)
                val exact = candidates.filter {
                    ctTitleKey(it.title) == ctTitleKey(video.title) &&
                        video.year.isNotBlank() && it.year == video.year
                }
                if (exact.size == 1) load(exact.single())
                else message = if (candidates.isEmpty()) "未找到对应的豆瓣条目" else "选择对应版本，查看豆瓣评分"
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "豆瓣评分暂时不可用" }
            finally { loading = false }
        }
    }
    // A later detail response may carry a source-side Douban score; keep it when no score was resolved yet.
    LaunchedEffect(video.rating, video.ratingSource, video.ratingCount) {
        if (video.rating.isNotBlank() && (film.rating.isBlank() ||
                film.ratingSource != "豆瓣" && video.ratingSource == "豆瓣")
        ) {
            film = ctWithSubject(film, video)
            tv.rememberSubject(film)
            onResolved(film)
        }
    }
    val score = ctRatingValue(film.rating)
    CtSurfaceCard(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(
                    score.ifBlank { "—" },
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 36.sp),
                    fontWeight = FontWeight.Bold,
                    color = if (score.isNotBlank()) ratingAccent else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (film.ratingSource == "豆瓣" || score.isBlank()) "豆瓣评分" else "条目评分",
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                    )
                    if (score.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        repeat(5) { index ->
                            Text(
                                if ((score.toDoubleOrNull() ?: 0.0) >= (index + 1) * 2 - .5) "★" else "☆",
                                color = ratingAccent, fontSize = 15.sp
                            )
                        }
                    }
                    if (film.ratingCount > 0) {
                        Text("${film.ratingCount} 人评分", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (loading) {
                        Text("读取评分资料…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (film.subjectSite == "douban" && film.subjectId.matches(Regex("[0-9]{1,12}"))) {
                    FilledTonalButton(
                        onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://movie.douban.com/subject/${film.subjectId}/"))) }
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) { Text("豆瓣 ↗", style = MaterialTheme.typography.labelMedium) }
                }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (!loading && (message != null || film.subjectSite != "douban" || score.isBlank())) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (candidates.isNotEmpty()) TextButton(onClick = { choose = true }) { Text("选择豆瓣条目") }
                    TextButton(onClick = { attempt++ }) { Text("刷新评分") }
                }
            }
        }
    }
    if (choose) CtModalSheet(onDismissRequest = { choose = false }) {
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max = 480.dp),
            contentPadding = PaddingValues(CtDimens.Page),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { Text("选择对应的豆瓣版本", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 4.dp)) }
            items(candidates, key = { it.subjectId }) { subject ->
                CtSurfaceCard(onClick = { choose = false; scope.launch { load(subject) } }, shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(subject.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                        if (subject.year.isNotBlank()) Text(subject.year, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
