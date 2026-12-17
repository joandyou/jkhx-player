package com.jkhx.player.ui.screens.person

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jkhx.player.JkhxApplication
import com.jkhx.player.R
import com.jkhx.player.core.model.MovieItem
import com.jkhx.player.core.model.PersonDetail
import com.jkhx.player.core.network.tmdb.TmdbConfig
import com.jkhx.player.ui.theme.AppTheme
import com.jkhx.player.ui.theme.ShapeTokens
import com.jkhx.player.ui.theme.tvFocusableItem

@Composable
fun PersonDetailScreen(
    personId: Long?,
    personName: String,
    initialProfileUrl: String?,
    onBack: () -> Unit,
    onSearchMovie: (query: String) -> Unit
) {
    val context = LocalContext.current
    val tmdbRepo = remember { JkhxApplication.instance.tmdbRepository }

    var personDetail by remember { mutableStateOf<PersonDetail?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var hasTmdbKey by remember { mutableStateOf(TmdbConfig.hasApiKey()) }
    var bioExpanded by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = All, 1 = Movies, 2 = Series

    LaunchedEffect(personId, personName) {
        hasTmdbKey = TmdbConfig.hasApiKey()
        if (!hasTmdbKey) {
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        personDetail = runCatching {
            tmdbRepo.getPersonDetail(personId = personId, personName = personName)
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
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isWide = maxWidth > maxHeight || maxWidth >= 600.dp
        val heroHeight = if (isWide) {
            (maxHeight * 0.68f).coerceIn(240.dp, 420.dp)
        } else {
            (maxWidth * 1.18f).coerceIn(420.dp, 520.dp)
        }
        val heroBackdrop = personDetail?.featuredBackdropUrl?.takeIf { it.isNotBlank() } ?: displayPhoto
        val hasFeaturedBackdrop = !personDetail?.featuredBackdropUrl.isNullOrBlank()
        val columns = when {
            maxWidth >= 900.dp -> 5
            maxWidth >= 600.dp -> 4
            else -> 3
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Hero Showcase Diễn viên đồng bộ Màn hình Chi tiết phim
            item(key = "person_hero_showcase") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(heroHeight)
                ) {
                    if (!heroBackdrop.isNullOrBlank()) {
                        AsyncImage(
                            model = remember(heroBackdrop) {
                                ImageRequest.Builder(context)
                                    .data(heroBackdrop)
                                    .size(1280)
                                    .crossfade(true)
                                    .build()
                            },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(if (!hasFeaturedBackdrop) Modifier.blur(20.dp) else Modifier)
                        )
                    }

                    // Gradient đỉnh bảo vệ nút Back/Search
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp)
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color(0xB3000000),
                                    1.0f to Color.Transparent
                                )
                            )
                    )

                    // Gradient đáy chuyển mượt xuống nền chính
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(heroHeight * 0.65f)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.45f to MaterialTheme.colorScheme.background.copy(alpha = 0.68f),
                                    0.82f to MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                                    1.0f to MaterialTheme.colorScheme.background
                                )
                            )
                    )

                    if (isWide) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        0.0f to MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
                                        0.48f to MaterialTheme.colorScheme.background.copy(alpha = 0.45f),
                                        1.0f to Color.Transparent
                                    )
                                )
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .padding(start = 24.dp, end = 24.dp, top = 52.dp, bottom = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                PersonHeaderMeta(
                                    name = displayName,
                                    detail = personDetail,
                                    centered = false
                                )
                            }
                            val wideCardWidth = ((heroHeight * 0.62f).coerceIn(135.dp, 220.dp).value * (2f / 3f)).toInt()
                            PersonPortraitCard(photoUrl = displayPhoto, name = displayName, widthDp = wideCardWidth)
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .padding(start = 16.dp, end = 16.dp, top = 52.dp, bottom = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomCenter),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                val portraitCardWidth = ((heroHeight * 0.42f).coerceIn(165.dp, 210.dp).value * (2f / 3f)).toInt()
                                PersonPortraitCard(photoUrl = displayPhoto, name = displayName, widthDp = portraitCardWidth)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    PersonHeaderMeta(
                                        name = displayName,
                                        detail = personDetail,
                                        centered = true
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (isLoading) {
                item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.person_loading),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else if (personDetail == null) {
                item(key = "fallback_notice") {
                    Surface(
                        shape = ShapeTokens.Card,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AppTheme.dimens.space16, vertical = AppTheme.dimens.space12)
                    ) {
                        Column(
                            modifier = Modifier.padding(AppTheme.dimens.space16),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    if (!hasTmdbKey) R.string.person_no_tmdb_hint else R.string.person_not_found
                                ),
                                fontSize = 13.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = { onSearchMovie(displayName) },
                                shape = ShapeTokens.Button
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.person_search_movies_btn, displayName))
                            }
                        }
                    }
                }
            } else {
                // Tiểu sử (Biography)
                val bio = personDetail?.biography?.trim()
                if (!bio.isNullOrBlank()) {
                    item(key = "biography") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AppTheme.dimens.space16, vertical = AppTheme.dimens.space10)
                        ) {
                            Text(
                                text = stringResource(R.string.person_biography),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = bio,
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (bioExpanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (bio.length > 180) {
                                Text(
                                    text = stringResource(
                                        if (bioExpanded) R.string.person_show_less else R.string.person_show_more
                                    ),
                                    fontSize = 13.sp,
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

                // Tác phẩm tham gia + Tab lọc
                if (allCredits.isNotEmpty()) {
                    item(key = "filmography_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = AppTheme.dimens.space10)
                        ) {
                            Text(
                                text = stringResource(R.string.person_filmography),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.padding(horizontal = AppTheme.dimens.space16)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = AppTheme.dimens.space16),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item {
                                    FilterChip(
                                        selected = selectedTab == 0,
                                        onClick = { selectedTab = 0 },
                                        modifier = Modifier.tvFocusableItem(cornerRadius = 8.dp, focusedScale = 1.04f),
                                        label = {
                                            Text(stringResource(R.string.person_tab_all, allCredits.size), fontSize = 12.5.sp)
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    )
                                }
                                if (movieCredits.isNotEmpty()) {
                                    item {
                                        FilterChip(
                                            selected = selectedTab == 1,
                                            onClick = { selectedTab = 1 },
                                            modifier = Modifier.tvFocusableItem(cornerRadius = 8.dp, focusedScale = 1.04f),
                                            label = {
                                                Text(stringResource(R.string.person_tab_movies, movieCredits.size), fontSize = 12.5.sp)
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                            )
                                        )
                                    }
                                }
                                if (tvCredits.isNotEmpty()) {
                                    item {
                                        FilterChip(
                                            selected = selectedTab == 2,
                                            onClick = { selectedTab = 2 },
                                            modifier = Modifier.tvFocusableItem(cornerRadius = 8.dp, focusedScale = 1.04f),
                                            label = {
                                                Text(stringResource(R.string.person_tab_series, tvCredits.size), fontSize = 12.5.sp)
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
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
                                .padding(horizontal = AppTheme.dimens.space16, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { credit ->
                                PersonCreditCard(
                                    item = credit,
                                    onClick = { onSearchMovie(credit.name) },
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

        // Nút Back + Search nổi cố định góc trên giống Màn hình Chi tiết phim
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = AppTheme.dimens.space12, vertical = AppTheme.dimens.space8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.48f),
                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f)),
                modifier = Modifier.size(40.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.common_back),
                        tint = Color.White
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.48f),
                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f)),
                modifier = Modifier.size(40.dp)
            ) {
                IconButton(onClick = { onSearchMovie(displayName) }) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = stringResource(R.string.person_search_movies_btn, displayName),
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun PersonPortraitCard(
    photoUrl: String?,
    name: String,
    widthDp: Int
) {
    val context = LocalContext.current
    Card(
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
        modifier = Modifier
            .width(widthDp.dp)
            .aspectRatio(2f / 3f)
            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
    ) {
        if (!photoUrl.isNullOrBlank()) {
            AsyncImage(
                model = remember(photoUrl) {
                    ImageRequest.Builder(context)
                        .data(photoUrl)
                        .crossfade(true)
                        .build()
                },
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
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(48.dp)
                )
            }
        }
    }
}

@Composable
private fun PersonHeaderMeta(
    name: String,
    detail: PersonDetail?,
    centered: Boolean
) {
    val alignment = if (centered) TextAlign.Center else TextAlign.Start
    Text(
        text = name,
        fontSize = 24.sp,
        lineHeight = 29.sp,
        fontWeight = FontWeight.Black,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = alignment
    )

    detail?.knownForDepartment?.takeIf { it.isNotBlank() }?.let { dept ->
        Surface(
            shape = ShapeTokens.Chip,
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
            Icon(
                imageVector = Icons.Default.Cake,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = "${stringResource(R.string.person_born)}: $dateText",
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = alignment
            )
        }
    }

    detail?.placeOfBirth?.takeIf { it.isNotBlank() }?.let { place ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.LocationOn,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = place,
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = alignment,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PersonCreditCard(
    item: MovieItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .clip(ShapeTokens.Card)
            .tvFocusableItem(cornerRadius = 12.dp, focusedScale = 1.04f)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(ShapeTokens.Card)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (!item.posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = remember(item.posterUrl) {
                        ImageRequest.Builder(context)
                            .data(item.posterUrl)
                            .crossfade(true)
                            .build()
                    },
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(28.dp)
                )
            }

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
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = Color(0xFFFFD700),
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = String.format(java.util.Locale.US, "%.1f", rating),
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
