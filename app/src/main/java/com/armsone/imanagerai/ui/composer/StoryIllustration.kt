package com.armsone.imanagerai.ui.composer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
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
