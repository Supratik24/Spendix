package com.smartspend.ai.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File

/** Receipt photos, stored privately in filesDir/receipts (never uploaded). */
object ReceiptStore {
    private const val MAX_SIDE = 1600

    fun dir(context: Context) = File(context.filesDir, "receipts").apply { mkdirs() }

    fun file(context: Context, name: String?): File? =
        name?.let { File(dir(context), it) }?.takeIf { it.exists() }

    /** Copies + downsizes the image at [source]; returns the stored file name. */
    fun save(context: Context, txnId: Long, source: Uri): String? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > MAX_SIDE || bounds.outHeight / sample > MAX_SIDE) sample *= 2
        val bitmap = context.contentResolver.openInputStream(source)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val name = "receipt_${txnId}_${System.currentTimeMillis()}.jpg"
        File(dir(context), name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        bitmap.recycle()
        // Remove any older receipt for this transaction
        dir(context).listFiles { f -> f.name.startsWith("receipt_${txnId}_") && f.name != name }?.forEach { it.delete() }
        name
    }.getOrNull()

    fun delete(context: Context, name: String?) {
        file(context, name)?.delete()
    }

    fun loadThumbnail(context: Context, name: String?, maxSide: Int = 800): Bitmap? {
        val f = file(context, name) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) sample *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
