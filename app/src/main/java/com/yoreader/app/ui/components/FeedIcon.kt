package com.yoreader.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.yoreader.app.R
import com.yoreader.app.nostr.NostrSource

/** A source's icon: the Nostr ostrich for people followed over Nostr, else the RSS sign. */
@Composable
fun FeedIcon(url: String, modifier: Modifier = Modifier) {
    if (url.startsWith(NostrSource.PREFIX)) {
        Icon(painterResource(R.drawable.ic_nostr), contentDescription = null, modifier = modifier)
    } else {
        Icon(Icons.Default.RssFeed, contentDescription = null, modifier = modifier)
    }
}
