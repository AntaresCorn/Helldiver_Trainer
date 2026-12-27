package cn.antares.helldiver_trainer.ui.wiki

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.MilitaryTech
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.antares.helldiver_trainer.MR
import cn.antares.helldiver_trainer.bridge.decodeImageBitmap
import cn.antares.helldiver_trainer.data.wiki.model.WikiDirection
import cn.antares.helldiver_trainer.data.wiki.model.WikiIndexItem
import cn.antares.helldiver_trainer.data.wiki.model.WikiKind
import cn.antares.helldiver_trainer.data.wiki.model.WikiResult
import cn.antares.helldiver_trainer.ic_arrow
import cn.antares.helldiver_trainer.util.widget.SuperButton
import cn.antares.helldiver_trainer.wiki.generated.WikiIconRegistry
import dev.icerock.moko.resources.compose.painterResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 资料库卡片默认背景色。 */
val WikiCardBg = Color(0xFF2B2B2B)

/** 资料库次级面板与筛选标签默认背景色。 */
val WikiPanelBg = Color(0xFF323232)

/** 资料库通用浅色半透明边框颜色。 */
val WikiBorderColor = Color.White.copy(alpha = 0.14f)

/**
 * 轻量进程内 WebP 解码缓存（仅供 Compose UI 主线程读写），容量上限 64 张，
 * 确保列表滚动、切换 Tab 与切换变体时零闪烁渲染。
 */
object WikiBitmapCache {
    private const val MAX_ENTRIES = 64
    private val cache = LinkedHashMap<String, ImageBitmap>()

    fun get(cacheKey: String): ImageBitmap? {
        val existing = cache.remove(cacheKey) ?: return null
        cache[cacheKey] = existing
        return existing
    }

    fun put(cacheKey: String, bitmap: ImageBitmap) {
        cache.remove(cacheKey)
        if (cache.size >= MAX_ENTRIES) {
            val eldestKey = cache.keys.firstOrNull()
            if (eldestKey != null) {
                cache.remove(eldestKey)
            }
        }
        cache[cacheKey] = bitmap
    }
}

/**
 * 通用 WebP 图像异步加载与缓存渲染组件：缓存命中时直接同步绘制，未命中时异步解码，
 * 加载中、缺失或解码失败时平滑展示 [fallback]。
 */
@Composable
fun WikiWebpImage(
    cacheKey: String,
    assetKey: String,
    loadBytes: suspend (String) -> WikiResult<ByteArray>,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    fallback: @Composable () -> Unit = {},
) {
    val cached = WikiBitmapCache.get(cacheKey)
    var loaded by remember(cacheKey, assetKey) { mutableStateOf(cached) }
    val bitmap = cached ?: loaded

    LaunchedEffect(cacheKey, assetKey) {
        if (WikiBitmapCache.get(cacheKey) != null) return@LaunchedEffect
        when (val res = loadBytes(assetKey)) {
            is WikiResult.Success -> {
                val decoded = withContext(Dispatchers.Default) { decodeImageBitmap(res.data) }
                if (decoded != null) {
                    WikiBitmapCache.put(cacheKey, decoded)
                    loaded = decoded
                }
            }

            else -> Unit
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
        )
    } else {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            fallback()
        }
    }
}

/**
 * 资料库统一样式的表面卡片容器，支持选中高亮态与可选点击事件。
 */
@Composable
fun WikiSurfaceCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val bg = if (selected) primary.copy(alpha = 0.16f) else WikiCardBg
    val border =
        if (selected) BorderStroke(1.5.dp, primary) else BorderStroke(1.dp, WikiBorderColor)
    val shape = RoundedCornerShape(10.dp)
    Surface(
        modifier = modifier
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = bg,
        border = border,
    ) {
        content()
    }
}

@Composable
fun WikiKindBadge(kind: WikiKind, extraLabel: String? = null) {
    val label = if (extraLabel.isNullOrBlank()) kind.labelZh else "${kind.labelZh} · $extraLabel"
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
            .border(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                RoundedCornerShape(6.dp),
            )
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.primary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * 资料库条目图标徽章：优先渲染本地注册的矢量图标，缺失时按大类回退为默认占位图标。
 */
@Composable
fun WikiIconBadge(
    iconKey: String?,
    kind: WikiKind,
    size: Dp = 44.dp,
) {
    val imageRes = WikiIconRegistry.resolve(iconKey)
    if (imageRes != null) {
        Image(
            painter = painterResource(imageRes),
            contentDescription = null,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(8.dp))
                .background(WikiPanelBg)
                .padding(4.dp),
        )
    } else {
        val fallbackIcon = when (kind) {
            WikiKind.STRATAGEM -> Icons.Rounded.MilitaryTech
            WikiKind.WEAPON -> Icons.Rounded.Shield
            WikiKind.ENEMY -> Icons.Rounded.BugReport
        }
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(8.dp))
                .background(WikiPanelBg)
                .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(size * 0.55f),
            )
        }
    }
}

/**
 * 战备呼叫方向箭头序列组件，按方向枚举旋转共用箭头图标并自动换行排列。
 */
@Composable
fun DirectionArrowRow(
    directions: List<WikiDirection>,
    arrowSize: Dp = 18.dp,
) {
    if (directions.isEmpty()) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        directions.forEach { dir ->
            Image(
                painter = painterResource(MR.images.ic_arrow),
                contentDescription = dir.name,
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .size(arrowSize)
                    .rotate(
                        when (dir) {
                            WikiDirection.UP -> -90f
                            WikiDirection.DOWN -> 90f
                            WikiDirection.LEFT -> 180f
                            WikiDirection.RIGHT -> 0f
                        },
                    ),
            )
        }
    }
}

/**
 * 资料库搜索栏组件，支持名称/型号/俗称文本检索；在战备分类页按需展示底部快捷方向符号（用于战备指令反查）。
 */
@Composable
fun WikiSearchBar(
    queryText: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    showDirectionShortcuts: Boolean = false,
    onSubmitSearch: () -> Unit = {},
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val triggerSubmit = {
        if (queryText.isNotBlank()) {
            keyboardController?.hide()
            onSubmitSearch()
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = queryText,
            onValueChange = onQueryChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { triggerSubmit() }),
            placeholder = {
                Text(
                    if (showDirectionShortcuts) {
                        "搜索战备名称、方向，或回车提问"
                    } else {
                        "搜索名称、型号、俗称，或回车提问"
                    },
                    color = Color.LightGray,
                    fontSize = 13.sp,
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            trailingIcon = {
                if (queryText.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                Icons.Rounded.Clear,
                                contentDescription = "清空",
                                tint = Color.LightGray,
                            )
                        }
                        IconButton(onClick = { triggerSubmit() }) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "确认搜索",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = WikiCardBg,
                unfocusedContainerColor = WikiCardBg,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = WikiBorderColor,
                cursorColor = MaterialTheme.colorScheme.primary,
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .onPreviewKeyEvent { event ->
                    if (
                        event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Enter || event.key == Key.NumPadEnter)
                    ) {
                        triggerSubmit()
                        true
                    } else {
                        false
                    }
                },
        )
        if (showDirectionShortcuts) {
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("方向反查：", color = Color.LightGray, fontSize = 12.sp)
                listOf("↑", "↓", "←", "→").forEach { symbol ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(WikiPanelBg)
                            .border(1.dp, WikiBorderColor, RoundedCornerShape(6.dp))
                            .clickable { onQueryChange(queryText + symbol) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            symbol,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WikiFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val primary = MaterialTheme.colorScheme.primary
    val bgColor = when {
        selected && enabled -> primary
        selected && !enabled -> primary.copy(alpha = 0.55f)
        !selected && enabled -> WikiPanelBg
        else -> WikiPanelBg.copy(alpha = 0.45f)
    }
    val borderColor = when {
        selected && enabled -> primary
        selected && !enabled -> primary.copy(alpha = 0.55f)
        !selected && enabled -> WikiBorderColor
        else -> Color.White.copy(alpha = 0.08f)
    }
    val textColor = when {
        selected && enabled -> MaterialTheme.colorScheme.onPrimary
        selected && !enabled -> MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
        !selected && enabled -> Color.White
        else -> Color.White.copy(alpha = 0.35f)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
fun WikiErrorBox(
    message: String,
    showRetry: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WikiSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(message, color = Color(0xFFFF8A80), fontSize = 14.sp)
            if (showRetry) {
                Spacer(Modifier.height(10.dp))
                SuperButton(text = "重试", icon = Icons.Rounded.Refresh, onClick = onRetry)
            }
        }
    }
}

/**
 * 资料库检索结果列表项卡片，展示图标、名称、大类细分标签以及战备方向序列或摘要。
 */
@Composable
fun WikiIndexItemCard(
    item: WikiIndexItem,
    selected: Boolean,
    onClick: () -> Unit,
    onLoadPortraitBytes: (suspend (String) -> WikiResult<ByteArray>)? = null,
) {
    val subTag = when (item.kind) {
        WikiKind.STRATAGEM -> item.stratagemCategory?.labelZh
        WikiKind.WEAPON -> listOfNotNull(item.weaponSlot?.labelZh, item.weaponClass?.labelZh)
            .joinToString(" · ")
            .ifBlank { null }

        WikiKind.ENEMY -> listOfNotNull(item.enemyFaction?.labelZh, item.enemySizeClass?.labelZh)
            .joinToString(" · ")
            .ifBlank { null }
    }
    WikiSurfaceCard(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val portraitKey = item.portraitAssetKey
            if (item.kind == WikiKind.WEAPON && portraitKey != null && onLoadPortraitBytes != null) {
                Box(
                    modifier = Modifier
                        .size(width = 68.dp, height = 42.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(WikiPanelBg)
                        .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    WikiWebpImage(
                        cacheKey = "weapon:$portraitKey",
                        assetKey = portraitKey,
                        loadBytes = onLoadPortraitBytes,
                        contentDescription = item.nameZh,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(width = 68.dp, height = 42.dp)
                            .padding(3.dp),
                        fallback = {
                            WikiIconBadge(iconKey = item.iconKey, kind = item.kind, size = 42.dp)
                        },
                    )
                }
            } else if (portraitKey != null && onLoadPortraitBytes != null) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(WikiPanelBg)
                        .border(1.dp, WikiBorderColor, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    WikiWebpImage(
                        cacheKey = "portrait:$portraitKey",
                        assetKey = portraitKey,
                        loadBytes = onLoadPortraitBytes,
                        contentDescription = item.nameZh,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(48.dp)
                            .padding(3.dp),
                        fallback = {
                            WikiIconBadge(iconKey = item.iconKey, kind = item.kind, size = 48.dp)
                        },
                    )
                }
            } else {
                WikiIconBadge(iconKey = item.iconKey, kind = item.kind, size = 46.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = item.nameZh,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    WikiKindBadge(kind = item.kind, extraLabel = subTag)
                }
                if (!item.nameEn.isNullOrBlank()) {
                    Text(
                        text = item.nameEn,
                        color = Color.LightGray,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.kind == WikiKind.WEAPON &&
                    (item.weaponMaxAp != null || item.hasAttachments || item.weaponTraits.isNotEmpty())
                ) {
                    Spacer(Modifier.height(5.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        item.weaponMaxAp?.let { maxAp ->
                            WeaponApBadge(ap = maxAp)
                        }
                        if (item.hasAttachments) {
                            WeaponCompactChip(
                                text = "可改装",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        item.weaponTraits
                            .filter { it != "可改装" }
                            .take(2)
                            .forEach { trait ->
                                WeaponCompactChip(text = trait, tint = Color.LightGray)
                            }
                    }
                }
                if (item.kind == WikiKind.STRATAGEM && item.directions.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    DirectionArrowRow(directions = item.directions, arrowSize = 16.dp)
                } else if (!item.summary.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = item.summary,
                        color = Color.LightGray,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * 武器穿甲等级彩色胶囊（AP0~AP10）。
 */
@Composable
fun WeaponApBadge(ap: Int) {
    val (label, tint) = weaponApLabelAndTint(ap)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(tint.copy(alpha = 0.16f))
            .border(1.dp, tint.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = label,
            color = tint,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun WeaponCompactChip(text: String, tint: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(WikiPanelBg)
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            color = tint,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

internal fun weaponApLabelAndTint(ap: Int): Pair<String, Color> = when {
    ap <= 1 -> "AP$ap 无甲" to Color(0xFF90A4AE)
    ap == 2 -> "AP2 轻穿" to Color(0xFF81C784)
    ap == 3 -> "AP3 中穿" to Color(0xFFFFB74D)
    ap == 4 -> "AP4 重穿" to Color(0xFFFF8A65)
    else -> "AP$ap 反坦" to Color(0xFFFF8A80)
}
