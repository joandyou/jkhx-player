package com.jkhx.player.shared.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jkhx.player.core.model.MovieItem
import com.jkhx.player.core.model.PersonDetail
import com.jkhx.player.core.network.tmdb.TmdbConfig
import com.jkhx.player.shared.app.JkhxAppContainer
import com.jkhx.player.shared.ui.components.JkhxAsyncImage
import com.jkhx.player.shared.ui.i18n.LocalAppStrings
import com.jkhx.player.shared.ui.theme.ShapeTokens
import com.jkhx.player.shared.ui.theme.SharedAppTheme

@Composable
fun PersonDetailScreen(
    container: JkhxAppContainer,
    personId: Long?,
    personName: String,
    initialProfileUrl: String?,
    onBack: () -> Unit,
    onSearchQuery: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val dimens = SharedAppTheme.dimens
    val semantic = SharedAppTheme.colors

    var personDetail by remember { mutableStateOf<PersonDetail?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var hasTmdbKey by remember { mutableStateOf(TmdbConfig.hasApiKey()) }
    var bioExpanded by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(personId, personName) {
        hasTmdbKey = TmdbConfig.hasApiKey()
        if (!hasTmdbKey) {
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        personDetail = runCatching {
            container.tmdbRepository.getPersonDetail(personId = personId, personName = personName)
        }.getOrNull()
        isLoading = false
    }

    val displayName = personDetail?.name?.takeIf { it.isNotBlank() } ?: personName
    val displayPhoto = personDetail?.profileUrl?.takeIf { it.isNotBlank() } ?: initialProfileUrl?.takeIf { it.isNotBlank() }
    val movieCredits = personDetail?.movieCredits.orEmpty()
    val tvCredits = personDetail?.tvCredits.orEmpty()
    val allCredits = remember(movieCredits, tvCredits) {
        (movieCredits + tvCredits)
            .distinctBy { "${it.type}_${it.tmdbId ?: it.name}" }
            .sortedByDescending { it.rating ?: 0.0 }
    }
    val displayedCredits = remember(selectedTab, allCredits, movieCredits, tvCredits) {
        when (selectedTab) {
            1 -> movieCredits
            2 -> tvCredits
            else -> allCredits
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isWide = maxWidth > maxHeight || maxWidth >= 600.dp
        val columns = when {
            maxWidth >= 900.dp -> 5
            maxWidth >= 600.dp -> 4
            else -> 3
        }

        if (!displayPhoto.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
            ) {
                JkhxAsyncImage(
                    url = displayPhoto,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.28f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.40f),
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.84f),
                                    MaterialTheme.colorScheme.background
                                )
                            )
                        )
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item(key = "top_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = dimens.space12, vertical = dimens.space8),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.48f),
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back, tint = Color.White)
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.48f),
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        IconButton(onClick = { onSearchQuery(displayName) }) {
                            Icon(Icons.Default.Search, contentDescription = strings.personSearchMoviesBtn, tint = Color.White)
                        }
                    }
                }
            }

            item(key = "person_header") {
                if (isWide) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = dimens.space20, vertical = dimens.space8),
                        horizontalArrangement = Arrangement.spacedBy(dimens.space20),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SharedPersonPortrait(photoUrl = displayPhoto, name = displayName, widthDp = 136)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SharedPersonHeaderMeta(name = displayName, detail = personDetail, centered = false)
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = dimens.space16, vertical = dimens.space8),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SharedPersonPortrait(photoUrl = displayPhoto, name = displayName, widthDp = 124)
                        Spacer(modifier = Modifier.height(4.dp))
                        SharedPersonHeaderMeta(name = displayName, detail = personDetail, centered = true)
                    }
                }
            }

            if (isLoading) {
                item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(strings.personLoading, style = MaterialTheme.typography.bodySmall, color = semantic.subText)
                        }
                    }
                }
            } else if (personDetail == null) {
                item(key = "fallback") {
                    Surface(
                        shape = ShapeTokens.Card,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = dimens.space16, vertical = dimens.space12)
                    ) {
                        Column(
                            modifier = Modifier.padding(dimens.space16),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = if (!hasTmdbKey) strings.personNoTmdbHint else strings.personNotFound,
                                style = MaterialTheme.typography.bodyMedium,
                                color = semantic.subText,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = { onSearchQuery(displayName) },
                                shape = ShapeTokens.Button
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("${strings.personSearchMoviesBtn}: $displayName", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            } else {
                val bio = personDetail?.biography?.trim()
                if (!bio.isNullOrBlank()) {
                    item(key = "biography") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = dimens.space16, vertical = dimens.space10)
                        ) {
                            Text(
                                text = strings.personBiography,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = bio,
                                style = MaterialTheme.typography.bodyMedium,
                                color = semantic.subText,
                                maxLines = if (bioExpanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (bio.length > 180) {
                                Text(
                                    text = if (bioExpanded) strings.showLess else strings.showMore,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(top = 6.dp)
                                        .clickable { bioExpanded = !bioExpanded }
                                )
                            }
                        }
                    }
                }

                if (allCredits.isNotEmpty()) {
                    item(key = "filmography_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = dimens.space10)
                        ) {
                            Text(
                                text = strings.personFilmography,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.padding(horizontal = dimens.space16)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = dimens.space16),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item {
                                    FilterChip(
                                        selected = selectedTab == 0,
                                        onClick = { selectedTab = 0 },
                                        label = { Text("${strings.personTabAll} (${allCredits.size})", fontSize = 12.5.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = Color.White
                                        )
                                    )
                                }
                                if (movieCredits.isNotEmpty()) {
                                    item {
                                        FilterChip(
                                            selected = selectedTab == 1,
                                            onClick = { selectedTab = 1 },
                                            label = { Text("${strings.personTabMovies} (${movieCredits.size})", fontSize = 12.5.sp) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                                selectedLabelColor = Color.White
                                            )
                                        )
                                    }
                                }
                                if (tvCredits.isNotEmpty()) {
                                    item {
                                        FilterChip(
                                            selected = selectedTab == 2,
                                            onClick = { selectedTab = 2 },
                                            label = { Text("${strings.personTabSeries} (${tvCredits.size})", fontSize = 12.5.sp) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                                selectedLabelColor = Color.White
                                            )
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }

                    val rows = displayedCredits.chunked(columns)
                    items(rows) { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = dimens.space16, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { credit ->
                                SharedPersonCreditCard(
                                    item = credit,
                                    onClick = { onSearchQuery(credit.name) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(columns - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedPersonPortrait(
    photoUrl: String?,
    name: String,
    widthDp: Int
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
        modifier = Modifier
            .width(widthDp.dp)
            .aspectRatio(2f / 3f)
            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
    ) {
        if (!photoUrl.isNullOrBlank()) {
            JkhxAsyncImage(
                url = photoUrl,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    tint = SharedAppTheme.colors.subText,
                    modifier = Modifier.size(44.dp)
                )
            }
        }
    }
}

@Composable
private fun SharedPersonHeaderMeta(
    name: String,
    detail: PersonDetail?,
    centered: Boolean
) {
    val strings = LocalAppStrings.current
    val semantic = SharedAppTheme.colors
    val alignment = if (centered) TextAlign.Center else TextAlign.Start

    Text(
        text = name,
        fontSize = 23.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Black,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = alignment
    )

    detail?.knownForDepartment?.takeIf { it.isNotBlank() }?.let { dept ->
        Surface(
            shape = ShapeTokens.Badge,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        ) {
            Text(
                text = dept,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }
    }

    detail?.birthday?.takeIf { it.isNotBlank() }?.let { birth ->
        val death = detail.deathday?.takeIf { it.isNotBlank() }
        val dateText = if (death != null) "$birth — $death" else birth
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Default.Cake, contentDescription = null, tint = semantic.subText, modifier = Modifier.size(15.dp))
            Text(
                text = "${strings.personBorn}: $dateText",
                style = MaterialTheme.typography.bodySmall,
                color = semantic.subText,
                textAlign = alignment
            )
        }
    }

    detail?.placeOfBirth?.takeIf { it.isNotBlank() }?.let { place ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Default.LocationOn, contentDescription = null, tint = semantic.subText, modifier = Modifier.size(15.dp))
            Text(
                text = place,
                style = MaterialTheme.typography.bodySmall,
                color = semantic.subText,
                textAlign = alignment,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SharedPersonCreditCard(
    item: MovieItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = SharedAppTheme.colors
    Column(
        modifier = modifier
            .clip(ShapeTokens.Card)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(ShapeTokens.Card)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            JkhxAsyncImage(
                url = item.posterUrl ?: item.thumbUrl,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            item.rating?.takeIf { it > 0.0 }?.let { rating ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFFFD700), modifier = Modifier.size(11.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = "${(kotlin.math.round(rating * 10.0) / 10.0)}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
            item.year?.takeIf { it > 0 }?.let { yr ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                ) {
                    Text(
                        text = yr.toString(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = item.name,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 15.sp
        )
        item.category?.takeIf { it.isNotBlank() }?.let { role ->
            Text(
                text = role,
                fontSize = 10.5.sp,
                color = semantic.subText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
