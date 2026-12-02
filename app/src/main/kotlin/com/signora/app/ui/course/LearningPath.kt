package com.signora.app.ui.course

import com.signora.app.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.signora.app.ui.designsystem.Mascot
import com.signora.app.ui.designsystem.MascotPose
import com.signora.app.ui.designsystem.SignifyProgressBar
import com.signora.app.ui.designsystem.StatusBadge
import com.signora.app.ui.designsystem.softShadow
import com.signora.app.ui.designsystem.cardEdge
import com.signora.app.ui.designsystem.gentleFloat
import com.signora.app.ui.home.LessonItem
import com.signora.app.ui.home.LessonStatus
import com.signora.app.ui.home.ModuleItem
import com.signora.app.ui.theme.SignifyTheme
import com.signora.app.ui.theme.SignifyMotion
import kotlin.math.PI
import kotlin.math.sin

/*
 * Карта обучения (learning path): извилистая дорожка уровней, как тропа в горах —
 * дом снежного барса. Главы — секции с баннером и прогрессом, внутри — круглые узлы,
 * после каждых 5 уровней и в конце главы — контрольная точка.
 *
 * Данные — те же, что у главной (HomeViewModel.overview): статусы уровней берутся
 * из журнала прохождений. Ничего не придумываем: у будущих уровней только название
 * из курса и замок.
 */

/** Через сколько уровней ставим контрольную точку. */
private const val CHECKPOINT_EVERY = 4
private val RowHeight = 104.dp
private val NodeSize = 76.dp
private val CurrentNodeSize = 88.dp

private sealed interface PathEntry {
    val key: String

    data class Banner(val chapter: ModuleItem) : PathEntry { override val key = "banner-${chapter.id}" }

    /** [pos] — номер точки дорожки внутри главы (для змейки), [first]/[last] — края дорожки. */
    data class Node(val chapter: ModuleItem, val index: Int, val level: LessonItem, val pos: Int, val first: Boolean, val last: Boolean, val current: Boolean) : PathEntry {
        override val key = "node-${level.id}"
    }

    data class Checkpoint(val chapter: ModuleItem, val afterLevels: Int, val reached: Boolean, val final: Boolean, val pos: Int, val last: Boolean) : PathEntry {
        override val key = "cp-${chapter.id}-$afterLevels"
    }

    data class Soon(val chapter: ModuleItem) : PathEntry { override val key = "soon-${chapter.id}" }
}

/** Положение точки дорожки по горизонтали: −1…1 (плавная змейка). */
private fun wave(pos: Int): Float = sin(pos * PI / 4).toFloat() * 0.9f

private fun buildEntries(modules: List<ModuleItem>): List<PathEntry> {
    val currentId = modules.flatMap { it.lessons }.firstOrNull { it.status == LessonStatus.Next }?.id
    val out = mutableListOf<PathEntry>()
    modules.forEach { m ->
        out += PathEntry.Banner(m)
        if (m.stub || m.lessons.isEmpty()) {
            out += PathEntry.Soon(m)
            return@forEach
        }
        val points = mutableListOf<PathEntry>()
        var pos = 0
        m.lessons.forEachIndexed { i, level ->
            points += PathEntry.Node(m, i, level, pos++, first = false, last = false, current = level.id == currentId)
            val count = i + 1
            val isEnd = count == m.lessons.size
            if (count % CHECKPOINT_EVERY == 0 || isEnd) {
                val reached = m.lessons.take(count).all { it.status == LessonStatus.Done }
                points += PathEntry.Checkpoint(m, count, reached, final = isEnd, pos = pos++, last = false)
            }
        }
        // Отмечаем края, чтобы дорожка не уходила за баннер.
        points.forEachIndexed { i, p ->
            val first = i == 0
            val last = i == points.lastIndex
            out += when (p) {
                is PathEntry.Node -> p.copy(first = first, last = last)
                is PathEntry.Checkpoint -> p.copy(last = last)
                else -> p
            }
        }
    }
    return out
}

/**
 * Карта обучения. [header] — что показать над картой (заголовок экрана).
 * При первом открытии карта сама прокручивается к текущему уровню.
 */
@Composable
fun LearningPath(
    modules: List<ModuleItem>,
    onOpenLevel: (String) -> Unit,
    modifier: Modifier = Modifier,
    header: (LazyListScope.() -> Unit)? = null,
) {
    val entries = remember(modules) { buildEntries(modules) }
    val state = rememberLazyListState()
    val headerCount = if (header != null) 1 else 0
    // Прокручиваем к текущему уровню один раз (не при каждом возвращении на экран).
    var scrolled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(entries) {
        if (scrolled) return@LaunchedEffect
        scrolled = true
        val i = entries.indexOfFirst { it is PathEntry.Node && it.current }
        if (i > 2) state.scrollToItem((i + headerCount - 1).coerceAtLeast(0))
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val amplitude = ((maxWidth - CurrentNodeSize) / 2 - 40.dp).coerceIn(40.dp, 110.dp)
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = SignifyTheme.spacing.md, end = SignifyTheme.spacing.md, bottom = SignifyTheme.spacing.xxl),
        ) {
            header?.invoke(this)
            entries.forEachIndexed { idx, e ->
                item(key = e.key, contentType = e::class) {
                    // Верхние строки рисуются поверх нижних: подписи узлов не перекрывает
                    // начало дорожки следующей строки, а «Начать» — поверх баннера.
                    Box(Modifier.zIndex((entries.size - idx).toFloat() + if (e is PathEntry.Node && e.current) entries.size else 0)) {
                    when (e) {
                        is PathEntry.Banner -> ChapterBanner(e.chapter)
                        is PathEntry.Soon -> SoonBlock(e.chapter)
                        is PathEntry.Node -> PathRow(e.pos, e.first, e.last, amplitude, roadDone = e.level.status == LessonStatus.Done, tall = e.current) {
                            LevelNode(e, onOpenLevel)
                        }
                        is PathEntry.Checkpoint -> PathRow(e.pos, false, e.last, amplitude, roadDone = e.reached) {
                            CheckpointNode(e)
                        }
                    }
                    }
                }
            }
        }
    }
}

/**
 * Строка дорожки: рисует участок «тропы» от предыдущей точки к этой и дальше к следующей,
 * немного декора по краям и ставит узел на изгиб змейки.
 */
@Composable
private fun PathRow(pos: Int, first: Boolean, last: Boolean, amplitude: Dp, roadDone: Boolean, tall: Boolean = false, node: @Composable () -> Unit) {
    val road = MaterialTheme.colorScheme.outlineVariant
    val roadDoneColor = SignifyTheme.colors.success.copy(alpha = 0.45f)
    val decor = MaterialTheme.colorScheme.primaryContainer
    val decorSoft = MaterialTheme.colorScheme.surfaceVariant
    val snow = MaterialTheme.colorScheme.surfaceContainerLowest
    val x = wave(pos)
    Box(
        Modifier
            .fillMaxWidth()
            .height(if (tall) RowHeight + 56.dp else RowHeight)
            .drawBehind {
                val cx = size.width / 2
                val amp = amplitude.toPx()
                fun xAt(p: Float) = cx + amp * p
                val h = size.height
                val me = Offset(xAt(x), h / 2)
                val width = 18.dp.toPx()
                // Декор: горы и звёздочки на стороне, противоположной узлу.
                drawDecor(pos, side = if (x >= 0) -1 else 1, decor = decor, soft = decorSoft, snow = snow)
                if (!first) {
                    val top = Offset(xAt((wave(pos - 1) + x) / 2), 0f)
                    val p = Path().apply { moveTo(top.x, top.y); cubicTo(top.x, h * 0.25f, me.x, h * 0.25f, me.x, me.y) }
                    drawPath(p, road, style = Stroke(width, cap = StrokeCap.Round))
                    if (roadDone) drawPath(p, roadDoneColor, style = Stroke(width * 0.45f, cap = StrokeCap.Round))
                }
                if (!last) {
                    val bottom = Offset(xAt((wave(pos + 1) + x) / 2), h)
                    val p = Path().apply { moveTo(me.x, me.y); cubicTo(me.x, h * 0.75f, bottom.x, h * 0.75f, bottom.x, bottom.y) }
                    drawPath(p, road, style = Stroke(width, cap = StrokeCap.Round))
                    if (roadDone) drawPath(p, roadDoneColor, style = Stroke(width * 0.45f, cap = StrokeCap.Round))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.offset(x = amplitude * x)) { node() }
    }
}

/** Небольшой декор у дорожки: горы со снежными шапками и звёздочки. Детерминирован по номеру точки. */
private fun DrawScope.drawDecor(pos: Int, side: Int, decor: Color, soft: Color, snow: Color) {
    val w = size.width
    val h = size.height
    val baseX = if (side < 0) w * 0.14f else w * 0.86f
    when (pos % 6) {
        1 -> { // горы
            val s = 28.dp.toPx()
            val bottom = h * 0.78f
            mountain(baseX - s * 0.6f, bottom, s * 1.1f, soft, snow)
            mountain(baseX + s * 0.5f, bottom, s * 0.8f, decor, snow)
        }
        3 -> { // три звёздочки
            sparkle(Offset(baseX, h * 0.35f), 7.dp.toPx(), decor)
            sparkle(Offset(baseX + side * 18.dp.toPx(), h * 0.6f), 4.dp.toPx(), soft)
            sparkle(Offset(baseX - side * 10.dp.toPx(), h * 0.75f), 5.dp.toPx(), decor)
        }
        5 -> { // кустики-облачка
            val r = 10.dp.toPx()
            val c = Offset(baseX, h * 0.62f)
            drawCircle(soft, r * 1.2f, c)
            drawCircle(soft, r, c + Offset(r * 1.3f, r * 0.3f))
            drawCircle(soft, r * 0.9f, c - Offset(r * 1.2f, -r * 0.35f))
        }
        else -> Unit
    }
}

private fun DrawScope.mountain(cx: Float, bottom: Float, s: Float, color: Color, snow: Color) {
    val peak = Offset(cx, bottom - s)
    drawPath(Path().apply { moveTo(cx - s, bottom); lineTo(peak.x, peak.y); lineTo(cx + s, bottom); close() }, color)
    val k = 0.32f
    drawPath(
        Path().apply {
            moveTo(peak.x - s * k, peak.y + s * k)
            lineTo(peak.x, peak.y)
            lineTo(peak.x + s * k, peak.y + s * k)
            lineTo(peak.x + s * k * 0.4f, peak.y + s * k * 0.75f)
            lineTo(peak.x, peak.y + s * k)
            lineTo(peak.x - s * k * 0.4f, peak.y + s * k * 0.75f)
            close()
        },
        snow,
    )
}

private fun DrawScope.sparkle(c: Offset, r: Float, color: Color) {
    val p = Path().apply {
        moveTo(c.x, c.y - r)
        quadraticTo(c.x, c.y, c.x + r, c.y)
        quadraticTo(c.x, c.y, c.x, c.y + r)
        quadraticTo(c.x, c.y, c.x - r, c.y)
        quadraticTo(c.x, c.y, c.x, c.y - r)
        close()
    }
    drawPath(p, color)
}

/** Баннер главы: номер, название, описание, прогресс и горы на фоне. */
@Composable
private fun ChapterBanner(chapter: ModuleItem) {
    val scheme = MaterialTheme.colorScheme
    val c = SignifyTheme.colors
    val active = !chapter.stub && chapter.lessons.isNotEmpty()
    val bg = if (active) c.hero else scheme.surfaceContainerHigh
    val fg = if (active) c.onHero else scheme.onSurfaceVariant
    val shape = MaterialTheme.shapes.large
    val ridge = fg.copy(alpha = 0.12f)
    val bannerCd = if (active) stringResource(R.string.path_chapter_cd_active, chapter.number, chapter.title, chapter.doneCount, chapter.lessons.size)
        else stringResource(R.string.path_chapter_cd_soon, chapter.number, chapter.title)
    Surface(
        shape = shape,
        color = bg,
        contentColor = fg,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = SignifyTheme.spacing.lg, bottom = SignifyTheme.spacing.sm)
            .then(if (active) Modifier.cardEdge(shape, SignifyTheme.colors.primaryEdge, 6.dp) else Modifier)
            .semantics(mergeDescendants = true) {
                heading()
                contentDescription = bannerCd
            },
    ) {
        Box(Modifier.drawBehind {
            // Хребет на фоне баннера.
            val w = size.width
            val h = size.height
            val p = Path().apply {
                moveTo(w * 0.45f, h)
                lineTo(w * 0.62f, h * 0.45f); lineTo(w * 0.7f, h * 0.62f); lineTo(w * 0.82f, h * 0.25f); lineTo(w * 0.95f, h * 0.55f); lineTo(w, h * 0.45f)
                lineTo(w, h); close()
            }
            drawPath(p, ridge)
        }) {
            Column(Modifier.padding(SignifyTheme.spacing.md)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.chapter_n, chapter.number), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    if (!active) StatusBadge(stringResource(R.string.soon), fg)
                }
                Text(chapter.title, style = MaterialTheme.typography.headlineSmall)
                Text(chapter.description, style = MaterialTheme.typography.bodyMedium, color = fg.copy(alpha = 0.85f))
                if (active) {
                    Spacer(Modifier.height(SignifyTheme.spacing.sm))
                    SignifyProgressBar(chapter.progress, height = 10.dp, color = fg, track = fg.copy(alpha = 0.18f))
                    Spacer(Modifier.height(4.dp))
                    Text(pluralStringResource(R.plurals.levels_done_of, chapter.lessons.size, chapter.doneCount, chapter.lessons.size), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Глава без уровней: честно говорим, что она готовится. Без выдуманных узлов. */
@Composable
private fun SoonBlock(chapter: ModuleItem) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = SignifyTheme.spacing.sm, horizontal = SignifyTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(SignifyTheme.spacing.sm))
        Text(
            stringResource(R.string.path_chapter_preparing),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Узел уровня: «объёмная» кнопка с бортиком снизу, при нажатии проседает. */
@Composable
private fun LevelNode(e: PathEntry.Node, onOpenLevel: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val c = SignifyTheme.colors
    val level = e.level
    val size = if (e.current) CurrentNodeSize else NodeSize
    val (face, fg) = when (level.status) {
        LessonStatus.Done -> c.success to c.onSuccess
        LessonStatus.Next, LessonStatus.Available -> scheme.primary to scheme.onPrimary
        LessonStatus.ComingSoon, LessonStatus.Locked -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
    val ledge = when (level.status) {
        LessonStatus.Done -> c.successEdge
        LessonStatus.Next, LessonStatus.Available -> c.primaryEdge
        LessonStatus.ComingSoon, LessonStatus.Locked -> c.softEdge
    }
    val statusText = stringResource(
        when (level.status) {
            LessonStatus.Done -> R.string.level_status_done
            LessonStatus.Next -> R.string.level_status_current
            LessonStatus.Available -> R.string.level_status_available
            LessonStatus.ComingSoon -> R.string.level_status_locked
            LessonStatus.Locked -> R.string.level_status_closed
        },
    )
    val nodeCd = stringResource(R.string.level_node_cd, e.index + 1, level.title, statusText)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // Пружинка при нажатии (дизайн A+C).
    val sink by animateFloatAsState(if (pressed) 1f else 0f, SignifyMotion.bouncy(), label = "sink")
    val depth = 6.dp
    // Узел стоит ровно в центре строки (там проходит дорожка); подпись, «Начать» и барс
    // рисуются поверх, не сдвигая узел.
    Box(Modifier.size(size, size + depth)) {
        if (e.current) PulseRing(size)
        // Бортик снизу.
        Box(Modifier.align(Alignment.BottomCenter).size(size).background(ledge, CircleShape))
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .graphicsLayer { translationY = sink * depth.toPx() }
                .size(size)
                .background(face, CircleShape)
                .clickable(interactionSource = interaction, indication = null, role = Role.Button) { onOpenLevel(level.id) }
                .semantics(mergeDescendants = true) { contentDescription = nodeCd },
            contentAlignment = Alignment.Center,
        ) {
            // Блик сверху.
            Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(size * 0.5f, 8.dp).background(Color.White.copy(alpha = 0.25f), CircleShape))
            when (level.status) {
                LessonStatus.Done -> Icon(Icons.Filled.Check, null, tint = fg, modifier = Modifier.size(36.dp))
                LessonStatus.ComingSoon, LessonStatus.Locked -> Icon(Icons.Filled.Lock, null, tint = fg, modifier = Modifier.size(26.dp))
                else -> if (level.letters.isNotEmpty()) {
                    // Три буквы уровня (один урок); буквы без учебного материала — приглушены.
                    Row {
                        level.letters.forEach { l ->
                            Text(l.char, style = MaterialTheme.typography.titleLarge, color = if (l.ready) fg else fg.copy(alpha = 0.45f))
                        }
                    }
                } else Text(
                    // Короткое название (как «А» в «Буква А») — крупно; длинное не влезет в кружок — номер уровня.
                    level.title.substringAfterLast(' ').takeIf { it.length <= 3 } ?: "${e.index + 1}",
                    style = MaterialTheme.typography.headlineMedium,
                    color = fg,
                )
            }
        }
        Text(
            if (level.letters.isEmpty()) level.title else "${e.index + 1} · " + level.letters.joinToString(" ") { it.char },
            style = MaterialTheme.typography.labelMedium,
            color = if (level.status == LessonStatus.ComingSoon || level.status == LessonStatus.Locked) scheme.onSurfaceVariant else scheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.align(Alignment.BottomCenter).wrapContentSize(unbounded = true).offset(y = 20.dp),
        )
        if (e.current) {
            Box(Modifier.align(Alignment.TopCenter).wrapContentSize(unbounded = true).offset(y = (-34).dp)) { StartBubble() }
            // Барс сидит рядом с текущим уровнем (картинка та же, только размер).
            Box(Modifier.align(Alignment.Center).wrapContentSize(unbounded = true).offset(x = if (wave(e.pos) >= 0) (-110).dp else 110.dp)) {
                Mascot(MascotPose.Hello, 96.dp)
            }
        }
    }
}

/** Тёмный пузырь «Старт!» над текущим уровнем (дизайн A+C), с хвостиком вниз. */
@Composable
private fun StartBubble() {
    val c = SignifyTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.gentleFloat()) {
        Surface(shape = RoundedCornerShape(14.dp), color = c.tooltip, contentColor = c.onTooltip) {
            Text(stringResource(R.string.path_start), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
        }
        Box(Modifier.size(14.dp, 7.dp).background(c.tooltip, GenericShape { s, _ -> moveTo(0f, 0f); lineTo(s.width, 0f); lineTo(s.width / 2, s.height); close() }))
    }
}

/** Мягкая волна вокруг текущего уровня. Значение читается только при рисовании. */
@Composable
private fun PulseRing(size: Dp) {
    val color = MaterialTheme.colorScheme.primary
    val t = rememberInfiniteTransition(label = "ring")
    val p = t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "p")
    Canvas(Modifier.size(size)) {
        val k = p.value
        drawCircle(color.copy(alpha = 0.35f * (1f - k)), radius = this.size.minDimension / 2 * (1f + 0.35f * k), style = Stroke(4.dp.toPx()))
    }
}

/** Контрольная точка: после каждых 5 уровней и в конце главы. */
@Composable
private fun CheckpointNode(e: PathEntry.Checkpoint) {
    val scheme = MaterialTheme.colorScheme
    val c = SignifyTheme.colors
    val face = if (e.reached) c.reward else scheme.surfaceContainerHighest
    val fg = if (e.reached) c.onHero else scheme.onSurfaceVariant
    val shape = RoundedCornerShape(22.dp)
    val label = stringResource(if (e.final) R.string.checkpoint_final else R.string.checkpoint)
    val cpCd = pluralStringResource(
        if (e.reached) R.plurals.checkpoint_cd_reached else R.plurals.checkpoint_cd_ahead, e.afterLevels, label, e.afterLevels,
    )
    Box(
        Modifier.size(70.dp, 76.dp).semantics(mergeDescendants = true) {
            contentDescription = cpCd
        },
    ) {
        Box(Modifier.align(Alignment.BottomCenter).size(70.dp).background(lerp(face, Color.Black, 0.2f), shape))
        Box(Modifier.align(Alignment.TopCenter).size(70.dp).background(face, shape), contentAlignment = Alignment.Center) {
            Icon(if (e.final) Icons.Filled.EmojiEvents else Icons.Filled.Star, null, tint = fg, modifier = Modifier.size(34.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.align(Alignment.BottomCenter).wrapContentSize(unbounded = true).offset(y = 20.dp),
        )
    }
}
