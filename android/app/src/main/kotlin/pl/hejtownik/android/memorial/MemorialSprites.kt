package pl.hejtownik.android.memorial

import kotlin.random.Random

const val MEMORIAL_TEXT_COUNT = 20

const val MEMORIAL_STATIC_TEXT_COUNT = 5

const val MEMORIAL_ALPHA_MIN = 0.25f
const val MEMORIAL_ALPHA_MAX = 0.8f

const val MEMORIAL_SIZE_MIN_SP = 11f
const val MEMORIAL_SIZE_MAX_SP = 26f

private const val SPEED_MIN_DP = 6f
private const val SPEED_MAX_DP = 30f

const val MEMORIAL_GHOST_DP = 34f

enum class MemorialKind { Text, Ghost }

data class MemorialSprite(
    val kind: MemorialKind,
    val text: String,
    val sizeSp: Float,
    val alpha: Float,
    val vxDpPerSecond: Float,
    val vyDpPerSecond: Float,
    val startX: Float,
    val startY: Float,
)

fun MemorialSprite.toBody(widthPx: Float, heightPx: Float, density: Float, areaWidth: Float, areaHeight: Float): MemorialBody =
    MemorialBody(
        x = startX * (areaWidth - widthPx).coerceAtLeast(0f),
        y = startY * (areaHeight - heightPx).coerceAtLeast(0f),
        vx = vxDpPerSecond * density,
        vy = vyDpPerSecond * density,
        width = widthPx,
        height = heightPx,
    )

fun pickMemorialTexts(texts: List<String>, count: Int, random: Random): List<String> {
    if (texts.isEmpty() || count <= 0) return emptyList()
    val picked = ArrayList<String>(count)
    while (picked.size < count) {
        var round = texts.shuffled(random)

        if (texts.size > 1 && picked.isNotEmpty() && round.first() == picked.last()) round = round.drop(1) + round.first()
        for (text in round) {
            if (picked.size == count) break
            picked += text
        }
    }
    return picked
}

fun memorialSprites(texts: List<String>, random: Random): List<MemorialSprite> = buildList {
    for (text in pickMemorialTexts(texts, MEMORIAL_TEXT_COUNT, random)) add(textSprite(text, random, moving = true))
    add(ghostSprite(random, moving = true))
}

fun memorialSpritesStatic(texts: List<String>, random: Random): List<MemorialSprite> = buildList {
    for (text in pickMemorialTexts(texts, MEMORIAL_STATIC_TEXT_COUNT, random)) add(textSprite(text, random, moving = false))
    add(ghostSprite(random, moving = false))
}

private fun textSprite(text: String, random: Random, moving: Boolean): MemorialSprite {
    val velocity = if (moving) drift(random) else 0f to 0f
    return MemorialSprite(
        kind = MemorialKind.Text,
        text = text,
        sizeSp = MEMORIAL_SIZE_MIN_SP + random.nextFloat() * (MEMORIAL_SIZE_MAX_SP - MEMORIAL_SIZE_MIN_SP),
        alpha = MEMORIAL_ALPHA_MIN + random.nextFloat() * (MEMORIAL_ALPHA_MAX - MEMORIAL_ALPHA_MIN),
        vxDpPerSecond = velocity.first,
        vyDpPerSecond = velocity.second,
        startX = random.nextFloat(),
        startY = random.nextFloat(),
    )
}

private fun ghostSprite(random: Random, moving: Boolean): MemorialSprite {
    val velocity = if (moving) drift(random) else 0f to 0f
    return MemorialSprite(
        kind = MemorialKind.Ghost,
        text = "",
        sizeSp = 0f,
        alpha = 0.7f,
        vxDpPerSecond = velocity.first,
        vyDpPerSecond = velocity.second,
        startX = random.nextFloat(),
        startY = random.nextFloat(),
    )
}

private fun drift(random: Random): Pair<Float, Float> {
    val speed = SPEED_MIN_DP + random.nextFloat() * (SPEED_MAX_DP - SPEED_MIN_DP)
    val angle = random.nextFloat() * (2f * Math.PI.toFloat())
    return kotlin.math.cos(angle) * speed to kotlin.math.sin(angle) * speed
}
