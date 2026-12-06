package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.firestore.UiState
import com.example.localization.LocalAgoStrings
import com.example.ui.components.AgoAvatar
import com.example.ui.theme.*
import com.example.ui.viewmodel.AgoViewModel
import com.example.util.MediaUtils
import com.example.util.SoundEffects

@Composable
fun SearchScreen(
    vm: AgoViewModel,
    myProfileId: String,
    onOpenUserProfile: (String) -> Unit,
    onOpenLightbox: (String) -> Unit
) {
    val strings = LocalAgoStrings.current
    val allUsers by vm.allUsers.collectAsState()
    val postsState by vm.postsState.collectAsState()
    val privateAcct by vm.privateAccount.collectAsState()
    val blocked = privateAcct?.blockedUids?.toSet() ?: emptySet()

    var query by remember { mutableStateOf("") }

    val posts = (postsState as? UiState.Success)?.data?.filter { it.authorId !in blocked } ?: emptyList()
    val visibleUsers = allUsers.filter { it.userId != myProfileId && it.userId !in blocked }

    val matchingUsers = remember(query, visibleUsers) {
        if (query.isBlank()) visibleUsers
        else visibleUsers.filter {
            it.fullName.contains(query, ignoreCase = true) ||
                it.username.contains(query, ignoreCase = true)
        }
    }

    val matchingPosts = remember(query, posts) {
        if (query.isBlank()) posts.sortedByDescending { it.likesCount + it.commentsCount }
        else posts.filter {
            it.caption.contains(query, ignoreCase = true) ||
                it.authorUsername.contains(query, ignoreCase = true) ||
                it.authorName.contains(query, ignoreCase = true)
        }
    }

    val trendingTags = remember(posts) {
        posts.flatMap { Regex("#\\w+").findAll(it.caption).map { m -> m.value }.toList() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(10)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("${strings.search} AGO...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = AgoCaramel) },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth().testTag("search_input")
            )
        }

        if (trendingTags.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.TrendingUp, contentDescription = null, tint = AgoCaramel)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.trendingTab, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(trendingTags) { tag ->
                        Surface(
                            color = AgoLatte,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.clickable { query = tag }
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelLarge,
                                color = AgoEspresso,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "People (${matchingUsers.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        items(matchingUsers, key = { it.userId }) { user ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        SoundEffects.playClick()
                        onOpenUserProfile(user.userId)
                    }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AgoAvatar(
                        photoBase64 = user.photoBase64,
                        contentDescription = user.fullName,
                        size = 48.dp,
                        ringColor = AgoCaramel,
                        onClick = { onOpenUserProfile(user.userId) },
                        onLongPressOpenLightbox = onOpenLightbox
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(user.fullName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text("@${user.username}", style = MaterialTheme.typography.bodyMedium, color = AgoCaramel)
                    }
                    Text(
                        text = "${user.followersCount} ${strings.followers}",
                        style = MaterialTheme.typography.labelSmall,
                        color = AgoCaramel
                    )
                }
            }
        }

        item {
            Text(
                text = "${strings.trendingTab} ${strings.posts} (${matchingPosts.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        items(matchingPosts.chunked(2), key = { row -> row.joinToString("_") { it.id } }) { rowPosts ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowPosts.forEach { post ->
                    val bmp = remember(post.mediaBase64) { MediaUtils.decodeBase64Bitmap(post.mediaBase64) }
                    Surface(
                        color = AgoLatte,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(170.dp)
                            .clickable { onOpenUserProfile(post.authorId) }
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = post.caption,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .background(AgoEspresso.copy(alpha = 0.65f))
                                    .padding(8.dp)
                            ) {
                                Text(
                                    text = "@${post.authorUsername} • ❤ ${post.likesCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AgoWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (rowPosts.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
