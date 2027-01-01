package com.armsone.imanagerai.ui.composer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Path
import android.graphics.Typeface
import java.io.ByteArrayOutputStream

/** Only bounded numeric geometry and opaque RGB colors are rendered. */
internal object StoryIllustration {
    const val marker = "[STARGRAM-IMAGE]"
    val instruction = """
        첫 부분은 완성 게시글만 작성한다. 이어 별도 줄에 [STARGRAM-IMAGE]를 쓰고 입력 소재를 직접 묘사한 독창적인 컬러 일러스트 한 장을 그리기 명령으로 작성한다. 그림 부분은 글자 수 제한에 포함하지 않는다. 제목, 해설, 코드 펜스는 생략한다.
        캔버스는 가로 100, 세로 125. 줄마다 명령 하나, 단어는 공백으로 구분한다. 첫 줄 BG RRGGBB. 이어 배경부터 전경 순으로 8~24개 도형을 겹쳐 장면의 특징을 표현한다. 색상은 6자리 16진수.
        P RRGGBB x1 y1 x2 y2 x3 y3 ... 은 채운 다각형. E RRGGBB x y w h 는 좌상단과 크기로 그리는 타원. 마지막 줄 END.
    """.trimIndent()

    private val whitespace = Regex("\\s+")
    private val rgb = Regex("#?[0-9A-Fa-f]{6}")
    private data class Shape(val op: String, val color: Int, val values: List<Float>)

    fun render(body: String): ByteArray? {
        if (body.length !in 1..24000) return null
        val lines = body.lineSequence().map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("```") }.toList()
        if (lines.size !in 4..100 || lines.last() != "END") return null
        val shapes = lines.dropLast(1).mapIndexed { index, line ->
            val words = line.split(whitespace)
            if (words.size < 2 || !rgb.matches(words[1])) return null
            val values = words.drop(2).map { word ->
                word.toFloatOrNull()?.takeIf { it in -500f..500f } ?: return null
            }
            val op = words.first()
            val valid = when {
                index == 0 -> op == "BG" && values.isEmpty()
                op == "E" -> values.size == 4 && values[2] > 0 && values[3] > 0
                op == "P" -> values.size in 6..160 && values.size % 2 == 0
                else -> false
            }
            if (!valid) return null
            Shape(op, Color.parseColor("#" + words[1].removePrefix("#")), values)
        }
        return png { canvas, paint ->
            canvas.scale(10.8f, 10.8f)
            for ((op, color, v) in shapes) {
                paint.color = color
                when (op) {
                    "BG" -> canvas.drawColor(color)
                    "E" -> canvas.drawOval(v[0], v[1], v[0]+v[2], v[1]+v[3], paint)
                    "P" -> {
                        val path = Path().apply {
                            moveTo(v[0], v[1])
                            for (i in 2 until v.size step 2) lineTo(v[i], v[i+1])
                            close()
                        }
                        canvas.drawPath(path, paint)
                    }
                }
            }
        }
    }

    fun captionCard(idea: String): ByteArray = png { canvas, paint ->
        canvas.drawColor(Color.rgb(235, 240, 245))
        paint.color = Color.rgb(35, 57, 79)
        paint.textSize = 58f
        val title = idea.trim().replace(whitespace, " ").take(180)
        var offset = 0
        var baseline = 490f
        while (offset < title.length && baseline < 1050f) {
            val count = paint.breakText(title, offset, title.length, true, 880f, null)
            if (count == 0) break
            canvas.drawText(title, offset, offset + count, 100f, baseline, paint)
            offset += count
            baseline += 82f
        }
    }

    val webtoonInstruction = """
        따뜻한 손그림 한국 일상 웹툰 그림체로, 아래 [내가 입력한 내용]을 그린 새로운 4:5 세로 한 컷 이미지를 실제로 생성하세요.
        인물의 표정과 손짓을 큼직하게 그리고 짙은 갈색 잉크 선, 복숭아색과 금빛 조명, 셀 채색의 그림자, 촘촘하게 그린 배경 소품으로 장면의 감정이나 반전을 보여 주세요. 실사 사진이나 3D 렌더링으로 만들지 마세요.
        인물이나 핵심 사물은 가운데, 상단과 하단은 제목을 얹을 여백으로 두세요. 그림 속 문자는 앱이 합성합니다.
        그림 안에는 제목, 본문, 해시태그, 말풍선 글 등 어떤 글자도 그리지 마세요.
        이미지만 보내지 마세요. 먼저 게시글 본문을 그림 밖의 채팅 글로 모두 적은 다음, 같은 답변에서 이어서 이미지를 생성하세요.
        새 일러스트와 함께 게시글 본문, 그 장면만의 짧은 한글 제목과 필요한 경우 반전 한마디를 다음 형식으로 주세요.
        [HOOK] 이미지 위에 크게 올릴 짧은 한국어 한 줄 (12자 이내)
        [PUNCHLINE] (어울릴 때만) 이미지 아래에 작게 올릴 짧은 한 줄 (14자 이내, 없으면 생략)
    """.trimIndent()

    private val imageStatus = Regex(
        """(?:이미지(?:가|를)? (?:준비되었습니다|생성되었습니다|생성 완료|생성됨|생성했어요)|image (?:created|generated|ready))[.!。]?""",
        RegexOption.IGNORE_CASE
    )

    data class WebtoonTextParts(
        val caption: String,
        val hook: String,
        val punchline: String?,
        /** 실제 본문이 왔는지. 도구 안내 한 줄("이미지가 준비되었습니다")은 본문이 아니다. */
        val hasCaption: Boolean
    )

    fun parseWebtoonResponse(raw: String): WebtoonTextParts {
        val lines = raw.lines()
        var hook = ""
        var punchline: String? = null
        var hasMarker = false
        val captionLines = mutableListOf<String>()
        for (line in lines) {
            val trimmed = line.trim()
            when {
                trimmed.startsWith("[HOOK]", ignoreCase = true) -> {
                    hasMarker = true
                    hook = trimmed.substringAfter("]").trim().take(24)
                }
                trimmed.startsWith("[PUNCHLINE]", ignoreCase = true) -> {
                    val p = trimmed.substringAfter("]").trim().take(28)
                    if (p.isNotEmpty() && p != "없음" && p != "생략") punchline = p
                }
                else -> captionLines.add(line)
            }
        }
        val caption = captionLines.joinToString("\n").trim()
        val hasCaption = caption.isNotEmpty() && (hasMarker || !imageStatus.matches(caption))
        if (hook.isBlank()) {
            hook = caption.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                ?.take(16)
                .orEmpty()
        }
        return WebtoonTextParts(caption = caption, hook = hook, punchline = punchline, hasCaption = hasCaption)
    }

    fun overlayWebtoonText(imageBytes: ByteArray, hook: String, punchline: String?): ByteArray? {
        val decoded = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size) ?: return null
        val mutable = Bitmap.createBitmap(1080, 1350, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(mutable)
            val scale = maxOf(1080f / decoded.width, 1350f / decoded.height)
            val dw = decoded.width * scale
            val dh = decoded.height * scale
            val left = (1080f - dw) / 2
            val top = (1350f - dh) / 2
            canvas.drawBitmap(decoded, null, RectF(left, top, left + dw, top + dh), Paint(Paint.FILTER_BITMAP_FLAG))
            val w = mutable.width.toFloat()
            val h = mutable.height.toFloat()
            if (hook.isNotBlank()) {
                drawOutlinedText(
                    canvas = canvas,
                    text = hook,
                    centerX = w / 2f,
                    baselineY = h * 0.11f,
                    maxWidth = w * 0.86f,
                    textSize = (w * 0.068f).coerceIn(44f, 76f),
                    fillColor = Color.rgb(255, 232, 102)
                )
            }
            if (!punchline.isNullOrBlank()) {
                drawOutlinedText(
                    canvas = canvas,
                    text = punchline,
                    centerX = w / 2f,
                    baselineY = h * 0.92f,
                    maxWidth = w * 0.88f,
                    textSize = (w * 0.048f).coerceIn(32f, 54f),
                    fillColor = Color.rgb(255, 209, 220)
                )
            }
            ByteArrayOutputStream().use { stream ->
                check(mutable.compress(Bitmap.CompressFormat.PNG, 100, stream))
                stream.toByteArray()
            }
        } finally {
            decoded.recycle()
            mutable.recycle()
        }
    }

    private fun drawOutlinedText(
        canvas: Canvas,
        text: String,
        centerX: Float,
        baselineY: Float,
        maxWidth: Float,
        textSize: Float,
        fillColor: Int
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        while (paint.measureText(text) > maxWidth && paint.textSize > 26f) {
            paint.textSize -= 2f
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = (paint.textSize * 0.18f).coerceAtLeast(6f)
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = Color.rgb(24, 18, 16)
        canvas.drawText(text, centerX, baselineY, paint)

        paint.style = Paint.Style.FILL
        paint.color = fillColor
        canvas.drawText(text, centerX, baselineY, paint)
    }

    private inline fun png(draw: (Canvas, Paint) -> Unit): ByteArray {
        val bitmap = Bitmap.createBitmap(1080, 1350, Bitmap.Config.ARGB_8888)
        return try {
            draw(Canvas(bitmap), Paint(Paint.ANTI_ALIAS_FLAG))
            ByteArrayOutputStream().use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
                stream.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }
}
