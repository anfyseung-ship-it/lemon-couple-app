package com.couple.lemonbooth

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import java.io.ByteArrayOutputStream

object LemonComposer {
    fun bitmapToCompressedBase64(bitmap: Bitmap, maxWidth: Int = 540, quality: Int = 55): String {
        val ratio = maxWidth.toFloat() / bitmap.width.coerceAtLeast(1)
        val targetW = maxWidth
        val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)

        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun base64ToBitmap(base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    fun composeStrip(
        context: Context,
        topPhoto: Bitmap?,
        bottomPhoto: Bitmap?,
        dateText: String
    ): Bitmap {
        val width = 900
        val height = 1200
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)

        canvas.drawColor(Color.BLACK)

        val topSlot = RectF(110f, 80f, 790f, 500f)
        val bottomSlot = RectF(110f, 580f, 790f, 1000f)

        topPhoto?.let { drawWhitePaddedPhoto(canvas, it, topSlot) }
        bottomPhoto?.let { drawWhitePaddedPhoto(canvas, it, bottomSlot) }

        val frame = BitmapFactory.decodeResource(context.resources, R.drawable.frame_lemon_2cut)
        if (frame != null) {
            val scaledFrame = Bitmap.createScaledBitmap(frame, width, height, true)
            canvas.drawBitmap(scaledFrame, 0f, 0f, null)
        }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 56f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setShadowLayer(8f, 0f, 2f, Color.BLACK)
        }
        canvas.drawText(dateText, width / 2f, 1118f, textPaint)

        return result
    }

    private fun drawWhitePaddedPhoto(canvas: Canvas, photo: Bitmap, slot: RectF) {
        canvas.drawRect(slot, Paint().apply { color = Color.WHITE })
        val scale = minOf(slot.width() / photo.width, slot.height() / photo.height)
        val w = photo.width * scale
        val h = photo.height * scale
        val left = slot.left + (slot.width() - w) / 2f
        val top = slot.top + (slot.height() - h) / 2f
        canvas.drawBitmap(photo, null, RectF(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun saveToGallery(context: Context, bitmap: Bitmap, filename: String): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$filename.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LemonBooth")
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        context.contentResolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        } ?: return false
        return true
    }
}
