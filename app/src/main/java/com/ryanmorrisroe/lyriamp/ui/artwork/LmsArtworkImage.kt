package com.ryanmorrisroe.lyriamp.ui.artwork

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.Coil
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ErrorResult
import coil.request.ImageRequest
import com.ryanmorrisroe.lyriamp.LyriampApplication
import com.ryanmorrisroe.lyriamp.data.lms.LmsArtworkSource
import com.ryanmorrisroe.lyriamp.data.lms.LmsServerConnection
import com.ryanmorrisroe.lyriamp.data.lms.artworkSource
import com.ryanmorrisroe.lyriamp.logging.AppLog
import com.ryanmorrisroe.lyriamp.logging.AppLogTags
import io.ktor.http.HttpHeaders

@Composable
fun LmsArtworkImage(
    connection: LmsServerConnection?,
    artworkId: String?,
    artworkUrl: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholder: @Composable () -> Unit
) {
    val context = LocalContext.current
    val source = remember(connection, artworkId, artworkUrl) {
        connection?.artworkSource(artworkId, artworkUrl)
    }
    val request = remember(context, source) {
        source?.let { lmsArtworkImageRequest(context, it) }
    }
    val imageLoader = remember(context) {
        (context.applicationContext as? LyriampApplication)?.artworkImageLoader
            ?: Coil.imageLoader(context)
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        placeholder()
        request?.let {
            AsyncImage(
                model = it,
                imageLoader = imageLoader,
                contentDescription = contentDescription,
                modifier = Modifier.matchParentSize(),
                contentScale = contentScale
            )
        }
    }
}

internal fun lmsArtworkImageRequest(
    context: Context,
    source: LmsArtworkSource,
    sizePx: Int? = null
): ImageRequest = ImageRequest.Builder(context)
    .data(source.url)
    .memoryCachePolicy(CachePolicy.ENABLED)
    .diskCachePolicy(CachePolicy.ENABLED)
    .apply {
        source.authorizationHeader?.let { addHeader(HttpHeaders.Authorization, it) }
        sizePx?.let {
            size(it, it)
            allowHardware(false)
        }
    }
    .listener(ArtworkRequestLogger)
    .build()

private object ArtworkRequestLogger : ImageRequest.Listener {
    override fun onError(request: ImageRequest, result: ErrorResult) {
        AppLog.warning(
            AppLogTags.ARTWORK,
            "artwork.load_failed",
            result.throwable as? Exception
        )
    }
}
