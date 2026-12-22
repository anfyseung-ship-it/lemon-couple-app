package com.couple.lemonbooth

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import java.io.ByteArrayOutputStream

object LemonComposer {

    const val FRAME_WIDTH = 550
    const val FRAME_HEIGHT = 1000

    fun bitmapToCompressedBase64(
        source: Bitmap,
        maxWidth: Int = 600,
        quality: Int = 72
    ): String {
        val ratio = maxWidth.toFloat() / source.width.coerceAtLeast(1)
        val targetW = if (source.width > maxWidth) maxWidth else source.width
        val targetH = if (source.width > maxWidth) {
            (source.height * ratio).toInt().coerceAtLeast(1)
        } else {
            source.height
        }
        val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled !== source && !scaled.isRecycled) {
            scaled.recycle()
        }
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun base64ToBitmap(base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    fun composeStrip(
        context: Context,
        topPhoto: Bitmap,
        bottomPhoto: Bitmap,
        dateLabel: String,
        themeId: String = FrameTheme.LEMON.id
    ): Bitmap {
        val frameRes = when (FrameTheme.fromId(themeId)) {
            FrameTheme.CHARACTER -> R.drawable.frame_character_2cut_550
            FrameTheme.LEMON -> R.drawable.frame_lemon_2cut_550
        }

        val rawFrame = BitmapFactory.decodeResource(context.resources, frameRes)
        val frame = Bitmap.createScaledBitmap(rawFrame, FRAME_WIDTH, FRAME_HEIGHT, true)
        if (rawFrame !== frame && !rawFrame.isRecycled) {
            rawFrame.recycle()
        }

        val canvasBitmap = Bitmap.createBitmap(FRAME_WIDTH, FRAME_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBitmap)

        val padX = FRAME_WIDTH * 0.12f
        val slotW = FRAME_WIDTH - padX * 2f
        val slotH = FRAME_HEIGHT * 0.36f

        val topRect = RectF(
            padX,
            FRAME_HEIGHT * 0.085f,
            padX + slotW,
            FRAME_HEIGHT * 0.085f + slotH
        )
        val bottomRect = RectF(
            padX,
            FRAME_HEIGHT * 0.515f,
            padX + slotW,
            FRAME_HEIGHT * 0.515f + slotH
        )

        drawCenterCrop(canvas, topPhoto, topRect)
        drawCenterCrop(canvas, bottomPhoto, bottomRect)

        canvas.drawBitmap(frame, 0f, 0f, null)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (FrameTheme.fromId(themeId) == FrameTheme.CHARACTER) {
                Color.parseColor("#222222")
            } else {
                Color.parseColor("#FFE84C")
            }
            textSize = 24f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        canvas.drawText(dateLabel, FRAME_WIDTH / 2f, FRAME_HEIGHT - 22f, textPaint)

        if (!frame.isRecycled) {
            frame.recycle()
        }
        return canvasBitmap
    }

    private fun drawCenterCrop(canvas: Canvas, src: Bitmap, dst: RectF) {
        val srcRatio = src.width.toFloat() / src.height.coerceAtLeast(1)
        val dstRatio = dst.width() / dst.height().coerceAtLeast(1f)

        val srcRect = if (srcRatio > dstRatio) {
            val newW = (src.height * dstRatio).toInt()
            val left = (src.width - newW) / 2
            Rect(left, 0, left + newW, src.height)
        } else {
            val newH = (src.width / dstRatio).toInt()
            val top = (src.height - newH) / 2
            Rect(0, top, src.width, top + newH)
        }
        canvas.save()
        canvas.clipRect(dst)
        canvas.drawBitmap(src, srcRect, dst, null)
        canvas.restore()
    }

    fun saveToGallery(context: Context, bitmap: Bitmap, fileName: String): Boolean {
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$fileName.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Lemonbooth")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun rotateBitmap(bitmap: Bitmap, degrees: Float): Bitmap {
        if (degrees % 360f == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
